import assert from 'node:assert/strict';
import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { once } from 'node:events';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { GoogleAuth, OAuth2Client } from 'google-auth-library';
import pg from 'pg';
import { consultas } from '../src/consultas.js';
import { decidirPublicacion } from '../src/foro.js';

const secreto = () => randomBytes(32).toString('hex');
const resumen = (valor) => createHash('sha256').update(valor).digest('hex');
const posicion = { latitud: -12.04652, longitud: -77.04246, precisionM: 15, edadMs: 1000 };
const participacion = '/comunidad/participacion';
const alertas = '/comunidad/alertas';

test('API comunitaria sobre el modelo del equipo', async (t) => {
    // Usar una base nueva y local. No cargar la configuración normal de la API
    // hasta haber fijado todos los parámetros de conexión.
    assert.equal(process.env.PGHOST, '127.0.0.1', 'Configura PostgreSQL local según el README.');
    assert.ok(process.env.PGUSER && process.env.PGPASSWORD && process.env.PGPORT);
    const modelo = await readFile(process.env.MODELO_WILLARICUY ||
        new URL('../../../BaseDatos/01_modelo_willaricuy.sql', import.meta.url), 'utf8');
    const admin = new pg.Client({ database: 'postgres', ssl: false });
    await admin.connect();
    const nombre = 'prueba_alertas_' + randomBytes(10).toString('hex');
    let creada = false;
    let db, servidor;
    t.after(async () => {
        if (servidor?.listening) await new Promise(resolve => servidor.close(resolve));
        await db?.end();
        try {
            if (creada) await admin.query('DROP DATABASE ' + nombre);
        } finally {
            await admin.end();
        }
    });
    await admin.query('CREATE DATABASE ' + nombre);
    creada = true;
    Object.assign(process.env, { PGDATABASE: nombre, PGSSL: 'false', FIREBASE_PROJECT_ID: 'demo-local' });
    ({ db } = await import('../src/db.js'));
    assert.equal((await db.query('SELECT current_database() AS nombre')).rows[0].nombre, nombre);
    assert.equal((await db.query(consultas.verificar)).rows[0].migracion, false);
    await db.query(modelo);
    await db.query(await readFile(new URL('../sql/008_encuentro_alerta.sql', import.meta.url), 'utf8'));
    ({ servidor } = await import('../src/servidor.js'));
    servidor.listen(0, '127.0.0.1');
    await once(servidor, 'listening');

    async function solicitar(ruta, token, metodo = 'GET', cuerpo, codigo = 200, claveDemo) {
        const base = 'http://127.0.0.1:' + servidor.address().port;
        const respuesta = await fetch(base + (ruta.startsWith('/v1/') ? ruta : '/api' + ruta), {
            method: metodo, body: JSON.stringify(cuerpo), signal: AbortSignal.timeout(5000),
            headers: {
                'Content-Type': 'application/json',
                ...(token && { Authorization: 'Bearer ' + token }),
                ...(claveDemo && { 'X-Willaricuy-Demo': claveDemo }),
            },
        });
        const datos = respuesta.status === 204 ? null : await respuesta.json();
        assert.equal(respuesta.status, codigo, metodo + ' ' + ruta + ' ' + JSON.stringify(datos));
        return datos;
    }

    // Identidades ficticias exclusivas de esta base de prueba.
    async function receptor(token) {
        const { rows: [usuario] } = await db.query('INSERT INTO willaricuy.usuario DEFAULT VALUES RETURNING usuario_id');
        await db.query(`INSERT INTO willaricuy.identidad_acceso (usuario_id, proveedor, identificador_externo, verificado_en)
            VALUES ($1, 'GOOGLE', $2, now())`, [usuario.usuario_id, randomUUID()]);
        await db.query("UPDATE willaricuy.usuario SET tipo_cuenta = 'REGISTRADO' WHERE usuario_id = $1", [usuario.usuario_id]);
        await db.query('INSERT INTO willaricuy.dispositivo (usuario_id, credencial_hash) VALUES ($1, $2)',
            [usuario.usuario_id, resumen(token)]);
    }

    const [emisor, acepta, rechaza, lejos, pausa] = Array.from({ length: 5 }, secreto);
    const activar = (token, datos = {}, codigo) => solicitar(participacion, token, 'PUT',
        { ...posicion, activo: true, tokenFcm: randomUUID(), ...datos }, codigo);
    const emitir = (id, token = emisor, codigo = 201) => solicitar(alertas, token, 'POST', { id, ...posicion }, codigo);
    const id = randomUUID();
    const detalle = alertas + '/' + id;

    await t.test('verificación, permisos y precisión', async () => {
        assert.deepEqual(await solicitar('/salud'), { baseDatos: true, migracion: true, foro: false });
        await solicitar(participacion, null, 'GET', undefined, 401);
        await solicitar(participacion, emisor, 'GET', undefined, 403);
        await activar(emisor, { usuario_id: randomUUID() }, 403);
        await solicitar(alertas, emisor, 'POST', { id, ...posicion, precisionM: 101 }, 400);
        await solicitar(alertas, emisor, 'POST', { id, ...posicion, edadMs: 130000 }, 400);
        await solicitar(alertas, emisor, 'POST', { id, ...posicion, precisionM: null }, 400);
        for (const token of [acepta, rechaza, lejos, pausa]) await receptor(token);
        await activar(acepta, { tokenFcm: null }, 409);
        await activar(acepta, { precisionM: 0 }, 400);
        assert.equal((await solicitar(participacion, acepta)).activo, false);
    });

    await t.test('alta, token único, pausa y renovación', async () => {
        const tokenFcm = randomUUID();
        const alta = await activar(acepta, { tokenFcm });
        assert.ok(alta.activo && Date.parse(alta.expiraEn) > Date.now());
        await activar(rechaza, { tokenFcm }, 409);
        assert.equal((await solicitar(participacion, rechaza)).activo, false);
        await activar(rechaza);
        await activar(lejos, { latitud: -13 });
        await activar(pausa);
        await solicitar(participacion, pausa, 'PUT', { activo: false });
        await solicitar(participacion + '/token', pausa, 'PUT', { tokenFcm: randomUUID() }, 409);
        await solicitar(participacion + '/token', acepta, 'PUT', { tokenFcm: randomUUID() }, 204);
        assert.equal((await solicitar(participacion, pausa)).activo, false);
    });

    await t.test('emisión simultánea idempotente y selección a 1 km', async () => {
        const [a, b] = await Promise.all([emitir(id), emitir(id)]);
        assert.deepEqual(a, b);
        assert.equal(a.destinatarios, 2);
        assert.equal(a.latitud, posicion.latitud);
        assert.equal((await solicitar(alertas + '?tipo=emitidas', emisor)).length, 1);
        await activar(emisor, {}, 403);
        await emitir(id, lejos, 409);
        for (const token of [lejos, pausa, secreto()]) {
            assert.deepEqual(await solicitar(alertas + '?tipo=recibidas', token), []);
            await solicitar(detalle, token, 'GET', undefined, 404);
        }
        const recibida = await solicitar(detalle, acepta);
        assert.equal(recibida.respuesta, 'PENDIENTE');
        assert.equal(recibida.latitud, null);
        assert.equal(recibida.destinatarios, null);
        await solicitar(detalle + '/cancelacion', acepta, 'PUT', undefined, 404);
    });

    await t.test('reserva y confirmación de avisos sin contactar a Firebase', async () => {
        const { rows } = await db.query(consultas.reservarAvisos);
        assert.equal(rows.length, 2);
        assert.equal((await db.query(consultas.reservarAvisos)).rowCount, 0);
        const [ok, fallo] = rows;
        await db.query(consultas.actualizarAviso, [ok.envio_id, ok.intentos, 'prueba', null]);
        await db.query(consultas.actualizarAviso, [fallo.envio_id, fallo.intentos, null, 0]);
        const { rows: [reintento] } = await db.query(consultas.reservarAvisos);
        assert.equal(reintento.intentos, 2);
        await db.query(consultas.actualizarAviso, [reintento.envio_id, reintento.intentos, null, null]);
        const envios = await db.query('SELECT estado FROM willaricuy.envio_notificacion ORDER BY estado');
        assert.deepEqual(envios.rows.map(e => e.estado), ['ACEPTADO_PROVEEDOR', 'FALLIDO']);
    });

    await t.test('privacidad del mapa, decisiones y cierre', async () => {
        const responder = (token, respuesta, codigo) => solicitar(detalle + '/respuesta', token, 'PUT', { respuesta }, codigo);
        const compartir = (token, compartir, codigo) => solicitar(detalle + '/zona', token, 'PUT', { compartir }, codigo);
        await compartir(acepta, true, 409);
        const zona = await responder(acepta, 'ACEPTADA');
        assert.equal(zona.latitud, -12.05);
        assert.equal(zona.longitud, -77.04);
        await responder(acepta, 'ACEPTADA');
        await responder(acepta, 'RECHAZADA', 409);
        assert.equal((await responder(rechaza, 'RECHAZADA')).latitud, null);
        assert.equal((await solicitar(detalle, emisor)).aceptadas, 1);
        assert.equal((await solicitar(detalle, emisor)).ayudantes, null);
        await compartir(rechaza, true, 409);
        assert.equal((await compartir(acepta, true)).comparteZona, true);
        assert.equal((await solicitar(detalle, acepta)).ayudantes, null);
        const puntos = (await solicitar(detalle, emisor)).ayudantes;
        assert.equal(puntos.length, 1);
        assert.deepEqual(Object.keys(puntos[0]), ['latitud', 'longitud']);
        assert.equal((await compartir(acepta, false)).comparteZona, false);
        assert.equal((await solicitar(detalle, emisor)).ayudantes, null);
        await compartir(acepta, true);
        await activar(acepta);
        assert.equal((await solicitar(detalle, emisor)).ayudantes, null);
        await compartir(acepta, true);
        const mover = (token, codigo) => solicitar(detalle + '/ubicacion', token, 'PUT', { ...posicion, latitud: -12.061234 }, codigo);
        await mover(acepta, 404);
        assert.equal((await mover(emisor)).latitud, -12.061234);
        assert.equal((await solicitar(detalle, acepta)).latitud, -12.06);
        assert.equal((await db.query('SELECT 1 FROM willaricuy.posicion_ubicacion')).rowCount, 1);
        assert.equal((await solicitar(detalle + '/cancelacion', emisor, 'PUT')).estado, 'CANCELADA');
        assert.equal((await solicitar(detalle, acepta)).longitud, null);
        await mover(emisor, 404);
        assert.equal((await solicitar(detalle, emisor)).ayudantes, null);
        assert.equal((await db.query('SELECT 1 FROM willaricuy.posicion_ubicacion')).rowCount, 0);
        await responder(acepta, 'ACEPTADA', 409);
    });

    await t.test('FCM simulado solo lleva el ID y retira tokens inválidos', async (sub) => {
        const { procesarAvisos } = await import('../src/notificaciones.js');
        const otra = randomUUID();
        assert.equal((await emitir(otra, lejos)).destinatarios, 2);
        sub.mock.method(GoogleAuth.prototype, 'getAccessToken', async () => 'credencial-de-prueba');
        const mensajes = [];
        sub.mock.method(globalThis, 'fetch', async (url, opciones) => {
            assert.equal(url, 'https://fcm.googleapis.com/v1/projects/demo-local/messages:send');
            const { message } = JSON.parse(opciones.body);
            mensajes.push(message);
            if (mensajes.length === 1) return Response.json({ name: 'demo-local/aviso' });
            return Response.json({ error: { details: [{ errorCode: 'UNREGISTERED' }] } }, { status: 404 });
        });
        await procesarAvisos();
        assert.equal(mensajes.length, 2);
        for (const mensaje of mensajes) {
            assert.deepEqual(mensaje.data, { alertaId: otra });
            assert.ok(parseInt(mensaje.android.ttl) <= 900);
        }
        assert.equal((await db.query('SELECT 1 FROM willaricuy.dispositivo WHERE token_push = $1',
            [mensajes[1].token])).rowCount, 0);
        const resultado = await db.query(`SELECT e.estado FROM willaricuy.envio_notificacion e
            JOIN willaricuy.notificacion n USING (notificacion_id)
            WHERE n.alerta_id = $1 ORDER BY e.estado`, [otra]);
        assert.deepEqual(resultado.rows.map(e => e.estado), ['ACEPTADO_PROVEEDOR', 'FALLIDO']);
    });

    await t.test('vencimiento, límite por emisor y revocación', async () => {
        const vencida = randomUUID();
        // El modelo impide modificar las fechas de una alerta ya creada.
        await db.query(`INSERT INTO willaricuy.alerta (alerta_id, usuario_id, dispositivo_id, clave_solicitud,
                tipo, compartir_comunidad, latitud_aproximada, longitud_aproximada, creada_en, expira_en)
            SELECT $1, usuario_id, dispositivo_id, $1, 'COMUNITARIA', true, -12, -77,
                now() - interval '2 hours', now() - interval '1 hour'
            FROM willaricuy.dispositivo WHERE credencial_hash = $2`, [vencida, resumen(emisor)]);
        assert.equal((await solicitar(alertas + '/' + vencida, emisor)).estado, 'EXPIRADA');
        await db.query(consultas.depurarDatos);
        assert.equal((await db.query('SELECT estado FROM willaricuy.alerta WHERE alerta_id = $1', [vencida])).rows[0].estado, 'EXPIRADA');
        await activar(acepta);
        await solicitar(participacion + '/token', rechaza, 'PUT', { tokenFcm: null }, 204);
        assert.equal((await emitir(randomUUID())).destinatarios, 1);
        await emitir(randomUUID());
        await emitir(randomUUID(), emisor, 429);
        await db.query('UPDATE willaricuy.dispositivo SET revocado_en = now() WHERE credencial_hash = $1', [resumen(acepta)]);
        await solicitar(detalle, acepta, 'GET', undefined, 404);
        await emitir(randomUUID(), acepta, 403);
        assert.equal((await db.query(consultas.reservarAvisos)).rowCount, 0);
        await db.query(`UPDATE willaricuy.dispositivo
            SET registrado_en = now() - interval '31 days', credencial_expira_en = now() - interval '1 day'
            WHERE credencial_hash = $1`, [resumen(emisor)]);
        await emitir(randomUUID(), emisor, 410);
    });

    await t.test('GPS mutuo solo tras aceptar, por alerta y hasta revocar o cancelar', async () => {
        const origen = secreto(), ayudante = secreto(), otro = secreto();
        for (const participante of [ayudante, otro]) {
            await receptor(participante);
            await activar(participante);
        }
        const id = randomUUID(), ruta = alertas + '/' + id;
        await solicitar(alertas, origen, 'POST', { ...posicion, id, encuentro: true }, 201);
        const punto = { ...posicion, latitud: -12.044321 };
        const aceptar = () => solicitar(ruta+'/respuesta', ayudante, 'PUT', { respuesta: 'ACEPTADA', punto });
        assert.equal((await solicitar(ruta, ayudante)).latitud, null);
        await solicitar(ruta+'/ubicacion', ayudante, 'PUT', punto, 404);
        await solicitar(ruta+'/respuesta', ayudante, 'PUT', { respuesta: 'ACEPTADA', punto: {...punto,precisionM:150} }, 400);
        assert.equal((await aceptar()).latitud, posicion.latitud);
        assert.equal((await solicitar(ruta, origen)).ayudantes[0].latitud, punto.latitud);
        const tercero = await solicitar(ruta, otro);
        assert.equal(tercero.latitud, null);
        assert.equal(tercero.ayudantes, null);
        await solicitar(ruta+'/ubicacion', ayudante, 'PUT', { ...punto, latitud:-12.043333 });
        assert.equal((await solicitar(ruta, origen)).ayudantes[0].latitud,-12.043333);
        await solicitar(ruta+'/ubicacion', origen, 'PUT', { ...posicion, latitud:-12.034321 });
        assert.equal((await solicitar(ruta, ayudante)).latitud,-12.034321);
        await solicitar(ruta+'/zona', ayudante, 'PUT', { compartir:false });
        assert.equal((await solicitar(ruta, origen)).ayudantes, null);
        assert.equal((await solicitar(ruta, ayudante)).gpsMutuo, false);
        await solicitar(ruta+'/ubicacion', ayudante, 'PUT', punto, 409);
        await aceptar();
        await solicitar(ruta+'/cancelacion', origen, 'PUT');
        assert.equal((await solicitar(ruta, ayudante)).latitud, null);
        assert.equal((await db.query('SELECT 1 FROM willaricuy.encuentro_alerta WHERE alerta_id=$1',[id])).rowCount,0);
        for (const participante of [ayudante, otro]) await solicitar(participacion, participante, 'PUT', { activo:false });
    });

    const perfil = { alias: 'Prueba', correo: 'prueba@example.org', clave: secreto(), respaldoContactos: false };
    let token;
    let tokenMapa;
    await t.test('migraciones repetibles, cuenta, sesión de foro y respaldo voluntario', async () => {
        for (let i = 0; i < 2; i++) {
            for (const nombre of ['002_foro_comunitario', '003_cuenta_privacidad', '004_foro_cuenta_unica', '005_cuenta_alertas', '006_roles_ayuda', '007_interacciones_foro', '008_encuentro_alerta']) {
                await db.query(await readFile(new URL('../sql/' + nombre + '.sql', import.meta.url), 'utf8'));
            }
        }
        const { rows: [estado] } = await db.query(consultas.verificar);
        assert.ok(estado.migracion && estado.cuenta && estado.foro_cuenta && estado.cuenta_alertas && estado.roles);
        const alta = await solicitar('/auth/registro', null, 'POST', { ...perfil, rol: 'APROBADOR', demo: true }, 201);
        assert.equal(alta.usuario.rol, 'USUARIO');
        assert.equal(alta.usuario.demo, false);
        token = alta.token;
        assert.equal((await solicitar('/usuarios/me', token)).correo, perfil.correo);
        await solicitar('/foro/distritos', null, 'GET', undefined, 401);
        assert.ok((await solicitar('/foro/distritos', token)).length > 0);
        const ruta = '/v1/contactos/respaldo';
        const contactos = [{ id: randomUUID(), nombre: 'Ejemplo', telefono: '000000000', esFavorito: true }];
        const copia = { usuarioId: alta.usuario.id, contactos };
        await solicitar(ruta, token, 'POST', copia, 403);
        await solicitar('/usuarios/preferencias', token, 'PUT', { respaldoContactos: true });
        await solicitar(ruta, token, 'POST', copia, 204);
        assert.deepEqual((await solicitar(ruta, token)).contactos, contactos);
        await solicitar('/usuarios/preferencias', token, 'PUT', { respaldoContactos: false });
        await solicitar(ruta, token, 'GET', undefined, 403);
        assert.equal((await db.query('SELECT 1 FROM willaricuy_cuenta.respaldo_contactos')).rowCount, 0);
    });

    await t.test('la identidad de Google debe corresponder al perfil y a la sesión actual', async sub => {
        process.env.GOOGLE_WEB_CLIENT_ID = 'demo.apps.googleusercontent.com';
        const ruta = '/usuarios/receptor/';
        const credencial = 'cuenta.' + token;
        await activar(credencial, {}, 401);
        const { nonce, clienteId } = await solicitar(ruta + 'verificar', token, 'POST', {});
        assert.equal(clienteId, process.env.GOOGLE_WEB_CLIENT_ID);
        const identidad = { email: perfil.correo, sub: randomUUID(), email_verified: true, nonce };
        sub.mock.method(OAuth2Client.prototype, 'verifyIdToken', async ({ idToken, audience }) => {
            if (audience !== clienteId || idToken === 'invalido') throw Error('Inválido');
            return { getPayload: () => ({ ...identidad, ...JSON.parse(idToken) }) };
        });
        const vincular = (datos, codigo) => solicitar(ruta + 'vincular', token, 'POST', { idToken: JSON.stringify(datos) }, codigo);
        await solicitar(ruta + 'vincular', token, 'POST', { idToken: 'invalido' }, 403);
        await vincular({ email: 'ajeno@example.org' }, 403);
        await vincular({ nonce: secreto() }, 409);
        await vincular({ email_verified: false }, 403);
        await vincular({}, 200);
        await vincular({}, 409);
        const aviso = randomUUID();
        await activar(credencial, { tokenFcm: aviso });
        const solicitud = await emitir(randomUUID(), secreto());
        assert.equal(solicitud.destinatarios, 1);
        const respuesta = await solicitar(alertas + '/' + solicitud.id + '/respuesta', credencial, 'PUT', { respuesta: 'ACEPTADA' });
        assert.equal(respuesta.latitud, -12.05);
        const otro = await solicitar('/auth/login', null, 'POST', perfil);
        tokenMapa = otro.token;
        await activar('cuenta.' + otro.token, {}, 401);
        await solicitar('/auth/logout', token, 'POST', {}, 204);
        await solicitar('/foro/distritos', token, 'GET', undefined, 401);
        await solicitar(participacion, credencial, 'GET', undefined, 401);
        assert.equal((await db.query('SELECT 1 FROM willaricuy.dispositivo WHERE token_push=$1', [aviso])).rowCount, 0);
        assert.equal((await emitir(randomUUID(), secreto())).destinatarios, 0);
    });

    await t.test('el mapa cuenta mensajes y avisos públicos y mantiene la consulta anterior de avisos', async () => {
        const token = tokenMapa;
        async function publicar(distrito, tipo = 'AVISO') {
            const id = randomUUID();
            await solicitar('/foro/publicaciones', token, 'POST', {
                id, tipo, distrito, mensaje: 'Texto original', referencia: 'Referencia privada',
            }, 201);
            return id;
        }
        const aviso = await publicar('miraflores');
        const segundo = await publicar('miraflores');
        const pendiente = await publicar('miraflores');
        const mensaje = await publicar('miraflores', 'MENSAJE');
        const otroDistrito = await publicar('lima');
        await decidirPublicacion(db, aviso, 'APROBADA', 'Texto público del aviso');
        await decidirPublicacion(db, segundo, 'APROBADA', 'Segundo aviso público');
        await decidirPublicacion(db, mensaje, 'APROBADA');
        await decidirPublicacion(db, otroDistrito, 'APROBADA');
        const ruta = '/foro/distritos/miraflores/avisos';
        await solicitar(ruta, null, 'GET', undefined, 401);
        const distritos = await solicitar('/foro/distritos', token);
        const avisos = await solicitar(ruta, token);
        assert.equal(distritos.find(d => d.id === 'miraflores').reportes, 3);
        assert.deepEqual(new Set(avisos.map(a => a.id)), new Set([aviso, segundo]));
        assert.ok(!avisos.some(a => a.id === pendiente || a.id === otroDistrito || a.id === mensaje));
        const visible = avisos.find(a => a.id === aviso);
        assert.equal(visible.mensaje, 'Texto público del aviso');
        assert.deepEqual(Object.keys(visible).sort(), ['fecha', 'id', 'mensaje']);
        const detalle = '/foro/distritos/miraflores/publicaciones';
        await solicitar(detalle, null, 'GET', undefined, 401);
        assert.deepEqual(new Set((await solicitar(detalle, token)).map(p => p.id)), new Set([aviso, segundo, mensaje]));
        const recientes = [];
        for (let i = 0; i < 6; i++) {
            const id = await publicar('miraflores', i % 2 ? 'AVISO' : 'MENSAJE');
            await decidirPublicacion(db, id, 'APROBADA', 'Público ' + i);
            recientes.unshift(id);
        }
        await decidirPublicacion(db, await publicar('miraflores'), 'RECHAZADA');
        const cinco = await solicitar(detalle, token);
        assert.deepEqual(cinco.map(p => p.id), recientes.slice(0, 5));
        assert.equal(cinco[0].mensaje, 'Público 5');
        assert.deepEqual(Object.keys(cinco[0]).sort(), ['fecha', 'id', 'mensaje']);
        const totales = await solicitar('/foro/distritos', token);
        assert.equal(totales.find(d => d.id === 'miraflores').reportes, 9);
        assert.equal(totales.find(d => d.id === 'lima').reportes, 1);
    });

    await t.test('roles, revisión sin autoaprobación y chat privado entre dos cuentas', async () => {
        const crear = async (rol, numero) => {
            const id = randomUUID(), token = secreto();
            await db.query(`INSERT INTO willaricuy_cuenta.usuario (id,alias,correo,clave_hash,rol)
                VALUES ($1, 'Ejemplo', $2, 'sin-login', $3)`, [id, 'cuenta' + numero + '@example.org', rol]);
            await db.query('INSERT INTO willaricuy_cuenta.sesion(token_hash,usuario_id) VALUES ($1,$2)',
                [resumen(token), id]);
            if (rol === 'PROFESIONAL') await db.query(`INSERT INTO willaricuy_cuenta.profesional
                (cuenta_id,categoria,especialidad) VALUES ($1,'Psicología','Familiar')`, [id]);
            return { id, token };
        };
        const a = await crear('APROBADOR', 1);
        const p = await crear('PROFESIONAL', 2);
        const q = await crear('PROFESIONAL', 3);
        const u = await crear('USUARIO', 4);
        const ruta = '/foro/revision';
        await solicitar(ruta, null, 'GET', undefined, 401);
        await solicitar(ruta, tokenMapa, 'GET', undefined, 403);
        await solicitar(ruta, p.token, 'GET', undefined, 403);
        const [item] = await solicitar(ruta, a.token);
        const detalle = ruta + '/' + item.id;
        assert.equal((await solicitar(detalle, a.token)).referencia, 'Referencia privada');
        const interaccion = '/foro/publicaciones/' + item.id;
        await solicitar(interaccion + '/abrazo', u.token, 'PUT', { activo: true }, 404);
        await solicitar(interaccion + '/comentarios', u.token, 'GET', undefined, 404);
        const decision = { estado: 'APROBADA', texto: 'Texto moderado' };
        await solicitar(detalle, u.token, 'PUT', decision, 403);
        await solicitar(detalle, a.token, 'PUT', { ...decision, texto: ' ' }, 400);
        await solicitar(detalle, a.token, 'PUT', decision);
        await solicitar(detalle, a.token, 'PUT', decision, 404);
        const mapa = await solicitar('/foro/distritos/miraflores/avisos', u.token);
        assert.equal(mapa.find(m => m.id === item.id).mensaje, decision.texto);
        assert.equal((await db.query('SELECT revisor_id FROM willaricuy_foro.publicaciones WHERE id=$1',
            [item.id])).rows[0].revisor_id, a.id);
        const comentario = { solicitud: randomUUID(), texto: '  Gracias  ' };
        for (let intento = 0; intento < 2; intento++) {
            await solicitar(interaccion + '/comentarios', u.token, 'POST', comentario);
            await solicitar(interaccion + '/abrazo', u.token, 'PUT', { activo: true });
        }
        assert.deepEqual(await solicitar(interaccion + '/comentarios', a.token), [{ texto: 'Gracias' }]);
        const leer = async cuenta => (await solicitar('/foro/publicaciones', cuenta.token)).find(p => p.id === item.id);
        assert.equal((await leer(u)).abrazoEnviado, true);
        assert.equal((await leer(a)).abrazoEnviado, false);
        assert.equal((await leer(a)).abrazos, 1);
        assert.equal((await leer(a)).cantidadComentarios, 1);
        await solicitar(interaccion + '/abrazo', u.token, 'PUT', { activo: false });
        assert.equal((await leer(a)).abrazos, 0);
        for (const autor of [a, u]) {
            const id = randomUUID();
            await solicitar('/foro/publicaciones', autor.token, 'POST',
                { id, tipo: 'MENSAJE', distrito: 'lima', mensaje: 'Privado' }, 201);
            await solicitar(ruta + '/' + id, a.token, 'PUT', { estado: 'RECHAZADA' }, autor === a ? 404 : 200);
        }
        assert.deepEqual(await solicitar(ruta, a.token), []);
        const inicio = await solicitar('/ayuda', u.token);
        assert.equal(inicio.profesionales.length, 2);
        assert.ok(inicio.profesionales.every(it => it.disponible && !it.correo));
        assert.deepEqual((await solicitar('/ayuda', p.token)).profesionales, []);
        const hilo = '/ayuda/chats/';
        const envio = { id: randomUUID(), texto: 'Consulta' };
        await solicitar(hilo + u.id, p.token, 'POST', envio, 404);
        await solicitar(hilo + q.id, p.token, 'POST', envio, 404);
        await solicitar(hilo + p.id, a.token, 'GET', undefined, 403);
        await solicitar(hilo + p.id, u.token, 'POST', { ...envio, texto: ' ' }, 400);
        for (let i=0; i<2; i++) await solicitar(hilo + p.id, u.token, 'POST', envio, 204);
        const primera = await solicitar(hilo + u.id, p.token);
        assert.equal(primera.length, 1);
        assert.equal(primera[0].propio, false);
        assert.equal((await solicitar('/ayuda', p.token)).chats[0].id, u.id);
        assert.deepEqual((await solicitar('/ayuda', q.token)).chats, []);
        await solicitar(hilo + u.id, q.token, 'GET', undefined, 404);
        assert.deepEqual(await solicitar(hilo + p.id, tokenMapa), []);
        await solicitar(hilo + u.id, p.token, 'POST', { id: randomUUID(), texto: 'Respuesta' }, 204);
        const nuevos = await solicitar(hilo + p.id + '?desde=' + primera[0].orden, u.token);
        assert.equal(nuevos.length, 1);
        assert.equal(nuevos[0].texto, 'Respuesta');
        assert.equal(nuevos[0].propio, false);
        await db.query('UPDATE willaricuy_cuenta.usuario SET demo=true WHERE id=$1', [p.id]);
        process.env.ROLES_DEMO = 'false';
        await solicitar('/ayuda', p.token, 'GET', undefined, 401);
        assert.equal((await solicitar('/ayuda', u.token)).profesionales.length, 1);
        await solicitar(hilo + p.id, u.token, 'GET', undefined, 404);

        // El mismo profesional conserva su sesión y chat cuando una compilación
        // autorizada se conecta a la demostración remota.
        const anterior = { ...process.env };
        try {
            process.env.NODE_ENV = 'production';
            process.env.ROLES_DEMO = 'true';
            delete process.env.DEMO_ACCESS_KEY;
            await solicitar('/ayuda', p.token, 'GET', undefined, 403);

            const clave = secreto();
            process.env.DEMO_ACCESS_KEY = clave;
            await solicitar('/ayuda', p.token, 'GET', undefined, 403);
            await solicitar('/ayuda', p.token, 'GET', undefined, 403, secreto());
            await solicitar('/salud', null);
            assert.equal((await solicitar('/ayuda', u.token, 'GET', undefined, 200, clave)).profesionales.length, 2);
            const remoto = await solicitar(hilo + u.id, p.token, 'GET', undefined, 200, clave);
            assert.equal(remoto.length, 2);
        } finally {
            for (const nombre of ['NODE_ENV', 'ROLES_DEMO', 'DEMO_ACCESS_KEY']) {
                if (anterior[nombre] === undefined) delete process.env[nombre];
                else process.env[nombre] = anterior[nombre];
            }
        }
    });
});
