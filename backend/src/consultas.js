import { readFileSync } from 'node:fs';

// Solo la credencial de instalación identifica al dispositivo. La cuenta y su
// verificación se resuelven en el servidor, nunca a partir del JSON de Android.
const dispositivo = `
    SELECT d.dispositivo_id, d.usuario_id, d.revocado_en IS NULL
            AND d.credencial_expira_en > now() AND u.estado = 'ACTIVO' AS vigente,
        u.tipo_cuenta = 'REGISTRADO' AND EXISTS (
            SELECT 1 FROM willaricuy.identidad_acceso i WHERE i.usuario_id = u.usuario_id
        ) AS verificada,
        u.tipo_cuenta = 'INVITADO' AND u.estado = 'ACTIVO' AND d.revocado_en IS NULL
            AND d.credencial_expira_en <= now() AS invitado_vencido
    FROM willaricuy.dispositivo d
    JOIN willaricuy.usuario u USING (usuario_id)
    WHERE d.credencial_hash = $1
`;

export const consultas = {
    verificar: readFileSync(new URL('../sql/001_alertas_comunitarias.sql', import.meta.url), 'utf8'),

    // Serializa dos primeras emisiones simultáneas antes de que exista el dispositivo.
    bloquearInstalacion: 'SELECT pg_advisory_xact_lock(hashtextextended($1, 0))',
    bloquearDispositivo: dispositivo + ' FOR UPDATE OF d, u',
    consultarParticipacion: `
        WITH actor AS (${dispositivo})
        SELECT x.verificada AND x.vigente AS verificada,
            l.expira_en AS "expiraEn", l.expira_en IS NOT NULL AS activo
        FROM actor x
        LEFT JOIN willaricuy.participacion_ayuda h ON h.usuario_id = x.usuario_id AND h.estado = 'HABILITADA'
        LEFT JOIN willaricuy.ubicacion_receptor l ON l.usuario_id = h.usuario_id
            AND l.dispositivo_id = x.dispositivo_id AND l.expira_en > now()
    `,
    registrarInvitado: `
        WITH invitado AS (INSERT INTO willaricuy.usuario DEFAULT VALUES RETURNING usuario_id)
        INSERT INTO willaricuy.dispositivo (usuario_id, credencial_hash)
        SELECT usuario_id, $1 FROM invitado RETURNING dispositivo_id, usuario_id
    `,

    habilitarParticipacion: `
        INSERT INTO willaricuy.participacion_ayuda (usuario_id, estado)
        VALUES ($1, 'HABILITADA')
        ON CONFLICT (usuario_id) DO UPDATE SET estado = 'HABILITADA', aceptada_en = now()
    `,
    actualizarUbicacion: `
        INSERT INTO willaricuy.ubicacion_receptor (
            dispositivo_id, usuario_id, latitud, longitud, precision_m, observada_en, expira_en
        )
        SELECT $1, $2, round($3::numeric, 3), round($4::numeric, 3), $5,
            muestra, muestra + interval '15 minutes'
        FROM (SELECT now() - $6::integer * interval '1 millisecond' AS muestra) t
        ON CONFLICT (dispositivo_id) DO UPDATE SET
            latitud = EXCLUDED.latitud, longitud = EXCLUDED.longitud, precision_m = EXCLUDED.precision_m,
            observada_en = EXCLUDED.observada_en, expira_en = EXCLUDED.expira_en
        RETURNING true AS activo, expira_en AS "expiraEn"
    `,
    // El trigger pausar_recepcion retira las muestras de toda la cuenta.
    pausarParticipacion: `
        UPDATE willaricuy.participacion_ayuda SET estado = 'PAUSADA'
        WHERE usuario_id = $1 AND estado = 'HABILITADA'
    `,
    liberarTokenCaducado: `
        UPDATE willaricuy.dispositivo SET token_push = NULL, permite_notificaciones = false
        WHERE token_push = $1 AND (revocado_en IS NOT NULL OR credencial_expira_en <= now())
    `,
    actualizarToken: `
        UPDATE willaricuy.dispositivo d
        SET token_push = $2, permite_notificaciones = $2::text IS NOT NULL, ultima_actividad_en = now()
        WHERE d.dispositivo_id = $1 AND ($2::text IS NULL OR EXISTS (
            SELECT 1 FROM willaricuy.ubicacion_receptor l
            JOIN willaricuy.participacion_ayuda h USING (usuario_id)
            WHERE l.dispositivo_id = d.dispositivo_id AND l.expira_en > now() AND h.estado = 'HABILITADA'
        ))
    `,

    buscarAlertaExistente: `
        SELECT alerta_id FROM willaricuy.alerta
        WHERE dispositivo_id = $1 AND clave_solicitud = $2 AND tipo = 'COMUNITARIA'
    `,
    contarAlertasRecientes: `
        SELECT count(*)::integer AS cantidad FROM willaricuy.alerta
        WHERE usuario_id = $1 AND tipo = 'COMUNITARIA' AND creada_en > now() - interval '5 minutes'
    `,
    crearAlerta: `
        INSERT INTO willaricuy.alerta (
            alerta_id, clave_solicitud, usuario_id, dispositivo_id, tipo, compartir_comunidad,
            latitud_aproximada, longitud_aproximada
        ) VALUES ($1, $1, $2, $3, 'COMUNITARIA', true, round($4::numeric, 2), round($5::numeric, 2))
        ON CONFLICT DO NOTHING RETURNING expira_en
    `,
    registrarPosicion: `
        WITH sesion AS (
            INSERT INTO willaricuy.sesion_ubicacion (alerta_id, expira_en)
            SELECT alerta_id, expira_en FROM willaricuy.alerta WHERE alerta_id = $1
            RETURNING sesion_id
        )
        INSERT INTO willaricuy.posicion_ubicacion (sesion_id, latitud, longitud, precision_m)
        SELECT sesion_id, $2, $3, $4 FROM sesion
    `,
    moverOrigen: `
        SELECT s.sesion_id FROM willaricuy.alerta a JOIN willaricuy.sesion_ubicacion s USING (alerta_id)
        WHERE a.alerta_id = $1 AND a.dispositivo_id = $2 AND a.tipo = 'COMUNITARIA'
          AND a.estado = 'ACTIVA' AND a.expira_en > now() AND s.alerta_id = a.alerta_id
          AND s.detenida_en IS NULL AND s.expira_en > now()
        FOR UPDATE OF a, s
    `,
    moverPosicion: `
        UPDATE willaricuy.posicion_ubicacion
        SET latitud = $2, longitud = $3, precision_m = $4, registrada_en = clock_timestamp()
        WHERE sesion_id = $1
    `,
    muestraParaCompartir: `
        SELECT expira_en::text AS muestra FROM willaricuy.ubicacion_receptor
        WHERE dispositivo_id = $1 AND expira_en > now()
    `,
    elegirDestinatarios: 'SELECT willaricuy.preparar_alerta_comunitaria($1)',

    autorizarEncuentro: `
        INSERT INTO willaricuy.encuentro_alerta (alerta_id, usuario_id, dispositivo_id, latitud, longitud)
        VALUES ($1,$2,$3,$4,$5)
        ON CONFLICT (alerta_id,usuario_id) DO UPDATE SET
            dispositivo_id=excluded.dispositivo_id, latitud=excluded.latitud, longitud=excluded.longitud, actualizada_en=now()
    `,
    moverAyudante: `
        UPDATE willaricuy.encuentro_alerta SET latitud=$3, longitud=$4, actualizada_en=now()
        WHERE alerta_id=$1 AND dispositivo_id=$2 AND latitud IS NOT NULL
    `,
    retirarAyudante: `
        DELETE FROM willaricuy.encuentro_alerta WHERE usuario_id=$1 AND latitud IS NOT NULL
          AND ($2::uuid IS NULL OR alerta_id=$2)
    `,
    // La función mapa_alerta_usuario comprueba vigencia. El detalle preciso requiere
    // además el permiso del origen y la aceptación GPS del dispositivo consultante.
    alertasVisibles: `
        WITH actor AS (${dispositivo})
        SELECT a.alerta_id AS id, a.creada_en AS "creadaEn", a.expira_en AS "expiraEn",
            CASE WHEN a.estado = 'ACTIVA' AND a.expira_en <= now() THEN 'EXPIRADA'
                ELSE a.estado END AS estado,
            CASE WHEN d.estado_respuesta = 'VISTA' THEN 'PENDIENTE' ELSE d.estado_respuesta END AS respuesta,
            (origen.alerta_id IS NOT NULL AND a.estado='ACTIVA' AND a.expira_en > now()) AS encuentro,
            (m.latitud IS NOT NULL AND propio.latitud IS NOT NULL AND origen.alerta_id IS NOT NULL AND $2::uuid IS NOT NULL) AS "gpsMutuo",
            coalesce(z.actualizada, m.actualizada_en) AS "actualizadaEn",
            coalesce(z.latitud, m.latitud)::float8 AS latitud,
            coalesce(z.longitud, m.longitud)::float8 AS longitud, totales.destinatarios, totales.aceptadas, coalesce(gps.puntos, zonas.puntos) AS ayudantes,
            (propio.latitud IS NOT NULL OR COALESCE(zonas.comparte, false)) AS "comparteZona"
        FROM actor x
        JOIN willaricuy.alerta a ON a.tipo = 'COMUNITARIA'
        LEFT JOIN willaricuy.destinatario_comunitario d
            ON d.alerta_id = a.alerta_id AND d.usuario_id = x.usuario_id
        LEFT JOIN willaricuy.participacion_ayuda h ON h.usuario_id = d.usuario_id
        LEFT JOIN LATERAL willaricuy.mapa_alerta_usuario(a.alerta_id, x.usuario_id) m
            ON a.usuario_id = x.usuario_id OR d.estado_respuesta = 'ACEPTADA'
        LEFT JOIN willaricuy.encuentro_alerta origen ON origen.alerta_id=a.alerta_id
            AND origen.usuario_id=a.usuario_id AND origen.latitud IS NULL
        LEFT JOIN willaricuy.encuentro_alerta propio ON propio.alerta_id=a.alerta_id
            AND propio.usuario_id=x.usuario_id AND propio.dispositivo_id=x.dispositivo_id AND d.estado_respuesta='ACEPTADA'
        LEFT JOIN LATERAL (
            SELECT json_agg(json_build_object('latitud',g.latitud,'longitud',g.longitud,
                'actualizadaEn',g.actualizada_en) ORDER BY g.usuario_id) AS puntos
            FROM willaricuy.encuentro_alerta g
            JOIN willaricuy.destinatario_comunitario t USING (alerta_id,usuario_id)
            JOIN willaricuy.usuario u ON u.usuario_id=g.usuario_id AND u.estado='ACTIVO'
            JOIN willaricuy.participacion_ayuda h2 ON h2.usuario_id=g.usuario_id AND h2.estado='HABILITADA'
            JOIN willaricuy.dispositivo e ON e.dispositivo_id=g.dispositivo_id AND e.usuario_id=g.usuario_id
                AND e.revocado_en IS NULL AND e.credencial_expira_en > now()
            WHERE g.alerta_id=a.alerta_id AND g.latitud IS NOT NULL AND t.estado_respuesta='ACEPTADA'
                AND t.expira_en>now() AND a.dispositivo_id=x.dispositivo_id AND a.usuario_id=x.usuario_id
        ) gps ON $2::uuid IS NOT NULL AND origen.alerta_id IS NOT NULL AND m.latitud IS NOT NULL
        LEFT JOIN LATERAL (
            SELECT CASE WHEN autorizado THEN p.latitud ELSE round(p.latitud, 2) END AS latitud,
                CASE WHEN autorizado THEN p.longitud ELSE round(p.longitud, 2) END AS longitud, p.registrada_en AS actualizada
            FROM willaricuy.sesion_ubicacion s JOIN willaricuy.posicion_ubicacion p USING (sesion_id)
            CROSS JOIN LATERAL (SELECT origen.alerta_id IS NOT NULL AND propio.latitud IS NOT NULL
                AND $2::uuid IS NOT NULL AS autorizado) permiso
            WHERE s.alerta_id = a.alerta_id AND m.nivel_ubicacion = 'APROXIMADA'
            ORDER BY p.registrada_en DESC LIMIT 1
        ) z ON true
        LEFT JOIN LATERAL (
            SELECT count(*)::int AS destinatarios,
                count(*) FILTER (WHERE t.estado_respuesta = 'ACEPTADA')::int AS aceptadas
            FROM willaricuy.destinatario_comunitario t WHERE t.alerta_id = a.alerta_id
        ) totales ON a.usuario_id = x.usuario_id
        LEFT JOIN LATERAL (
            SELECT json_agg(json_build_object('latitud', round(l.latitud * 200) / 200,
                'longitud', round(l.longitud * 200) / 200)) FILTER (WHERE a.usuario_id = x.usuario_id) AS puntos,
                bool_or(l.dispositivo_id = x.dispositivo_id) AS comparte
            FROM willaricuy.destinatario_comunitario t
            JOIN willaricuy.participacion_ayuda p ON p.usuario_id = t.usuario_id AND p.estado = 'HABILITADA'
            JOIN willaricuy.usuario u ON u.usuario_id = t.usuario_id AND u.estado = 'ACTIVO'
            JOIN willaricuy.ubicacion_receptor l ON l.usuario_id = t.usuario_id AND l.expira_en > now()
            JOIN willaricuy.dispositivo e ON e.dispositivo_id = l.dispositivo_id
                AND e.revocado_en IS NULL AND e.credencial_expira_en > now()
            WHERE t.alerta_id = a.alerta_id AND t.estado_respuesta = 'ACEPTADA' AND t.expira_en > now()
                AND ($4::jsonb ->> l.dispositivo_id::text) = l.expira_en::text
        ) zonas ON m.latitud IS NOT NULL AND $4::jsonb IS NOT NULL
        WHERE x.vigente AND ($2::uuid IS NULL OR a.alerta_id = $2) AND (
            (a.usuario_id = x.usuario_id AND $3 <> 'recibidas')
            OR (x.verificada AND h.estado = 'HABILITADA' AND $3 <> 'emitidas')
        )
        ORDER BY a.creada_en DESC, a.alerta_id DESC LIMIT 50
    `,
    bloquearAlerta: `
        SELECT a.estado = 'ACTIVA' AND least(a.expira_en, d.expira_en, s.expira_en) > now()
                AND s.detenida_en IS NULL AS activa, d.estado_respuesta AS respuesta,
            EXISTS (SELECT 1 FROM willaricuy.encuentro_alerta g WHERE g.alerta_id=a.alerta_id AND g.usuario_id=a.usuario_id AND g.latitud IS NULL) AS encuentro
        FROM willaricuy.alerta a
        JOIN willaricuy.sesion_ubicacion s USING (alerta_id)
        JOIN willaricuy.destinatario_comunitario d USING (alerta_id)
        JOIN willaricuy.participacion_ayuda h ON h.usuario_id = d.usuario_id
        WHERE d.usuario_id = $1 AND a.alerta_id = $2 AND a.tipo = 'COMUNITARIA' AND h.estado = 'HABILITADA'
        FOR UPDATE OF a, d
    `,
    responderAlerta: `
        UPDATE willaricuy.destinatario_comunitario
        SET estado_respuesta = $3, respondida_en = now()
        WHERE usuario_id = $1 AND alerta_id = $2 AND estado_respuesta IN ('PENDIENTE', 'VISTA')
    `,
    cancelarAlerta: `
        UPDATE willaricuy.alerta SET estado = 'CANCELADA', finalizada_en = now()
        WHERE usuario_id = $1 AND alerta_id = $2 AND tipo = 'COMUNITARIA'
            AND estado = 'ACTIVA' AND expira_en > now()
    `,
    retirarPosicion: `
        DELETE FROM willaricuy.posicion_ubicacion p USING willaricuy.sesion_ubicacion s
        WHERE p.sesion_id = s.sesion_id AND s.alerta_id = $1 AND s.detenida_en IS NOT NULL
    `,

    // Solo se reservan envíos comunitarios pendientes para dispositivos elegibles.
    // SKIP LOCKED permite ejecutar varios trabajadores sin tomar el mismo aviso.
    reservarAvisos: `
        WITH pendientes AS (
            SELECT e.envio_id, n.alerta_id, d.dispositivo_id, d.token_push AS token_fcm,
                least(a.expira_en, n.expira_en, r.expira_en, l.expira_en, d.credencial_expira_en) AS expira_en
            FROM willaricuy.envio_notificacion e
            JOIN willaricuy.notificacion n USING (notificacion_id)
            JOIN willaricuy.alerta a USING (alerta_id)
            JOIN willaricuy.destinatario_comunitario r ON r.alerta_id = a.alerta_id AND r.usuario_id = e.usuario_id
            JOIN willaricuy.participacion_ayuda h ON h.usuario_id = e.usuario_id
            JOIN willaricuy.dispositivo d ON d.dispositivo_id = e.dispositivo_id
            JOIN willaricuy.ubicacion_receptor l ON l.dispositivo_id = d.dispositivo_id
            JOIN willaricuy.usuario u ON u.usuario_id = e.usuario_id
            WHERE e.estado = 'PENDIENTE' AND e.intentos < 10
                AND (e.proximo_intento_en IS NULL OR e.proximo_intento_en <= now())
                AND a.tipo = 'COMUNITARIA' AND a.estado = 'ACTIVA' AND a.expira_en > now()
                AND n.tipo = 'ALERTA' AND n.expira_en > now() AND r.expira_en > now()
                AND r.estado_respuesta = 'PENDIENTE' AND h.estado = 'HABILITADA'
                AND u.estado = 'ACTIVO' AND u.tipo_cuenta = 'REGISTRADO'
                AND EXISTS (SELECT 1 FROM willaricuy.identidad_acceso i WHERE i.usuario_id = u.usuario_id)
                AND d.revocado_en IS NULL AND d.credencial_expira_en > now()
                AND d.permite_notificaciones AND d.token_push IS NOT NULL AND l.expira_en > now()
            ORDER BY n.creada_en, e.envio_id LIMIT 10 FOR UPDATE OF e SKIP LOCKED
        )
        UPDATE willaricuy.envio_notificacion e
        SET intentos = e.intentos + 1, ultimo_intento_en = now(), proximo_intento_en = now() + interval '90 seconds'
        FROM pendientes p WHERE e.envio_id = p.envio_id
        RETURNING e.envio_id, e.intentos, p.alerta_id, p.dispositivo_id, p.token_fcm, p.expira_en
    `,
    actualizarAviso: `
        UPDATE willaricuy.envio_notificacion
        SET estado = CASE WHEN $3::text IS NOT NULL THEN 'ACEPTADO_PROVEEDOR'
                WHEN $4::integer IS NULL OR intentos >= 10 THEN 'FALLIDO' ELSE 'PENDIENTE' END,
            identificador_proveedor = $3,
            proximo_intento_en = CASE WHEN intentos < 10 THEN now() + $4 * interval '1 second' END
        WHERE envio_id = $1 AND intentos = $2 AND estado = 'PENDIENTE'
    `,
    retirarTokenVencido: `
        UPDATE willaricuy.dispositivo SET token_push = NULL
        WHERE dispositivo_id = $1 AND token_push = $2
    `,

    // La depuración global del modelo abarca otros módulos. Este trabajador
    // solo limpia las ubicaciones de receptores y las alertas comunitarias.
    depurarDatos: `
        UPDATE willaricuy.alerta SET estado = 'EXPIRADA', finalizada_en = expira_en
        WHERE tipo = 'COMUNITARIA' AND estado = 'ACTIVA' AND expira_en <= now();

        DELETE FROM willaricuy.posicion_ubicacion p USING willaricuy.sesion_ubicacion s, willaricuy.alerta a
        WHERE p.sesion_id = s.sesion_id AND s.alerta_id = a.alerta_id AND a.tipo = 'COMUNITARIA'
            AND (s.expira_en <= now() OR s.detenida_en IS NOT NULL);

        DELETE FROM willaricuy.encuentro_alerta g USING willaricuy.alerta a
        WHERE g.alerta_id=a.alerta_id AND (a.estado <> 'ACTIVA' OR a.expira_en <= now());
        DELETE FROM willaricuy.ubicacion_receptor WHERE expira_en <= now();

        DELETE FROM willaricuy.notificacion n USING willaricuy.alerta a
        WHERE n.alerta_id = a.alerta_id AND a.tipo = 'COMUNITARIA' AND n.tipo = 'ALERTA'
            AND n.expira_en < now() - interval '7 days';

        DELETE FROM willaricuy.alerta a WHERE a.tipo = 'COMUNITARIA' AND a.estado <> 'ACTIVA'
            AND (a.finalizada_en < now() - interval '30 days' OR
                (a.finalizada_en < now() - interval '24 hours' AND NOT EXISTS (
                    SELECT 1 FROM willaricuy.preferencia_usuario p WHERE p.usuario_id = a.usuario_id AND p.guardar_historial
                )));
    `,
};
