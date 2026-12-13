import { randomUUID } from 'node:crypto';
import { db, transaccion } from './db.js';
import { ErrorApi } from './servicio.js';
import { prepararVerificacion, vincularReceptor } from './receptores.js';
import { hashToken, crearToken, hashClave, verificarClave, correoNormalizado, aliasValido, claveValida, contactosValidos } from './cuenta-seguridad.js';

const esquema = 'willaricuy_cuenta';
const campos = 'id, alias, correo, rol, demo, respaldo_contactos AS "respaldoContactos"';
// Las cuentas de clase quedan deshabilitadas por defecto, incluso con una sesión previa.
export const permitirDemo = () => process.env.ROLES_DEMO === 'true' &&
    (process.env.HOST || '127.0.0.1') === '127.0.0.1' && process.env.NODE_ENV !== 'production';
const intentos = new Map();
let derivaciones = 0;
function limitar(ip) {
    const ahora = Date.now();
    for (const [k, v] of intentos) if (v.hasta <= ahora) intentos.delete(k);
    const clave = ip || 'desconocido';
    if (!intentos.has(clave) && intentos.size >= 5000) throw new ErrorApi(429, 'Intenta nuevamente más tarde.');
    const valor = intentos.get(clave) || { cantidad: 0, hasta: ahora + 60_000 };
    valor.cantidad++;
    intentos.set(clave, valor);
    if (valor.cantidad > 8) throw new ErrorApi(429, 'Intenta nuevamente en un minuto.');
}
async function conDerivacion(operacion) {
    if (derivaciones >= 4) throw new ErrorApi(429, 'Intenta nuevamente más tarde.');
    derivaciones++;
    try { return await operacion(); } finally { derivaciones--; }
}
async function nuevaSesion(conexion, usuario) {
    const token = crearToken();
    await conexion.query(`DELETE FROM ${esquema}.sesion WHERE usuario_id=$1 AND expira_en <= now()`, [usuario.id]);
    const { rows } = await conexion.query(`INSERT INTO ${esquema}.sesion(token_hash, usuario_id) VALUES($1,$2) RETURNING expira_en`, [hashToken(token), usuario.id]);
    return { usuario, token, expiraEn: rows[0].expira_en.getTime() };
}
function tokenSolicitud(solicitud) {
    const token = /^Bearer ([0-9a-f]{64})$/.exec(solicitud.headers.authorization || '')?.[1];
    if (!token) throw new ErrorApi(401, 'Inicia sesión para continuar.');
    return hashToken(token);
}
async function usuarioSesion(conexion, hash, bloquear = false) {
    const { rows } = await conexion.query(`SELECT u.id, u.alias, u.correo, u.rol, u.demo, u.respaldo_contactos AS "respaldoContactos"
        FROM ${esquema}.usuario u JOIN ${esquema}.sesion s ON s.usuario_id=u.id
        WHERE s.token_hash=$1 AND s.expira_en>now() AND (NOT u.demo OR $2) ${bloquear ? 'FOR UPDATE OF u, s' : ''}`, [hash, permitirDemo()]);
    if (!rows.length) throw new ErrorApi(401, 'Tu sesión ha vencido. Inicia sesión nuevamente.');
    return rows[0];
}
// La cuenta y el foro validan exactamente el mismo token y su vencimiento.
export async function autenticarCuenta(solicitud) {
    return usuarioSesion(db, tokenSolicitud(solicitud));
}
export async function manejarCuenta(solicitud, respuesta, ruta, metodo, leerJson, responder) {
    if (!ruta.startsWith('/api/auth/') && !ruta.startsWith('/api/usuarios/') && ruta !== '/v1/contactos/respaldo') return false;
    if (metodo === 'POST' && (ruta === '/api/auth/registro' || ruta === '/api/auth/login')) {
        limitar(solicitud.socket.remoteAddress);
        const datos = await leerJson(solicitud);
        const correo = correoNormalizado(datos.correo);
        if (!correo || !claveValida(datos.clave)) throw new ErrorApi(400, 'Revisa el correo y la contraseña (10 a 128 caracteres).');
        if (ruta.endsWith('/registro')) {
            if (!aliasValido(datos.alias) || typeof datos.respaldoContactos !== 'boolean') throw new ErrorApi(400, 'Revisa el alias y el consentimiento de respaldo.');
            const claveHash = await conDerivacion(() => hashClave(datos.clave));
            try {
                const resultado = await transaccion(async conexion => {
                    const { rows } = await conexion.query(`INSERT INTO ${esquema}.usuario(id,alias,correo,clave_hash,respaldo_contactos)
                        VALUES($1,$2,$3,$4,$5) RETURNING ${campos}`, [randomUUID(), datos.alias.trim(), correo, claveHash, datos.respaldoContactos]);
                    return nuevaSesion(conexion, rows[0]);
                });
                responder(respuesta, 201, resultado);
            } catch (error) {
                if (error.code === '23505') throw new ErrorApi(409, 'No se pudo registrar esa cuenta. Prueba iniciar sesión.');
                throw error;
            }
        } else {
            const { rows } = await db.query(`SELECT ${campos},clave_hash FROM ${esquema}.usuario WHERE correo=$1`, [correo]);
            const usuario = rows[0];
            const correcta = await conDerivacion(() => verificarClave(datos.clave, usuario?.clave_hash));
            if (!correcta || !usuario || (usuario.demo && !permitirDemo())) throw new ErrorApi(401, 'Correo o contraseña incorrectos.');
            delete usuario.clave_hash;
            responder(respuesta, 200, await transaccion(c => nuevaSesion(c, usuario)));
        }
        return true;
    }
    const hash = tokenSolicitud(solicitud);
    if (metodo === 'POST' && ruta === '/api/usuarios/receptor/verificar') {
        responder(respuesta, 200, await prepararVerificacion(hash));
    } else if (metodo === 'POST' && ruta === '/api/usuarios/receptor/vincular') {
        limitar(solicitud.socket.remoteAddress);
        await usuarioSesion(db, hash);
        const { idToken } = await leerJson(solicitud, 8192);
        responder(respuesta, 200, await vincularReceptor(hash, idToken));
    } else if (metodo === 'POST' && ruta === '/api/auth/logout') {
        await db.query(`DELETE FROM ${esquema}.sesion WHERE token_hash=$1`, [hash]);
        responder(respuesta, 204);
    } else if (metodo === 'GET' && ruta === '/api/usuarios/me') {
        responder(respuesta, 200, await usuarioSesion(db, hash));
    } else if ((metodo === 'PATCH' || metodo === 'PUT') && ruta === '/api/usuarios/me') {
        const datos = await leerJson(solicitud);
        if (!aliasValido(datos.alias)) throw new ErrorApi(400, 'El alias debe tener entre 2 y 40 caracteres.');
        const perfil = await transaccion(async c => {
            const usuario = await usuarioSesion(c, hash, true);
            const { rows } = await c.query(`UPDATE ${esquema}.usuario SET alias=$2 WHERE id=$1 RETURNING ${campos}`, [usuario.id, datos.alias.trim()]);
            return rows[0];
        });
        responder(respuesta, 200, perfil);
    } else if ((metodo === 'PATCH' || metodo === 'PUT') && ruta === '/api/usuarios/preferencias') {
        const datos = await leerJson(solicitud);
        if (typeof datos.respaldoContactos !== 'boolean') throw new ErrorApi(400, 'El consentimiento debe ser verdadero o falso.');
        const perfil = await transaccion(async c => {
            const usuario = await usuarioSesion(c, hash, true);
            const { rows } = await c.query(`UPDATE ${esquema}.usuario SET respaldo_contactos=$2 WHERE id=$1 RETURNING ${campos}`, [usuario.id, datos.respaldoContactos]);
            if (!datos.respaldoContactos) await c.query(`DELETE FROM ${esquema}.respaldo_contactos WHERE usuario_id=$1`, [usuario.id]);
            return rows[0];
        });
        responder(respuesta, 200, perfil);
    } else if (metodo === 'POST' && ruta === '/v1/contactos/respaldo') {
        const datos = await leerJson(solicitud, 32768);
        if (!contactosValidos(datos.contactos)) throw new ErrorApi(400, 'Lista de contactos no válida (máximo 100).');
        await transaccion(async c => {
            const usuario = await usuarioSesion(c, hash, true);
            if (datos.usuarioId !== usuario.id || !usuario.respaldoContactos) throw new ErrorApi(403, 'Respaldo no autorizado.');
            const contactos = datos.contactos.map(({id,nombre,telefono,esFavorito}) => ({id,nombre:nombre.trim(),telefono,esFavorito}));
            await c.query(`INSERT INTO ${esquema}.respaldo_contactos(usuario_id,contactos) VALUES($1,$2::jsonb)
                ON CONFLICT(usuario_id) DO UPDATE SET contactos=EXCLUDED.contactos, actualizado_en=now()`, [usuario.id, JSON.stringify(contactos)]);
        });
        responder(respuesta, 204);
    } else if (metodo === 'GET' && ruta === '/v1/contactos/respaldo') {
        const contactos = await transaccion(async c => {
            const usuario = await usuarioSesion(c, hash, true);
            if (!usuario.respaldoContactos) throw new ErrorApi(403, 'Respaldo no autorizado.');
            const { rows } = await c.query(`SELECT contactos FROM ${esquema}.respaldo_contactos WHERE usuario_id=$1`, [usuario.id]);
            return rows[0]?.contactos || [];
        });
        responder(respuesta, 200, {contactos});
    } else throw new ErrorApi(404, 'Ruta de cuenta no encontrada.');
    return true;
}
