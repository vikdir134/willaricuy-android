import { db, transaccion } from './db.js';
import { consultas } from './consultas.js';

export class ErrorApi extends Error {
    constructor(codigo, mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }
}

async function obtenerDispositivo(conexion, credencial) {
    const { rows: [dispositivo] } = await conexion.query(consultas.bloquearDispositivo, [credencial]);
    if (dispositivo?.invitado_vencido) {
        throw new ErrorApi(410, 'La credencial de invitado venció.');
    }
    if (dispositivo && !dispositivo.vigente) {
        throw new ErrorApi(403, 'La cuenta o la credencial de este dispositivo ya no está activa.');
    }
    return dispositivo;
}

function exigirCuenta(dispositivo) {
    if (!dispositivo?.verificada) {
        throw new ErrorApi(403, 'Para recibir alertas, vincula este dispositivo a una cuenta verificada.');
    }
}

async function guardarToken(conexion, dispositivoId, token) {
    try {
        if (token) await conexion.query(consultas.liberarTokenCaducado, [token]);
        const { rowCount } = await conexion.query(consultas.actualizarToken, [dispositivoId, token]);
        if (!rowCount) throw new ErrorApi(409, 'Actualiza tu ubicación para recibir avisos.');
    } catch (error) {
        if (error.code === '23505') throw new ErrorApi(409, 'El token ya está vinculado a otro dispositivo.');
        throw error;
    }
}

export async function consultarParticipacion(credencial) {
    const { rows: [estado] } = await db.query(consultas.consultarParticipacion, [credencial]);
    exigirCuenta(estado);
    return estado;
}

export function guardarParticipacion(credencial, datos) {
    return transaccion(async (conexion) => {
        const dispositivo = await obtenerDispositivo(conexion, credencial);
        if (!datos.activo) {
            if (dispositivo?.verificada) {
                await conexion.query(consultas.retirarAyudante, [dispositivo.usuario_id, null]);
                await conexion.query(consultas.pausarParticipacion, [dispositivo.usuario_id]);
            }
            return { activo: false, expiraEn: null };
        }

        exigirCuenta(dispositivo);
        if (!datos.tokenFcm) throw new ErrorApi(409, 'Activa las notificaciones antes de participar.');
        const { usuario_id, dispositivo_id } = dispositivo;
        await conexion.query(consultas.habilitarParticipacion, [usuario_id]);
        const { rows } = await conexion.query(consultas.actualizarUbicacion, [
            dispositivo_id, usuario_id, datos.latitud, datos.longitud, datos.precisionM, datos.edadMs,
        ]);
        await guardarToken(conexion, dispositivo_id, datos.tokenFcm);
        return rows[0];
    });
}

export function actualizarToken(credencial, token) {
    return transaccion(async (conexion) => {
        const dispositivo = await obtenerDispositivo(conexion, credencial);
        exigirCuenta(dispositivo);
        await guardarToken(conexion, dispositivo.dispositivo_id, token);
    });
}

export async function listarAlertas(credencial, tipo) {
    const { rows } = await db.query(consultas.alertasVisibles, [credencial, null, tipo, null]);
    return rows;
}

// Solo guardamos el consentimiento para una muestra concreta. Ninguna coordenada queda en memoria.
// Al reiniciar este servidor o renovar la participación se requiere otra autorización.
const permisos = new Map();

function vigentes(id) {
    const lista = permisos.get(id);
    return lista && Object.fromEntries([...lista].map(([equipo, permiso]) => [equipo, permiso.muestra]));
}

export async function compartirZona(credencial, id, compartir) {
    const { equipo, muestra } = await transaccion(async conexion => {
        const actor = await obtenerDispositivo(conexion, credencial);
        exigirCuenta(actor);
        const { rows: [alerta] } = await conexion.query(consultas.bloquearAlerta, [actor.usuario_id, id]);
        if (!alerta?.activa || alerta.respuesta !== 'ACEPTADA') {
            throw new ErrorApi(409, 'Solo puedes compartir en una solicitud activa que aceptaste.');
        }
        if (alerta.encuentro && compartir) throw new ErrorApi(409, 'Abre la versión actualizada para compartir tu GPS.');
        if (!compartir) await conexion.query(consultas.retirarAyudante, [actor.usuario_id, id]);
        const equipo = actor.dispositivo_id;
        const { rows: [zona] } = await conexion.query(consultas.muestraParaCompartir, [equipo]);
        if (compartir && !zona) throw new ErrorApi(409, 'Renueva tu participación antes de compartir.');
        return { equipo, muestra: zona?.muestra };
    });
    const lista = permisos.get(id) ?? new Map();
    clearTimeout(lista.get(equipo)?.temporizador);
    lista.delete(equipo);
    if (compartir) {
        const temporizador = setTimeout(() => {
            lista.delete(equipo);
            if (!lista.size) permisos.delete(id);
        }, 900_000);
        temporizador.unref();
        lista.set(equipo, { muestra, temporizador });
    }
    if (lista.size) permisos.set(id, lista);
    else permisos.delete(id);
    return verAlerta(credencial, id);
}

export function moverAlerta(credencial, id, { latitud, longitud, precisionM }) {
    return transaccion(async conexion => {
        const actor = await obtenerDispositivo(conexion, credencial);
        if (!actor) throw new ErrorApi(404, 'Alerta no disponible.');
        const { rows: [sesion] } = await conexion.query(consultas.moverOrigen, [id, actor.dispositivo_id]);
        if (!sesion) {
            if (!actor.verificada) throw new ErrorApi(404, 'Alerta no disponible.');
            const { rows: [alerta] } = await conexion.query(consultas.bloquearAlerta, [actor.usuario_id, id]);
            if (!alerta?.activa || alerta.respuesta !== 'ACEPTADA' || !alerta.encuentro) {
                throw new ErrorApi(404, 'Alerta no disponible.');
            }
            const actualizada = await conexion.query(consultas.moverAyudante, [id, actor.dispositivo_id, latitud, longitud]);
            if (!actualizada.rowCount) throw new ErrorApi(409, 'Ya no compartes tu ubicación.');
            return verAlerta(credencial, id, conexion);
        }
        const cambio = await conexion.query(consultas.moverPosicion, [sesion.sesion_id, latitud, longitud, precisionM]);
        if (cambio.rowCount !== 1) throw new ErrorApi(409, 'Ubicación no disponible.');
        return verAlerta(credencial, id, conexion);
    });
}

export async function verAlerta(credencial, id, conexion = db) {
    const { rows } = await conexion.query(consultas.alertasVisibles, [credencial, id, 'todas', vigentes(id) ?? null]);
    if (!rows.length) throw new ErrorApi(404, 'No encontramos esta alerta.');
    return rows[0];
}

export function emitirAlerta(credencial, { id, latitud, longitud, precisionM, encuentro }) {
    return transaccion(async (conexion) => {
        await conexion.query(consultas.bloquearInstalacion, [credencial]);
        const dispositivo = await obtenerDispositivo(conexion, credencial)
            ?? (await conexion.query(consultas.registrarInvitado, [credencial])).rows[0];
        const { usuario_id, dispositivo_id } = dispositivo;

        const existente = await conexion.query(consultas.buscarAlertaExistente, [dispositivo_id, id]);
        if (existente.rowCount) return verAlerta(credencial, existente.rows[0].alerta_id, conexion);

        const recientes = await conexion.query(consultas.contarAlertasRecientes, [usuario_id]);
        if (recientes.rows[0].cantidad >= 3) {
            throw new ErrorApi(429, 'Ya enviaste varias alertas. Espera unos minutos.');
        }

        const creada = await conexion.query(consultas.crearAlerta, [id, usuario_id, dispositivo_id, latitud, longitud]);
        if (!creada.rowCount) throw new ErrorApi(409, 'Esta solicitud ya existe.');
        await conexion.query(consultas.registrarPosicion, [id, latitud, longitud, precisionM]);
        if (encuentro === true) await conexion.query(consultas.autorizarEncuentro, [id, usuario_id, dispositivo_id, null, null]);
        await conexion.query(consultas.elegirDestinatarios, [id]);
        return verAlerta(credencial, id, conexion);
    });
}

export function responderAlerta(credencial, id, respuesta, punto) {
    return transaccion(async (conexion) => {
        const dispositivo = await obtenerDispositivo(conexion, credencial);
        exigirCuenta(dispositivo);
        const { rows: [alerta] } = await conexion.query(consultas.bloquearAlerta, [dispositivo.usuario_id, id]);
        if (!alerta) throw new ErrorApi(404, 'No encontramos esta alerta.');
        if (!alerta.activa) throw new ErrorApi(409, 'La alerta ya terminó.');
        if (['PENDIENTE', 'VISTA'].includes(alerta.respuesta)) {
            await conexion.query(consultas.responderAlerta, [dispositivo.usuario_id, id, respuesta]);
        } else if (alerta.respuesta !== respuesta) {
            throw new ErrorApi(409, 'Ya respondiste a esta alerta.');
        }
        if (punto) {
            if (!alerta.encuentro || respuesta !== 'ACEPTADA') throw new ErrorApi(409, 'Esta alerta no admite GPS mutuo.');
            await conexion.query(consultas.autorizarEncuentro, [id, dispositivo.usuario_id, dispositivo.dispositivo_id,
                punto.latitud, punto.longitud]);
        }
        return verAlerta(credencial, id, conexion);
    });
}

export function cancelarAlerta(credencial, id) {
    return transaccion(async (conexion) => {
        const dispositivo = await obtenerDispositivo(conexion, credencial);
        if (!dispositivo) throw new ErrorApi(404, 'No encontramos esta alerta.');
        const { rowCount } = await conexion.query(consultas.cancelarAlerta, [dispositivo.usuario_id, id]);
        if (rowCount) {
            await conexion.query(consultas.retirarPosicion, [id]);
            await conexion.query('DELETE FROM willaricuy.encuentro_alerta WHERE alerta_id=$1', [id]);
        }
        const alerta = await verAlerta(credencial, id, conexion);
        if (alerta.respuesta !== null) throw new ErrorApi(404, 'No encontramos esta alerta.');
        return alerta;
    });
}
