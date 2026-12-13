import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { db, transaccion } from './db.js';
import { claveValida, correoNormalizado, hashClave } from './cuenta-seguridad.js';

const perfiles = [
    ['Lucía Paredes', 'Psicología', 'Psicología clínica y ansiedad'],
    ['Mateo Salinas', 'Asesoría legal', 'Derecho de familia'],
    ['Rosa Quispe', 'Trabajo social', 'Redes de apoyo comunitario'],
    ['Valeria Ríos', 'Psicología', 'Acompañamiento en el duelo'],
    ['Andrea Campos', 'Asesoría legal', 'Derecho penal y medidas de protección'],
    ['Bruno Torres', 'Trabajo social', 'Acceso a servicios sociales'],
    ['Daniela Vega', 'Psicología', 'Psicología infantil y adolescente'],
    ['Camila Sánchez', 'Asesoría legal', 'Derecho laboral'],
    ['Diego Luna', 'Trabajo social', 'Intervención familiar'],
    ['Renata Flores', 'Psicología', 'Apoyo emocional en crisis'],
];

try {
    // Los accesos se proporcionan fuera del repositorio. Nunca se asciende una cuenta existente.
    const accesos = JSON.parse(readFileSync(0, 'utf8').replace(/^\uFEFF/, ''));
    if (!Array.isArray(accesos) || accesos.length !== perfiles.length + 3) throw Error();
    const equipo = [];
    for (const [i, datos] of accesos.entries()) {
        const correo = correoNormalizado(datos.correo);
        if (!correo || !claveValida(datos.clave)) throw Error();
        const [alias, categoria, especialidad] = perfiles[i - 3] || ['Revisión ' + (i + 1)];
        equipo.push([randomUUID(), alias, correo, await hashClave(datos.clave),
            categoria ? 'PROFESIONAL' : 'APROBADOR', categoria, especialidad]);
    }
    await transaccion(async c => {
        for (const fila of equipo) {
            await c.query(`INSERT INTO willaricuy_cuenta.usuario(id,alias,correo,clave_hash,rol,demo)
                VALUES ($1,$2,$3,$4,$5,true)`, fila.slice(0, 5));
            if (fila[5]) await c.query(`INSERT INTO willaricuy_cuenta.profesional(cuenta_id,categoria,especialidad)
                VALUES ($1,$2,$3)`, [fila[0], fila[5], fila[6]]);
        }
    });
    console.log('Se crearon 3 aprobadores y 10 profesionales de demostración.');
} catch (error) {
    console.error(error.code === '23505' ? 'El correo ya existe. No se modificó ninguna cuenta.' :
        'No se pudo crear el equipo. Revisa los 13 accesos y la migración 006.', error.code || '');
    process.exitCode = 1;
} finally {
    await db.end();
}
