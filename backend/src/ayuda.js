import { db } from './db.js';
import { autenticarCuenta } from './cuenta.js';
import { permitirDemo } from './acceso-demo.js';
import { ErrorApi } from './servicio.js';

const UUID = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const directorio = `
    SELECT u.id, u.alias AS nombre, u.demo, p.categoria, p.especialidad, p.disponible
    FROM willaricuy_cuenta.profesional p JOIN willaricuy_cuenta.usuario u ON u.id=p.cuenta_id
    WHERE p.disponible AND u.rol='PROFESIONAL' AND (NOT u.demo OR $1)
    ORDER BY u.alias, u.id`;

async function bandeja(cuenta) {
    const profesional = cuenta.rol === 'PROFESIONAL';
    const propio = profesional ? 'profesional_id' : 'usuario_id';
    const otro = profesional ? 'usuario_id' : 'profesional_id';
    const { rows } = await db.query(`
        SELECT u.id, u.alias AS nombre, u.demo, m.remitente_id=$1 AS propio,
            left(m.texto, 100) AS resumen, trunc(extract(epoch FROM m.fecha)*1000)::bigint AS fecha
        FROM (SELECT DISTINCT ON (${otro}) * FROM willaricuy_cuenta.mensaje
              WHERE ${propio}=$1 ORDER BY ${otro}, orden DESC) m
        JOIN willaricuy_cuenta.usuario u ON u.id=m.${otro}
        WHERE u.rol=$2 AND (NOT u.demo OR $3)
        ORDER BY m.orden DESC`, [cuenta.id, profesional ? 'USUARIO' : 'PROFESIONAL', permitirDemo()]);
    return rows;
}

export async function atenderAyuda(solicitud, respuesta, url, leerJson, responder) {
    const cuenta = await autenticarCuenta(solicitud);
    const profesional = cuenta.rol === 'PROFESIONAL';
    const leer = solicitud.method === 'GET';
    if (leer && url.pathname === '/api/ayuda') {
        const profesionales = profesional ? [] : (await db.query(directorio, [permitirDemo()])).rows;
        const chats = cuenta.rol === 'APROBADOR' ? [] : await bandeja(cuenta);
        return responder(respuesta, 200, { rol: cuenta.rol, profesionales, chats });
    }
    const otro = /^\/api\/ayuda\/chats\/([^/]+)$/.exec(url.pathname)?.[1];
    if (!UUID.test(otro || '') || (!leer && solicitud.method !== 'POST')) {
        throw new ErrorApi(404, 'Ruta de ayuda no encontrada.');
    }
    if (cuenta.rol === 'APROBADOR') throw new ErrorApi(403, 'Usa una cuenta de usuario para iniciar un chat.');
    // La sesión determina siempre uno de los extremos. Un profesional no puede iniciar contactos.
    const par = profesional ? [otro, cuenta.id] : [cuenta.id, otro];
    const acceso = await db.query(`SELECT p.disponible, EXISTS (
        SELECT 1 FROM willaricuy_cuenta.mensaje WHERE usuario_id=$1 AND profesional_id=$2) AS iniciado
        FROM willaricuy_cuenta.usuario u, willaricuy_cuenta.profesional p
        JOIN willaricuy_cuenta.usuario a ON a.id=p.cuenta_id
        WHERE u.id=$1 AND u.rol='USUARIO' AND a.id=$2 AND a.rol='PROFESIONAL'
            AND ($3 OR (NOT a.demo AND NOT u.demo))`, [...par, permitirDemo()]);
    const perfil = acceso.rows[0];
    if (!perfil || (!perfil.iniciado && (profesional || !perfil.disponible))) {
        throw new ErrorApi(404, 'Conversación no disponible.');
    }
    if (leer) {
        const desde = url.searchParams.get('desde') ?? '0';
        if (!/^\d{1,18}$/.test(desde)) throw new ErrorApi(400, 'Posición no válida.');
        const { rows } = await db.query(`SELECT orden, texto, remitente_id=$3 AS propio,
            trunc(extract(epoch FROM fecha)*1000)::bigint AS fecha
            FROM willaricuy_cuenta.mensaje WHERE usuario_id=$1 AND profesional_id=$2 AND orden>$4
            ORDER BY orden LIMIT 100`, [...par, cuenta.id, desde]);
        return responder(respuesta, 200, rows);
    }
    const { id, texto } = await leerJson(solicitud, 16384);
    if (typeof id !== 'string' || !UUID.test(id) || typeof texto !== 'string' ||
        !texto.trim() || texto.length > 2000 || texto.includes('\0')) {
        throw new ErrorApi(400, 'Escribe un mensaje de hasta 2000 caracteres.');
    }
    // Serializar envíos del mismo hilo antes de asignar el orden del historial.
    const { rows } = await db.query(`INSERT INTO willaricuy_cuenta.mensaje
        (usuario_id, profesional_id, remitente_id, solicitud, texto)
        SELECT $1, $2, $3, $4, $5 FROM pg_advisory_xact_lock(hashtextextended($6, 0))
        ON CONFLICT(remitente_id, solicitud) DO NOTHING RETURNING orden`,
    [...par, cuenta.id, id, texto.trim(), par.join('/')]);
    if (!rows.length) {
        const previo = await db.query(`SELECT 1 FROM willaricuy_cuenta.mensaje
            WHERE usuario_id=$1 AND profesional_id=$2 AND remitente_id=$3 AND solicitud=$4 AND texto=$5`,
        [...par, cuenta.id, id, texto.trim()]);
        if (!previo.rowCount) throw new ErrorApi(409, 'El identificador de envío ya se utilizó.');
    }
    return responder(respuesta, 204);
}
