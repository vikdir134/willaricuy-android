import { readFile } from 'node:fs/promises';
import { db } from './db.js';
import { consultas } from './consultas.js';

try {
    const { rows: [inicial] } = await db.query(consultas.verificar);
    console.log('Conexión a PostgreSQL verificada.');
    if (!inicial.migracion) {
        console.error('Faltan objetos del modelo 2.1 en willaricuy.', inicial.faltantes.join(', '));
        process.exitCode = 1;
    } else if (process.argv[2] === 'migrar') {
        for (const archivo of ['002_foro_comunitario.sql', '003_cuenta_privacidad.sql',
            '004_foro_cuenta_unica.sql', '005_cuenta_alertas.sql', '006_roles_ayuda.sql', '007_interacciones_foro.sql', '008_encuentro_alerta.sql']) {
            await db.query(await readFile(new URL('../sql/' + archivo, import.meta.url), 'utf8'));
            console.log('Migración aplicada', archivo);
        }
    }
    const { rows: [estado] } = await db.query(consultas.verificar);
    estado.encuentro = (await db.query("SELECT to_regclass('willaricuy.encuentro_alerta') IS NOT NULL AS gps")).rows[0].gps;
    for (const [clave, nombre] of Object.entries({
        encuentro: 'GPS mutuo en alertas', roles: 'Roles y chat profesional', migracion: 'Alertas 2.1', foro: 'Foro', cuenta: 'Cuenta y respaldo',
        foro_cuenta: 'Cuenta en foro', cuenta_alertas: 'Cuenta en alertas',
    })) {
        console.log(nombre, estado[clave] ? 'disponible' : 'pendiente');
        if (!estado[clave]) process.exitCode = 1;
    }
    console.log('Cliente de Google', process.env.GOOGLE_WEB_CLIENT_ID?.trim() ? 'definido' : 'pendiente');
    console.log('Proyecto FCM', process.env.FIREBASE_PROJECT_ID?.trim() ? 'definido' : 'pendiente');
} catch (error) {
    if (/tenant\/user.*not found/i.test(error.message)) {
        console.error('El pooler de Supabase no encontró el proyecto o usuario configurado.');
    } else {
        console.error('No se pudo completar la operación de PostgreSQL.', error.code || '');
    }
    process.exitCode = 1;
} finally {
    await db.end();
}
