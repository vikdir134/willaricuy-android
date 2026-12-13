import { autorizarDemo, requiereClaveDemo, tieneClaveDemo } from './acceso-demo.js';
import { atenderAyuda } from './ayuda.js';
import { manejarCuenta, autenticarCuenta } from './cuenta.js';
import { credencialReceptor } from './receptores.js';
import { createHash } from 'node:crypto';
import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { consultas } from './consultas.js';
import { db } from './db.js';
import { crearManejadorForo, ErrorForo } from './foro.js';
import { procesarAvisos, validarMensajeria, estadoMensajeria } from './notificaciones.js';
import {
    ErrorApi, consultarParticipacion, guardarParticipacion, actualizarToken, listarAlertas, verAlerta,
    emitirAlerta, responderAlerta, cancelarAlerta, compartirZona, moverAlerta,
} from './servicio.js';

const UUID = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

function responder(respuesta, codigo, datos) {
    respuesta.writeHead(codigo, {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
    });
    respuesta.end(datos === undefined ? undefined : JSON.stringify(datos));
}

function obtenerCredencial(solicitud) {
    const sesion = /^Bearer cuenta\.([0-9a-f]{64})$/.exec(solicitud.headers.authorization || '');
    if (sesion) return credencialReceptor(sesion[1]);
    const coincidencia = /^Bearer ([0-9a-f]{64})$/.exec(solicitud.headers.authorization || '');
    if (!coincidencia) throw new ErrorApi(401, 'No encontramos la credencial de esta instalación.');
    // En la base de datos guardo el resumen, mientras el secreto queda en el dispositivo.
    return createHash('sha256').update(coincidencia[1]).digest('hex');
}

async function leerJson(solicitud, maximo = 4096) {
    if (!/^application\/json(?:\s*;|$)/i.test(solicitud.headers['content-type'] || '')) {
        throw new ErrorApi(415, 'La solicitud debe estar en formato JSON.');
    }

    const partes = [];
    let longitud = 0;
    for await (const parte of solicitud.iterator({ destroyOnReturn: false })) {
        longitud += parte.length;
        if (longitud > maximo) {
            solicitud.resume();
            throw new ErrorApi(413, 'La solicitud es demasiado grande.');
        }
        partes.push(parte);
    }

    let datos;
    try {
        datos = JSON.parse(Buffer.concat(partes).toString('utf8'));
    } catch {
        throw new ErrorApi(400, 'No se pudo leer la solicitud.');
    }
    if (!datos || typeof datos !== 'object' || Array.isArray(datos)) {
        throw new ErrorApi(400, 'La solicitud debe contener un objeto JSON.');
    }
    return datos;
}

function validarCoordenadas({ latitud, longitud, precisionM, edadMs }) {
    if (!Number.isFinite(latitud) || Math.abs(latitud) > 90
        || !Number.isFinite(longitud) || Math.abs(longitud) > 180) {
        throw new ErrorApi(400, 'La ubicación enviada no es válida.');
    }
    if (!Number.isFinite(precisionM) || precisionM < 0.01 || precisionM > 100
        || !Number.isInteger(edadMs) || edadMs < 0 || edadMs > 120000) {
        throw new ErrorApi(400, 'Se necesita una ubicación reciente con un margen de hasta 100 m.');
    }
}

function validarToken(token) {
    if (token !== null && (typeof token !== 'string' || !/^\S{1,4096}$/.test(token))) {
        throw new ErrorApi(400, 'El token de notificaciones no es válido.');
    }
}

const atenderForo = crearManejadorForo(db, responder, leerJson, autenticarCuenta);

export const servidor = createServer({ requestTimeout: 15000 }, async (solicitud, respuesta) => {
    try {
        const url = new URL(solicitud.url, 'http://localhost');
        const ruta = url.pathname;
        const metodo = solicitud.method;

        if (metodo === 'GET' && ruta === '/api/salud') {
            const { rows } = await db.query(consultas.verificar);
            const { migracion, foro } = rows[0];
            return responder(respuesta, migracion ? 200 : 503, { baseDatos: true, migracion, foro });
        }

        if (!autorizarDemo(solicitud.headers['x-willaricuy-demo'])) {
            return responder(respuesta, 403, { mensaje: 'Esta demostración requiere una compilación autorizada.' });
        }

        if (metodo === 'GET' && ruta === '/api/comunidad/mensajeria') {
            const { rows: [estado] } = await db.query("SELECT to_regclass('willaricuy.encuentro_alerta') IS NOT NULL AS gps");
            return responder(respuesta, 200, { ...estadoMensajeria(), gpsMutuo: estado.gps });
        }
        if (await manejarCuenta(solicitud, respuesta, ruta, metodo, leerJson, responder)) return;
        if (ruta === '/api/ayuda' || ruta.startsWith('/api/ayuda/')) {
            return await atenderAyuda(solicitud, respuesta, url, leerJson, responder);
        }
        if (ruta.startsWith('/api/foro/')) return await atenderForo(solicitud, respuesta, ruta);

        const credencial = await obtenerCredencial(solicitud);
        const comunidad = '/api/comunidad';

        if (metodo === 'GET' && ruta === comunidad + '/participacion') {
            return responder(respuesta, 200, await consultarParticipacion(credencial));
        }

        if (metodo === 'PUT' && ruta === comunidad + '/participacion') {
            const datos = await leerJson(solicitud);
            if (typeof datos.activo !== 'boolean') throw new ErrorApi(400, 'Indica si deseas participar.');
            if (datos.activo) validarCoordenadas(datos);
            if ('tokenFcm' in datos) validarToken(datos.tokenFcm);
            return responder(respuesta, 200, await guardarParticipacion(credencial, datos));
        }

        if (metodo === 'PUT' && ruta === comunidad + '/participacion/token') {
            const { tokenFcm } = await leerJson(solicitud);
            validarToken(tokenFcm);
            await actualizarToken(credencial, tokenFcm);
            return responder(respuesta, 204);
        }

        if (ruta === comunidad + '/alertas') {
            if (metodo === 'GET') {
                const tipo = url.searchParams.get('tipo');
                if (tipo !== 'emitidas' && tipo !== 'recibidas') {
                    throw new ErrorApi(400, 'Elige alertas emitidas o recibidas.');
                }
                return responder(respuesta, 200, await listarAlertas(credencial, tipo));
            }
            if (metodo === 'POST') {
                const datos = await leerJson(solicitud);
                if (typeof datos.id !== 'string' || !UUID.test(datos.id)) {
                    throw new ErrorApi(400, 'El identificador de la alerta no es válido.');
                }
                validarCoordenadas(datos);
                return responder(respuesta, 201, await emitirAlerta(credencial, datos));
            }
        }

        const [ , version, modulo, recurso, id, accion, extra ] = ruta.split('/');
        if (version === 'api' && modulo === 'comunidad' && recurso === 'alertas'
            && UUID.test(id || '') && extra === undefined) {
            if (metodo === 'GET' && accion === undefined) {
                return responder(respuesta, 200, await verAlerta(credencial, id));
            }
            if (metodo === 'PUT' && accion === 'ubicacion') {
                const posicion = await leerJson(solicitud);
                validarCoordenadas(posicion);
                return responder(respuesta, 200, await moverAlerta(credencial, id, posicion));
            }
            if (metodo === 'PUT' && accion === 'zona') {
                const { compartir } = await leerJson(solicitud);
                if (typeof compartir !== 'boolean') throw new ErrorApi(400, 'Indica si deseas compartir.');
                return responder(respuesta, 200, await compartirZona(credencial, id, compartir));
            }
            if (metodo === 'PUT' && accion === 'respuesta') {
                const { respuesta: decision, punto } = await leerJson(solicitud);
                if (punto != null) validarCoordenadas(punto);
                if (decision !== 'ACEPTADA' && decision !== 'RECHAZADA') {
                    throw new ErrorApi(400, 'Elige aceptar o rechazar la solicitud.');
                }
                return responder(respuesta, 200, await responderAlerta(credencial, id, decision, punto));
            }
            if (metodo === 'PUT' && accion === 'cancelacion') {
                return responder(respuesta, 200, await cancelarAlerta(credencial, id));
            }
        }

        throw new ErrorApi(404, 'No encontramos la ruta solicitada.');
    } catch (error) {
        if (error instanceof ErrorApi || error instanceof ErrorForo) {
            return responder(respuesta, error.codigo, { mensaje: error.message });
        }

        console.error('No se pudo procesar una solicitud.', error.code || '');
        return responder(respuesta, 503, { mensaje: 'El servicio no respondió. Intenta nuevamente.' });
    }
});

function ejecutarPeriodicamente(operacion, intervalo, mensaje) {
    let enCurso = false;
    const ejecutar = async () => {
        if (enCurso) return;
        enCurso = true;
        try {
            await operacion();
        } catch (error) {
            console.error(mensaje, error.code || '');
        } finally {
            enCurso = false;
        }
    };

    ejecutar();
    return setInterval(ejecutar, intervalo);
}

// Al importar el servidor para las pruebas no se inicia la limpieza ni se envía FCM.
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    if (requiereClaveDemo() && !tieneClaveDemo()) {
        console.error('Para habilitar cuentas de demostración fuera del equipo, configura DEMO_ACCESS_KEY.');
        process.exit(1);
    }

    const puerto = Number(process.env.PORT || 3000);
    const host = process.env.HOST || '127.0.0.1';

    servidor.listen(puerto, host, () => {
        console.log(`API comunitaria en http://${host}:${puerto}`);
    });

    const limpieza = ejecutarPeriodicamente(
        () => db.query(consultas.depurarDatos), 60000, 'No se pudo limpiar la ubicación vencida.',
    );
    void validarMensajeria();
    const avisos = ejecutarPeriodicamente(procesarAvisos, 5000, 'Firebase no pudo enviar los avisos.');

    for (const señal of ['SIGINT', 'SIGTERM']) {
        process.once(señal, () => {
            clearInterval(limpieza);
            clearInterval(avisos);
            servidor.close(() => db.end());
        });
    }
}
