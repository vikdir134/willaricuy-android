const UUID = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const TAMANO_FOTO = 1024 * 1024;
const listarPublicaciones = `
    SELECT p.id, p.tipo, d.nombre AS distrito, p.estado,
        CASE WHEN p.estado = 'APROBADA' THEN p.texto_publico ELSE p.relato END AS mensaje,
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
        AND p.tipo = 'AVISO' AND p.estado = 'APROBADA'
    GROUP BY d.id ORDER BY d.nombre`;

export class ErrorForo extends Error {
    constructor(codigo, mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }
}

export async function decidirPublicacion(db, id, estado, texto = null) {
    const { rows } = await db.query(`UPDATE willaricuy_foro.publicaciones
        SET estado = $2, texto_publico = CASE WHEN $2 = 'APROBADA' THEN COALESCE($3, relato) END,
            revisada_en = now()
        WHERE id = $1 AND estado = 'EN_REVISION' RETURNING estado`, [id, estado, texto]);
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
        const { id: usuarioId } = await autenticarCuenta(solicitud);
        if (metodo === 'GET' && ruta === '/api/foro/distritos') {
            const { rows } = await db.query(listarDistritos);
            return responder(respuesta, 200, rows);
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
