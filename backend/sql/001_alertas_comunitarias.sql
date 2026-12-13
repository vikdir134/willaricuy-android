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
       to_regclass('willaricuy_foro.publicaciones') IS NOT NULL AS foro
FROM faltantes;
