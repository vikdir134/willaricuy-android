import { readFile } from 'node:fs/promises';
import { db } from './db.js';
import { consultas } from './consultas.js';

try {
    const accion = process.argv[2];

    if (accion === 'migrar') {
        const sql = await readFile(new URL('../sql/002_foro_comunitario.sql', import.meta.url), 'utf8');
        await db.query(sql);
        console.log('Migración del foro aplicada.');
    }
    const { rows: [estado] } = await db.query(consultas.verificar);
    console.log('Conexión a PostgreSQL verificada.');
    if (estado.migracion) {
        console.log('Tablas y funciones de alertas del esquema willaricuy disponibles.');
    } else {
        console.error('Faltan objetos de alertas en willaricuy.', estado.faltantes.join(', '));
        if (accion === 'verificar') process.exitCode = 1;
    }
    console.log(estado.foro ? 'Migración del foro instalada.' : 'Migración del foro pendiente.');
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
