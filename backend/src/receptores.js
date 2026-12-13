import { OAuth2Client } from 'google-auth-library';
import { db, transaccion } from './db.js';
import { correoNormalizado, crearToken, hashToken } from './cuenta-seguridad.js';
import { ErrorApi } from './servicio.js';

const google = new OAuth2Client();
function clienteGoogle() {
    const id = process.env.GOOGLE_WEB_CLIENT_ID?.trim();
    if (!id) throw new ErrorApi(503, 'Falta configurar el cliente de Google para verificar la cuenta.');
    return id;
}

// El reto pertenece a una sola sesión. Una nueva solicitud invalida la anterior.
export async function prepararVerificacion(hash) {
    const nonce = crearToken();
    const { rows: [sesion] } = await db.query(`
        UPDATE willaricuy_cuenta.sesion SET reto_hash=$2, reto_expira_en=now()+interval '5 minutes'
        WHERE token_hash=$1 AND expira_en>now() RETURNING dispositivo_id`, [hash, hashToken(nonce)]);
    if (!sesion) throw new ErrorApi(401, 'Vuelve a iniciar sesión.');
    if (sesion.dispositivo_id) return { vinculada: true };
    return { vinculada: false, clienteId: clienteGoogle(), nonce };
}

export async function vincularReceptor(hash, idToken) {
    if (typeof idToken !== 'string' || !idToken) throw new ErrorApi(400, 'Falta la verificación de Google.');
    const audience = clienteGoogle();
    let identidad;
    try {
        const ticket = await google.verifyIdToken({ idToken, audience });
        identidad = ticket.getPayload();
    } catch {
        throw new ErrorApi(403, 'No se pudo verificar tu identidad con Google.');
    }
    if (!identidad?.sub || !identidad.nonce || identidad.email_verified !== true) {
        throw new ErrorApi(403, 'Se requiere una cuenta de Google con correo verificado.');
    }
    try {
        return await transaccion(async c => {
            const { rows: [sesion] } = await c.query(`
                SELECT s.usuario_id, u.correo, u.comunidad_id
                FROM willaricuy_cuenta.sesion s JOIN willaricuy_cuenta.usuario u ON u.id=s.usuario_id
                WHERE s.token_hash=$1 AND s.expira_en>now() AND s.dispositivo_id IS NULL
                  AND s.reto_hash=$2 AND s.reto_expira_en>now() FOR UPDATE OF u,s`, [hash, hashToken(identidad.nonce)]);
            if (!sesion) throw new ErrorApi(409, 'La verificación venció o ya se usó. Vuelve a empezar.');
            if (correoNormalizado(identidad.email) !== sesion.correo) {
                throw new ErrorApi(403, 'Elige en Google el mismo correo que usas en tu perfil.');
            }

            // La identidad estable de Google es sub. El correo solo comprueba la coincidencia con el perfil.
            const { rows: [previa] } = await c.query(`
                SELECT u.usuario_id, u.estado, u.tipo_cuenta FROM willaricuy.identidad_acceso i
                JOIN willaricuy.usuario u USING (usuario_id)
                WHERE i.proveedor='GOOGLE' AND i.identificador_externo=$1 FOR UPDATE OF u`, [identidad.sub]);
            if (sesion.comunidad_id && sesion.comunidad_id !== previa?.usuario_id) {
                throw new ErrorApi(409, 'Este perfil ya está asociado a otra identidad.');
            }
            if (previa && (previa.estado !== 'ACTIVO' || previa.tipo_cuenta !== 'REGISTRADO')) {
                throw new ErrorApi(403, 'La cuenta comunitaria no está habilitada.');
            }
            let usuario = previa?.usuario_id;
            if (!usuario) {
                const alta = await c.query('INSERT INTO willaricuy.usuario DEFAULT VALUES RETURNING usuario_id');
                usuario = alta.rows[0].usuario_id;
                await c.query(`INSERT INTO willaricuy.identidad_acceso
                    (usuario_id, proveedor, identificador_externo, verificado_en)
                    VALUES ($1,'GOOGLE',$2,now())`, [usuario, identidad.sub]);
                await c.query("UPDATE willaricuy.usuario SET tipo_cuenta='REGISTRADO' WHERE usuario_id=$1", [usuario]);
            }
            await c.query('UPDATE willaricuy_cuenta.usuario SET comunidad_id=$2 WHERE id=$1', [sesion.usuario_id, usuario]);
            const equipo = await c.query(`
                INSERT INTO willaricuy.dispositivo (usuario_id, credencial_hash, credencial_expira_en)
                SELECT $1, $2, expira_en FROM willaricuy_cuenta.sesion WHERE token_hash=$3
                RETURNING dispositivo_id`, [usuario, hashToken(crearToken()), hash]);
            await c.query(`UPDATE willaricuy_cuenta.sesion SET dispositivo_id=$2, reto_hash=NULL, reto_expira_en=NULL
                WHERE token_hash=$1`, [hash, equipo.rows[0].dispositivo_id]);
            return { vinculada: true };
        });
    } catch (error) {
        if (error.code === '23505') throw new ErrorApi(409, 'Esa identidad ya está vinculada a otro perfil.');
        throw error;
    }
}

export async function credencialReceptor(token) {
    const { rows: [dispositivo] } = await db.query(`
        SELECT d.credencial_hash FROM willaricuy_cuenta.sesion s
        JOIN willaricuy_cuenta.usuario u ON u.id=s.usuario_id
        JOIN willaricuy.dispositivo d ON d.dispositivo_id=s.dispositivo_id AND d.usuario_id=u.comunidad_id
        WHERE s.token_hash=$1 AND s.expira_en>now() AND d.revocado_en IS NULL AND d.credencial_expira_en>now()`,
    [hashToken(token)]);
    if (!dispositivo) throw new ErrorApi(401, 'Inicia sesión y verifica tu cuenta para participar.');
    return dispositivo.credencial_hash;
}
