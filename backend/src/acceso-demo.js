import { timingSafeEqual } from 'node:crypto';

const formatoClave = /^[a-f0-9]{64}$/;
const configurado = () => process.env.ROLES_DEMO === 'true';
const enEquipoLocal = () =>
    (process.env.HOST || '127.0.0.1') === '127.0.0.1' && process.env.NODE_ENV !== 'production';
const claveAcceso = () => process.env.DEMO_ACCESS_KEY || '';

export const requiereClaveDemo = () => configurado() && !enEquipoLocal();
export const tieneClaveDemo = () => formatoClave.test(claveAcceso());
export const permitirDemo = () => configurado() && (enEquipoLocal() || tieneClaveDemo());

export function autorizarDemo(cabecera) {
    if (!requiereClaveDemo()) return true;
    if (!tieneClaveDemo() || typeof cabecera !== 'string' || !formatoClave.test(cabecera)) return false;
    return timingSafeEqual(Buffer.from(cabecera, 'hex'), Buffer.from(claveAcceso(), 'hex'));
}
