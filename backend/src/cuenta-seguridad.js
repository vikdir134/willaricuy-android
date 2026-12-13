import { randomBytes, scrypt, timingSafeEqual, createHash } from 'node:crypto';
import { promisify } from 'node:util';

const derivar = promisify(scrypt);
const opciones = { N: 32768, r: 8, p: 1, maxmem: 64 * 1024 * 1024 };
export const hashToken = token => createHash('sha256').update(token).digest('hex');
export const crearToken = () => randomBytes(32).toString('hex');

export async function hashClave(clave) {
    const sal = randomBytes(16);
    const derivado = await derivar(clave, sal, 32, opciones);
    return sal.toString('hex') + ':' + derivado.toString('hex');
}
export async function verificarClave(clave, almacenada) {
    const formato = /^([0-9a-f]{32}):([0-9a-f]{64})$/;
    const coincidencia = formato.exec(almacenada || '');
    // Realiza la derivación también si la cuenta no existe.
    const sal = coincidencia ? Buffer.from(coincidencia[1], 'hex') : Buffer.alloc(16);
    const esperado = coincidencia ? Buffer.from(coincidencia[2], 'hex') : Buffer.alloc(32);
    const real = await derivar(clave, sal, 32, opciones);
    return timingSafeEqual(real, esperado) && !!coincidencia;
}
export function correoNormalizado(valor) {
    if (typeof valor !== 'string') return null;
    const correo = valor.trim().toLowerCase();
    return correo.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(correo) ? correo : null;
}
export function aliasValido(valor) {
    return typeof valor === 'string' && valor.trim().length >= 2 && valor.trim().length <= 40;
}
export function claveValida(valor) {
    return typeof valor === 'string' && valor.length >= 10 && valor.length <= 128;
}
export function contactosValidos(valor) {
    if (!Array.isArray(valor) || valor.length > 100) return false;
    const ids = new Set(), telefonos = new Set();
    return valor.every(c => {
        if (!c || typeof c !== 'object' || typeof c.id !== 'string' || !/^[\w-]{1,64}$/.test(c.id)
            || typeof c.nombre !== 'string' || !c.nombre.trim() || c.nombre.trim().length > 40
            || typeof c.telefono !== 'string' || !/^\+?[0-9]{7,15}$/.test(c.telefono)
            || typeof c.esFavorito !== 'boolean' || ids.has(c.id) || telefonos.has(c.telefono)) return false;
        ids.add(c.id); telefonos.add(c.telefono);
        return true;
    });
}
