BEGIN;

-- La cuenta local funciona también sin vincular la identidad Google de alertas.
ALTER TABLE willaricuy_cuenta.usuario
    ADD COLUMN IF NOT EXISTS rol text NOT NULL DEFAULT 'USUARIO'
        CHECK (rol IN ('USUARIO', 'APROBADOR', 'PROFESIONAL')),
    ADD COLUMN IF NOT EXISTS demo boolean NOT NULL DEFAULT false;

ALTER TABLE willaricuy_foro.publicaciones
    ADD COLUMN IF NOT EXISTS revisor_id uuid REFERENCES willaricuy_cuenta.usuario(id)
        CHECK (revisor_id IS NULL OR revisor_id IS DISTINCT FROM usuario_id);

CREATE TABLE IF NOT EXISTS willaricuy_cuenta.profesional (
    cuenta_id uuid PRIMARY KEY REFERENCES willaricuy_cuenta.usuario(id) ON DELETE CASCADE,
    categoria text NOT NULL CHECK (categoria IN ('Psicología','Asesoría legal','Trabajo social')),
    especialidad text NOT NULL CHECK (char_length(especialidad) BETWEEN 2 AND 100),
    disponible boolean NOT NULL DEFAULT true
);

-- Un hilo por pareja. El primer mensaje del usuario abre la conversación.
CREATE TABLE IF NOT EXISTS willaricuy_cuenta.mensaje (
    orden bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id uuid NOT NULL REFERENCES willaricuy_cuenta.usuario(id),
    profesional_id uuid NOT NULL REFERENCES willaricuy_cuenta.profesional(cuenta_id),
    remitente_id uuid NOT NULL CHECK (remitente_id IN (usuario_id, profesional_id)),
    solicitud uuid NOT NULL,
    texto text NOT NULL CHECK (char_length(btrim(texto)) BETWEEN 1 AND 2000),
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK (usuario_id <> profesional_id),
    UNIQUE (remitente_id, solicitud)
);
CREATE INDEX IF NOT EXISTS mensaje_por_profesional
    ON willaricuy_cuenta.mensaje(profesional_id, usuario_id, orden DESC);
CREATE INDEX IF NOT EXISTS mensaje_por_usuario
    ON willaricuy_cuenta.mensaje(usuario_id, profesional_id, orden DESC);
ALTER TABLE willaricuy_cuenta.profesional ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_cuenta.mensaje ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON willaricuy_cuenta.profesional, willaricuy_cuenta.mensaje FROM PUBLIC;
COMMIT;
