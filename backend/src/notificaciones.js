import { GoogleAuth } from 'google-auth-library';
import { consultas } from './consultas.js';
import { db } from './db.js';

const firebase = process.env.FIREBASE_PROJECT_ID?.trim();
const autenticacion = firebase && new GoogleAuth({
    scopes: ['https://www.googleapis.com/auth/firebase.messaging'],
});

// Comprobar la credencial del entorno sin notificar a ningún dispositivo.
let estadoFcm = firebase ? 'verificando' : 'sin_configuracion';
export function estadoMensajeria() {
    return { fcm: estadoFcm, verificacionGoogle: Boolean(process.env.GOOGLE_WEB_CLIENT_ID?.trim()) };
}

export async function validarMensajeria() {
    if (!autenticacion) return;
    try {
        const acceso = await autenticacion.getAccessToken();
        const respuesta = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(firebase)}/messages:send`, {
            method: 'POST',
            headers: { Authorization: 'Bearer ' + acceso, 'Content-Type': 'application/json' },
            body: JSON.stringify({ validate_only: true, message: { topic: 'willaricuy-validacion', data: { verificacion: '1' } } }),
            signal: AbortSignal.timeout(12000),
        });
        estadoFcm = respuesta.ok ? 'autorizado' : 'no_autorizado';
    } catch {
        estadoFcm = 'no_disponible';
    }
}

async function enviarAviso(aviso, acceso) {
    const segundos = Math.floor((aviso.expira_en.getTime() - Date.now()) / 1000);
    if (segundos < 1) return { reintentarEn: null };

    const destino = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(firebase)}/messages:send`;
    const respuesta = await fetch(destino, {
        method: 'POST',
        headers: {
            Authorization: `Bearer ${acceso}`,
            'Content-Type': 'application/json',
        },
        body: JSON.stringify({
            message: {
                token: aviso.token_fcm,
                // El aviso lleva solo el ID. Android consulta el detalle con su credencial.
                data: { alertaId: aviso.alerta_id },
                android: { priority: 'HIGH', ttl: `${segundos}s` },
            },
        }),
        signal: AbortSignal.timeout(8000),
    });

    if (respuesta.ok) {
        const { name } = await respuesta.json();
        estadoFcm = 'autorizado';
        return { identificador: name, reintentarEn: null };
    }

    const cuerpo = await respuesta.json().catch(() => ({}));
    const sinRegistro = cuerpo.error?.details?.some((dato) => dato.errorCode === 'UNREGISTERED');
    if (sinRegistro) {
        await db.query(consultas.retirarTokenVencido, [aviso.dispositivo_id, aviso.token_fcm]);
        return { reintentarEn: null };
    }

    const reintento = respuesta.headers.get('retry-after');
    const segundosIndicados = reintento && (Number(reintento)
        || (Date.parse(reintento) - Date.now()) / 1000);
    const espera = Math.min(3600, Math.max(60, Math.ceil(segundosIndicados || 0), 30 * aviso.intentos));
    return { reintentarEn: espera };
}

// Se puede usar el buzón incluso sin Firebase configurado o si el aviso necesita reintento.
export async function procesarAvisos() {
    if (!autenticacion) return;

    const { rows } = await db.query(consultas.reservarAvisos);
    if (!rows.length) return;

    const acceso = autenticacion.getAccessToken();
    const resultados = await Promise.allSettled(rows.map(async (aviso) => {
        let resultado = { reintentarEn: 90 };
        try {
            const token = await acceso;
            if (!token) throw new Error('Firebase no devolvió un token de acceso.');
            resultado = await enviarAviso(aviso, token);
        } finally {
            await db.query(consultas.actualizarAviso, [
                aviso.envio_id, aviso.intentos, resultado.identificador ?? null, resultado.reintentarEn,
            ]);
        }
    }));

    if (resultados.some((resultado) => resultado.status === 'rejected')) {
        console.error('Quedaron avisos de Firebase pendientes de reintento.');
    }
}
