const UUID = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const TAMANO_FOTO = 1024 * 1024;
const listarPublicaciones = `
    SELECT p.id, p.tipo, d.nombre AS distrito, p.estado,
        CASE WHEN p.estado = 'APROBADA' THEN p.texto_publico ELSE p.relato END AS mensaje,
        (SELECT count(*)::int FROM willaricuy_foro.abrazo a WHERE a.publicacion_id=p.id) AS abrazos,
        EXISTS (SELECT 1 FROM willaricuy_foro.abrazo a WHERE a.publicacion_id=p.id AND a.usuario_id=$1) AS "abrazoEnviado",
        (SELECT count(*)::int FROM willaricuy_foro.comentario c WHERE c.publicacion_id=p.id) AS "cantidadComentarios",
        COALESCE(p.usuario_id = $1::uuid, false) AS propia,
        trunc(extract(epoch FROM p.creada_en) * 1000)::bigint AS fecha
    FROM willaricuy_foro.publicaciones p
    JOIN willaricuy_foro.distritos d ON d.id = p.distrito_id
    WHERE p.estado = 'APROBADA' OR p.usuario_id = $1::uuid
    ORDER BY p.creada_en DESC, p.id DESC`;

const listarDistritos = `
    SELECT d.id, d.nombre, d.latitud, d.longitud, count(p.id)::int AS reportes
    FROM willaricuy_foro.distritos d
    LEFT JOIN willaricuy_foro.publicaciones p ON p.distrito_id = d.id
        AND p.estado = 'APROBADA'
    GROUP BY d.id ORDER BY d.nombre`;

const publicacionesDistrito = `
    SELECT p.id, p.texto_publico AS mensaje,
        trunc(extract(epoch FROM p.creada_en) * 1000)::bigint AS fecha
    FROM willaricuy_foro.publicaciones p
    WHERE p.distrito_id = $1 AND p.estado = 'APROBADA'`;
const orden = ' ORDER BY p.creada_en DESC, p.id DESC';
const listarRecientes = publicacionesDistrito + orden + ' LIMIT 5';
// Compatibilidad con las versiones que solo consultaban avisos del lugar.
const listarAvisos = publicacionesDistrito + " AND p.tipo = 'AVISO'" + orden;

export class ErrorForo extends Error {
    constructor(codigo, mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }
}

export async function decidirPublicacion(db, id, estado, texto = null, revisor = null) {
    const { rows } = await db.query(`UPDATE willaricuy_foro.publicaciones
        SET estado = $2, texto_publico = CASE WHEN $2 = 'APROBADA' THEN COALESCE($3, relato) END,
            revisada_en = now(), revisor_id = $4
        WHERE id = $1 AND estado = 'EN_REVISION'
            AND ($4::uuid IS NULL OR (usuario_id IS DISTINCT FROM $4 AND EXISTS (
                SELECT 1 FROM willaricuy_cuenta.usuario WHERE id=$4 AND rol='APROBADOR')))
        RETURNING estado`, [id, estado, texto, revisor]);
    if (!rows[0]) throw new ErrorForo(404, 'No hay una publicación pendiente con ese ID.');
    return rows[0].estado;
}

function fotoJpeg(valor) {
    if (valor == null) return null;
    if (typeof valor !== 'string' || valor.length > 4 * Math.ceil(TAMANO_FOTO / 3)
        || !/^[A-Za-z0-9+/]+={0,2}$/.test(valor)) {
        throw new ErrorForo(400, 'Adjunta una foto JPEG de hasta 1 MB.');
    }
    const foto = Buffer.from(valor, 'base64');
    if (foto.length < 4 || foto.length > TAMANO_FOTO || foto[0] !== 0xff || foto[1] !== 0xd8
        || foto[foto.length - 2] !== 0xff || foto[foto.length - 1] !== 0xd9) {
        throw new ErrorForo(400, 'La foto no es un JPEG válido.');
    }
    return foto;
}

function validarPublicacion(datos) {
    const mensaje = typeof datos.mensaje === 'string' ? datos.mensaje.trim() : '';
    const referencia = typeof datos.referencia === 'string' ? datos.referencia.trim() : '';
    const { id, tipo, distrito } = datos;
    if (typeof id !== 'string' || !UUID.test(id) || !['MENSAJE', 'AVISO'].includes(tipo)
        || typeof distrito !== 'string' || !/^[a-z-]{1,32}$/.test(distrito)
        || !mensaje || mensaje.length > 1000 || referencia.length > 200
        || (tipo === 'AVISO' && !referencia)) {
        throw new ErrorForo(400, 'Revisa el mensaje, el distrito y la referencia del lugar.');
    }
    return { id, tipo, distrito, mensaje, referencia: referencia || null, foto: fotoJpeg(datos.foto) };
}

export function crearManejadorForo(db, responder, leerJson, autenticarCuenta) {
    async function enviar(solicitud, autora) {
        const datos = validarPublicacion(await leerJson(solicitud, 1_405_000));
        const { rows } = await db.query(`INSERT INTO willaricuy_foro.publicaciones
            (id, usuario_id, tipo, distrito_id, relato, referencia, foto)
            SELECT $1::uuid, $2::uuid, $3::text, d.id, $5::text, $6::text, $7::bytea
            FROM willaricuy_foro.distritos d WHERE d.id = $4
            ON CONFLICT (id) DO NOTHING RETURNING id, estado`,
        [datos.id, autora, datos.tipo, datos.distrito, datos.mensaje, datos.referencia, datos.foto]);
        if (rows[0]) return rows[0];
        const anterior = await db.query(`SELECT id, estado FROM willaricuy_foro.publicaciones
            WHERE id = $1 AND usuario_id = $2`, [datos.id, autora]);
        if (anterior.rows[0]) return anterior.rows[0];
        throw new ErrorForo(400, 'El distrito o el envío no es válido.');
    }

    return async function atenderForo(solicitud, respuesta, ruta) {
        const metodo = solicitud.method;
        // Rutas antiguas no aceptan ni crean cuentas separadas del foro.
        if (['/api/foro/registro', '/api/foro/sesion', '/api/foro/sesion/cerrar'].includes(ruta)) {
            throw new ErrorForo(410, 'Usa el registro o inicio de sesión general de Willaricuy.');
        }
        const { id: usuarioId, rol } = await autenticarCuenta(solicitud);
        if (ruta.startsWith('/api/foro/revision')) {
            if (rol !== 'APROBADOR') throw new ErrorForo(403, 'Solo el equipo de revisión puede acceder.');
            if (metodo === 'GET' && ruta === '/api/foro/revision') {
                const { rows } = await db.query(`SELECT p.id, p.tipo, d.nombre AS distrito,
                    left(p.relato, 140) AS resumen, trunc(extract(epoch FROM p.creada_en)*1000)::bigint AS fecha
                    FROM willaricuy_foro.publicaciones p JOIN willaricuy_foro.distritos d ON d.id=p.distrito_id
                    WHERE p.estado='EN_REVISION' AND p.usuario_id IS DISTINCT FROM $1
                    ORDER BY p.creada_en, p.id`, [usuarioId]);
                return responder(respuesta, 200, rows);
            }
            const id = /^\/api\/foro\/revision\/([^/]+)$/.exec(ruta)?.[1];
            if (!UUID.test(id || '')) throw new ErrorForo(404, 'Publicación no encontrada.');
            if (metodo === 'GET') {
                const { rows } = await db.query(`SELECT p.tipo, d.nombre AS distrito, p.relato, p.referencia, p.foto
                    FROM willaricuy_foro.publicaciones p JOIN willaricuy_foro.distritos d ON d.id=p.distrito_id
                    WHERE p.id=$1 AND p.estado='EN_REVISION' AND p.usuario_id IS DISTINCT FROM $2`, [id, usuarioId]);
                if (!rows[0]) throw new ErrorForo(404, 'La publicación ya no está pendiente.');
                return responder(respuesta, 200, { ...rows[0], foto: rows[0].foto?.toString('base64') });
            }
            if (metodo === 'PUT') {
                const { estado, texto } = await leerJson(solicitud, 8192);
                if (!['APROBADA', 'RECHAZADA'].includes(estado) || (estado === 'APROBADA' &&
                    (typeof texto !== 'string' || !texto.trim() || texto.length > 1000 || texto.includes('\0')))) {
                    throw new ErrorForo(400, 'Revisa la decisión y el texto público.');
                }
                const resultado = await decidirPublicacion(db, id, estado,
                    estado === 'APROBADA' ? texto.trim() : null, usuarioId);
                return responder(respuesta, 200, { estado: resultado });
            }
        }
        if (metodo === 'GET' && ruta === '/api/foro/distritos') {
            const { rows } = await db.query(listarDistritos);
            return responder(respuesta, 200, rows);
        }
        const distrito = /^\/api\/foro\/distritos\/([a-z-]{1,32})\/(avisos|publicaciones)$/.exec(ruta);
        if (metodo === 'GET' && distrito) {
            const { rows } = await db.query(distrito[2] === 'avisos' ? listarAvisos : listarRecientes, [distrito[1]]);
            return responder(respuesta, 200, rows);
        }
        const accion = /^\/api\/foro\/publicaciones\/([^/]+)\/(abrazo|comentarios)$/.exec(ruta);
        if (accion && UUID.test(accion[1])) {
            const [, id, tipo] = accion;
            const aprobada = "SELECT id FROM willaricuy_foro.publicaciones WHERE id=$1 AND estado='APROBADA'";
            const acceso = await db.query(aprobada, [id]);
            if (!acceso.rows.length) throw new ErrorForo(404, 'Publicación no disponible.');
            if (tipo === 'comentarios' && metodo === 'GET') {
                const { rows } = await db.query(
                    'SELECT texto FROM willaricuy_foro.comentario WHERE publicacion_id=$1 ORDER BY creado_en, solicitud',
                    [id]);
                return responder(respuesta, 200, rows);
            }
            if (metodo === 'PUT' && tipo === 'abrazo') {
                const { activo } = await leerJson(solicitud, 1024);
                if (typeof activo !== 'boolean') throw new ErrorForo(400, 'Indica si deseas dar un abrazo.');
                await db.query(activo
                    ? 'INSERT INTO willaricuy_foro.abrazo (publicacion_id, usuario_id) VALUES ($1,$2) ON CONFLICT DO NOTHING'
                    : 'DELETE FROM willaricuy_foro.abrazo WHERE publicacion_id=$1 AND usuario_id=$2',
                    [id, usuarioId]);
                return responder(respuesta, 200, { activo });
            }
            if (metodo === 'POST' && tipo === 'comentarios') {
                const { texto, solicitud: clave } = await leerJson(solicitud, 4096);
                if (!UUID.test(clave) || typeof texto !== 'string' || !texto.trim() ||
                    texto.trim().length > 400 || texto.includes('\0')) {
                    throw new ErrorForo(400, 'Escribe un comentario de 1 a 400 caracteres.');
                }
                await db.query('INSERT INTO willaricuy_foro.comentario (publicacion_id, usuario_id, solicitud, texto) ' +
                    'VALUES ($1,$2,$3,$4) ON CONFLICT DO NOTHING', [id, usuarioId, clave, texto.trim()]);
                return responder(respuesta, 200, { guardado: true });
            }
        }
        if (ruta === '/api/foro/publicaciones') {
            if (metodo === 'GET') {
                const { rows } = await db.query(listarPublicaciones, [usuarioId]);
                return responder(respuesta, 200, rows);
            }
            if (metodo === 'POST') {
                return responder(respuesta, 201, await enviar(solicitud, usuarioId));
            }
        }
        throw new ErrorForo(404, 'No encontramos la ruta solicitada.');
    };
}
