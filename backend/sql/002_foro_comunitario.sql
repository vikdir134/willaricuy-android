BEGIN;

CREATE SCHEMA IF NOT EXISTS willaricuy_foro;
REVOKE ALL ON SCHEMA willaricuy_foro FROM PUBLIC;

CREATE TABLE IF NOT EXISTS willaricuy_foro.cuentas (
    id uuid PRIMARY KEY,
    usuario text UNIQUE NOT NULL,
    sal bytea NOT NULL,
    clave_hash bytea NOT NULL
);

CREATE TABLE IF NOT EXISTS willaricuy_foro.sesiones (
    token_hash text PRIMARY KEY,
    cuenta_id uuid NOT NULL REFERENCES willaricuy_foro.cuentas(id) ON DELETE CASCADE,
    vence_en timestamptz NOT NULL DEFAULT now() + interval '30 days'
);

CREATE TABLE IF NOT EXISTS willaricuy_foro.distritos (
    id text PRIMARY KEY,
    nombre text UNIQUE NOT NULL,
    latitud double precision NOT NULL,
    longitud double precision NOT NULL
);

INSERT INTO willaricuy_foro.distritos (id, nombre, latitud, longitud) VALUES
    ('barranco', 'Barranco', -12.1464, -77.0206),
    ('lima', 'Lima Cercado', -12.0464, -77.0428),
    ('los-olivos', 'Los Olivos', -11.9916, -77.0709),
    ('miraflores', 'Miraflores', -12.1219, -77.0296),
    ('san-borja', 'San Borja', -12.1073, -77.0028),
    ('san-isidro', 'San Isidro', -12.0977, -77.0362),
    ('sjl', 'San Juan de Lurigancho', -11.9808, -77.0068),
    ('surco', 'Santiago de Surco', -12.1439, -77.0061),
    ('ves', 'Villa El Salvador', -12.2136, -76.9370)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS willaricuy_foro.publicaciones (
    id uuid PRIMARY KEY,
    autora_id uuid NOT NULL REFERENCES willaricuy_foro.cuentas(id),
    tipo text NOT NULL CHECK (tipo IN ('MENSAJE', 'AVISO')),
    distrito_id text NOT NULL REFERENCES willaricuy_foro.distritos(id),
    relato text NOT NULL CHECK (char_length(relato) BETWEEN 1 AND 1000),
    referencia text CHECK (char_length(referencia) BETWEEN 1 AND 200),
    foto bytea CHECK (octet_length(foto) BETWEEN 4 AND 1048576),
    estado text NOT NULL DEFAULT 'EN_REVISION' CHECK (estado IN ('EN_REVISION', 'APROBADA', 'RECHAZADA')),
    texto_publico text CHECK (char_length(texto_publico) BETWEEN 1 AND 1000),
    creada_en timestamptz NOT NULL DEFAULT now(),
    revisada_en timestamptz,
    CHECK (tipo <> 'AVISO' OR referencia IS NOT NULL),
    CHECK ((estado = 'APROBADA') = (texto_publico IS NOT NULL)),
    CHECK ((estado = 'EN_REVISION') = (revisada_en IS NULL))
);

CREATE INDEX IF NOT EXISTS publicaciones_autora_fecha
    ON willaricuy_foro.publicaciones (autora_id, creada_en DESC);
CREATE INDEX IF NOT EXISTS publicaciones_revision_fecha
    ON willaricuy_foro.publicaciones (estado, creada_en DESC);

ALTER TABLE willaricuy_foro.cuentas ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_foro.sesiones ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_foro.distritos ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_foro.publicaciones ENABLE ROW LEVEL SECURITY;

COMMIT;
