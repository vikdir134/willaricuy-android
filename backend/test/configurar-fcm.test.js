import test from 'node:test';
import assert from 'node:assert/strict';
import { parseEnv } from 'node:util';
import { completarEntorno, configuracionAndroid } from '../src/configurar-fcm.js';

const paquete = 'com.example.willaricuy';
const web = '123-prueba.apps.googleusercontent.com';
const android = {
    project_info: { project_id: 'proyecto-local', project_number: '123' },
    client: [{
        client_info: { android_client_info: { package_name: paquete }, mobilesdk_app_id: 'prueba' },
        api_key: [{ current_key: 'prueba' }],
        oauth_client: [{ client_type: 3, client_id: web }, { client_type: 1, android_info: { package_name: paquete } }],
    }],
};

test('FCM reconoce el paquete, selecciona el cliente web y conserva la conexión de la base', () => {
    const config = configuracionAndroid(android, {});
    assert.equal(config.GOOGLE_WEB_CLIENT_ID, web);
    const inicial = '# local\r\nPGHOST=localhost\r\nGOOGLE_WEB_CLIENT_ID=\r\nPORT=3001\r\n';
    const resultado = completarEntorno(inicial, config);
    assert.deepEqual({ ...parseEnv(resultado) }, { ...config, PORT: '3001', PGHOST: 'localhost' });
    assert.equal(completarEntorno(resultado, config), resultado);
});

test('FCM rechaza configuraciones de otro proyecto o aplicación', () => {
    assert.throws(() => configuracionAndroid(android, { FIREBASE_PROJECT_ID: 'otro' }));
    assert.throws(() => configuracionAndroid(android, { GOOGLE_WEB_CLIENT_ID: '432-abc.apps.googleusercontent.com' }));
    assert.throws(() => configuracionAndroid({ client: [] }, {}));
});
