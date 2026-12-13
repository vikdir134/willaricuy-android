-- Verificación de solo lectura del modelo 2.1 instalado por el equipo.
-- El foro tiene una instalación independiente.
WITH tablas(nombre) AS (
    VALUES ('usuario'), ('identidad_acceso'), ('dispositivo'), ('preferencia_usuario'),
           ('alerta'), ('sesion_ubicacion'), ('posicion_ubicacion'), ('participacion_ayuda'),
           ('ubicacion_receptor'), ('destinatario_comunitario'), ('notificacion'), ('envio_notificacion')
), funciones(firma) AS (
    VALUES ('buscar_receptores(uuid)'), ('preparar_alerta_comunitaria(uuid)'),
           ('mapa_alerta_usuario(uuid,uuid)'), ('distancia_metros(float8,float8,float8,float8)')
), faltantes AS (
    SELECT nombre FROM tablas WHERE to_regclass('willaricuy.' || nombre) IS NULL
    UNION ALL
    SELECT firma FROM funciones WHERE to_regprocedure('willaricuy.' || firma) IS NULL
)
SELECT count(*) = 0 AS migracion, array_agg(nombre ORDER BY nombre) AS faltantes,
       to_regclass('willaricuy_foro.publicaciones') IS NOT NULL AS foro,
       to_regclass('willaricuy_cuenta.usuario') IS NOT NULL
           AND to_regclass('willaricuy_cuenta.sesion') IS NOT NULL
           AND to_regclass('willaricuy_cuenta.respaldo_contactos') IS NOT NULL AS cuenta,
       EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='willaricuy_foro'
           AND table_name='publicaciones' AND column_name='usuario_id') AS foro_cuenta,
       EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='willaricuy_cuenta'
           AND table_name='sesion' AND column_name='dispositivo_id') AS cuenta_alertas,
       to_regclass('willaricuy_cuenta.mensaje') IS NOT NULL
           AND to_regclass('willaricuy_cuenta.profesional') IS NOT NULL AS roles
FROM faltantes;
