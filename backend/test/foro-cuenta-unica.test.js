import test from 'node:test';
import assert from 'node:assert/strict';
import { crearManejadorForo, ErrorForo } from '../src/foro.js';

const cuentaId = 'b87ac525-1833-4a14-9e65-b0e6a265516b';
const publicacionId = 'bb0f7166-9777-419a-b9f1-92e5d942d593';
function preparar(aprobada = false) {
    const consultas = [], respuestas = [];
    const db = { query: async (sql, parametros) => {
        consultas.push({ sql, parametros });
        if (sql.startsWith('SELECT id FROM')) return { rows: aprobada ? [{ id: publicacionId }] : [] };
        return { rows: sql.includes('INSERT INTO') ? [{ id: publicacionId, estado: 'EN_REVISION' }] : [] };
    }};
    const autenticar = async solicitud => {
        if (solicitud.headers.authorization !== 'Bearer cuenta-general-valida') {
            throw new ErrorForo(401, 'Inicia sesión para continuar.');
        }
        return { id: cuentaId };
    };
    const responder = (_, codigo, datos) => respuestas.push({ codigo, datos });
    const manejar = crearManejadorForo(db, responder, async s => s.datos, autenticar);
    const solicitar = (method, ruta, valido = false, datos = {}) =>
        manejar({ method, headers: valido ? { authorization: 'Bearer cuenta-general-valida' } : {}, datos }, {}, ruta);
    return { consultas, respuestas, solicitar };
}

test('el foro no admite invitados para leer, enviar o consultar el mapa', async () => {
    const { solicitar, consultas } = preparar();
    for (const [metodo, ruta] of [
        ['GET', '/api/foro/publicaciones'],
        ['POST', '/api/foro/publicaciones'],
        ['GET', '/api/foro/distritos'],
    ]) {
        await assert.rejects(solicitar(metodo, ruta), e => e.codigo === 401);
    }
    assert.equal(consultas.length, 0);
});

test('las rutas antiguas de cuenta foro no crean ni revocan sesiones', async () => {
    const { solicitar, consultas } = preparar();
    for (const ruta of ['/api/foro/registro', '/api/foro/sesion', '/api/foro/sesion/cerrar']) {
        await assert.rejects(solicitar('POST', ruta, true), e => e.codigo === 410);
    }
    assert.equal(consultas.length, 0);
});

test('mis publicaciones se filtran por la cuenta general y conservan moderación', async () => {
    const { solicitar, consultas, respuestas } = preparar();
    await solicitar('GET', '/api/foro/publicaciones', true);
    assert.match(consultas[0].sql, /WHERE p.estado = 'APROBADA' OR p.usuario_id = \$1::uuid/);
    assert.deepEqual(consultas[0].parametros, [cuentaId]);
    assert.equal(respuestas[0].codigo, 200);
});

test('una publicación y el mapa usan la sesión general sin confiar en la identidad enviada por el cliente', async () => {
    const { solicitar, consultas, respuestas } = preparar();
    await solicitar('POST', '/api/foro/publicaciones', true, {
        id: publicacionId, tipo: 'MENSAJE', distrito: 'lima', mensaje: 'Prueba ficticia', usuario_id: 'otra-cuenta'
    });
    assert.match(consultas[0].sql, /\(id, usuario_id, tipo,/);
    assert.equal(consultas[0].parametros[1], cuentaId);
    assert.equal(respuestas[0].codigo, 201);
    await solicitar('GET', '/api/foro/distritos', true);
    assert.match(consultas[1].sql, /p.estado = 'APROBADA'/);
    assert.equal(respuestas[1].codigo, 200);
});

test('comentarios y abrazos requieren sesión y una publicación aprobada', async () => {
    const { solicitar, consultas } = preparar();
    for (const [method, accion] of [['GET', 'comentarios'], ['POST', 'comentarios'], ['PUT', 'abrazo']]) {
        const ruta = '/api/foro/publicaciones/' + publicacionId + '/' + accion;
        await assert.rejects(solicitar(method, ruta), { codigo: 401 });
        await assert.rejects(solicitar(method, ruta, true), { codigo: 404 });
    }
    assert.ok(consultas.every(({ sql }) => sql.includes("estado='APROBADA'")));
});

test('cada interacción usa la identidad de sesión y permite reintentos', async () => {
    const { solicitar, consultas } = preparar(true);
    const base = '/api/foro/publicaciones/' + publicacionId;
    await solicitar('PUT', base + '/abrazo', true, { activo: true, usuario_id: 'otro' });
    assert.deepEqual(consultas.at(-1).parametros, [publicacionId, cuentaId]);
    await solicitar('PUT', base + '/abrazo', true, { activo: false });
    assert.match(consultas.at(-1).sql, /DELETE .*usuario_id/);
    await solicitar('POST', base + '/comentarios', true, { solicitud: cuentaId, texto: ' hola ' });
    assert.deepEqual(consultas.at(-1).parametros, [publicacionId, cuentaId, cuentaId, 'hola']);
    assert.match(consultas.at(-1).sql, /ON CONFLICT DO NOTHING/);
    await assert.rejects(solicitar('POST', base + '/comentarios', true, { solicitud: cuentaId, texto: '  ' }), { codigo: 400 });
});
