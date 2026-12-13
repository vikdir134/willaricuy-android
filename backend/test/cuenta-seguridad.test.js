import test from 'node:test';
import assert from 'node:assert/strict';
import { hashClave, verificarClave, crearToken, hashToken, correoNormalizado, aliasValido, claveValida, contactosValidos } from '../src/cuenta-seguridad.js';
test('contraseña con sal distinta y verificación', async () => {
    const clave = 'clave-prueba-123';
    const a = await hashClave(clave), b = await hashClave(clave);
    assert.notEqual(a,b);
    assert.equal(await verificarClave(clave,a),true);
    assert.equal(await verificarClave('incorrecta',a),false);
    assert.equal(await verificarClave(clave,null),false);
});
test('credencial aleatoria y hash', () => {
    const a = crearToken(), b = crearToken();
    assert.match(a,/^[a-f0-9]{64}$/);
    assert.notEqual(a,b);
    assert.notEqual(a,hashToken(a));
});
test('validar entrada y evitar duplicados', () => {
    assert.equal(correoNormalizado('  Prueba@Example.org  '),'prueba@example.org');
    assert.equal(correoNormalizado('no-email'),null);
    assert.equal(aliasValido(''),false);
    assert.equal(claveValida('123'),false);
    const c = {id:'id-1',nombre:'Prueba',telefono:'123456789',esFavorito:false};
    assert.equal(contactosValidos([c]),true);
    assert.equal(contactosValidos([c,c]),false);
    assert.equal(contactosValidos([{...c,telefono:'xxx'}]),false);
    assert.equal(contactosValidos([]),true);
});
