import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { isAbsolute, join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { parseEnv } from 'node:util';
import { GoogleAuth } from 'google-auth-library';

const paquete = 'com.example.willaricuy';
const archivoAndroid = new URL('../../app/google-services.json', import.meta.url);
const entorno = new URL('../.env', import.meta.url);

function verificar(condicion, mensaje) {
    if (!condicion) throw new Error(mensaje);
}

function json(ruta) {
    try {
        return JSON.parse(readFileSync(ruta, 'utf8'));
    } catch {
        throw new Error('No se pudo leer el archivo de Google. Comprueba la ruta y el formato JSON.');
    }
}

export function configuracionAndroid(datos, variables) {
    const app = datos.client?.find(c => c.client_info?.android_client_info?.package_name === paquete);
    verificar(app?.client_info.mobilesdk_app_id && app.api_key?.some(k => k.current_key),
        'Descarga la configuración de la aplicación Android com.example.willaricuy.');
    const proyecto = datos.project_info?.project_id;
    verificar(/^[a-z][a-z0-9-]+$/.test(proyecto ?? ''), 'Falta el ID del proyecto de Firebase.');
    const clientes = app.oauth_client ?? [];
    const web = variables.GOOGLE_WEB_CLIENT_ID?.trim() || clientes.find(c => c.client_type === 3)?.client_id;
    verificar(/^[\w-]+\.apps\.googleusercontent\.com$/.test(web ?? ''),
        'Configura el cliente OAuth web y descarga el JSON actualizado o define GOOGLE_WEB_CLIENT_ID.');
    verificar(!variables.FIREBASE_PROJECT_ID?.trim() || variables.FIREBASE_PROJECT_ID.trim() === proyecto,
        'El proyecto de Android y FIREBASE_PROJECT_ID son distintos. Revisa ambos antes de continuar.');
    verificar(web.startsWith(datos.project_info.project_number + '-'),
        'El cliente OAuth web debe pertenecer al proyecto Android.');
    if (!clientes.some(c => c.client_type === 1 && c.android_info?.package_name === paquete)) {
        console.warn('Comprueba el cliente OAuth Android y su SHA-1 en Google. No aparecen en el archivo.');
    }
    return { FIREBASE_PROJECT_ID: proyecto, GOOGLE_WEB_CLIENT_ID: web };
}

export function completarEntorno(texto, datos) {
    for (const [clave, valor] of Object.entries(datos)) {
        const linea = new RegExp('^[ \\t]*' + clave + '[ \\t]*=.*$', 'm');
        const nueva = clave + '=' + JSON.stringify(valor);
        if (linea.test(texto)) texto = texto.replace(linea, () => nueva);
        else texto += '\n' + nueva + '\n';
    }
    return texto;
}

async function validarEnvio(proyecto, ruta) {
    const auth = new GoogleAuth({ keyFile: ruta || undefined, scopes: ['https://www.googleapis.com/auth/firebase.messaging'] });
    const acceso = await auth.getAccessToken().catch(() => null);
    verificar(acceso, 'No se obtuvo autorización. Comprueba la cuenta de servicio o las credenciales ADC.');
    const respuesta = await fetch('https://fcm.googleapis.com/v1/projects/' + proyecto + '/messages:send', {
        method: 'POST',
        headers: { Authorization: 'Bearer ' + acceso, 'Content-Type': 'application/json' },
        body: JSON.stringify({ validate_only: true, message: { topic: 'willaricuy-validacion', data: { verificacion: '1' } } }),
        signal: AbortSignal.timeout(12000),
    });
    verificar(respuesta.ok, 'FCM respondió HTTP ' + respuesta.status + '. Verifica la API HTTP v1 y el permiso cloudmessaging.messages.create.');
}

async function main() {
    const guardar = process.argv.includes('--guardar');
    const texto = existsSync(entorno) ? readFileSync(entorno, 'utf8') : '';
    const variables = { ...parseEnv(texto), ...process.env };
    verificar(existsSync(archivoAndroid), 'Falta app/google-services.json. Registra primero com.example.willaricuy en Firebase.');
    const config = configuracionAndroid(json(archivoAndroid), variables);
    const local = join(homedir(), '.willaricuy', 'fcm.json');
    const ruta = variables.GOOGLE_APPLICATION_CREDENTIALS?.trim() || (existsSync(local) ? local : null);
    if (ruta) {
        verificar(isAbsolute(ruta), 'Usa una ruta absoluta en GOOGLE_APPLICATION_CREDENTIALS.');
        const clave = json(ruta);
        verificar(clave.type === 'service_account' && clave.private_key && clave.project_id === config.FIREBASE_PROJECT_ID,
            'Se necesita una cuenta de servicio del mismo proyecto. Guárdala fuera del repositorio.');
        config.GOOGLE_APPLICATION_CREDENTIALS = resolve(ruta).replaceAll('\\', '/');
    }
    await validarEnvio(config.FIREBASE_PROJECT_ID, ruta);
    console.log('FCM autorizó la validación sin entregar notificaciones.');
    if (guardar) {
        writeFileSync(entorno, completarEntorno(texto, config), { mode: 0o600 });
        console.log('Configuración guardada en backend/.env. Reinicia la API y vuelve a instalar la app.');
    }
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
    main().catch(error => {
        console.error(error.message);
        process.exitCode = 1;
    });
}
