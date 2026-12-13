BEGIN;
CREATE TABLE IF NOT EXISTS willaricuy_foro.abrazo (
    publicacion_id uuid NOT NULL REFERENCES willaricuy_foro.publicaciones(id) ON DELETE CASCADE,
    usuario_id uuid NOT NULL REFERENCES willaricuy_cuenta.usuario(id) ON DELETE CASCADE,
    PRIMARY KEY (publicacion_id, usuario_id)
);
CREATE TABLE IF NOT EXISTS willaricuy_foro.comentario (
    publicacion_id uuid NOT NULL REFERENCES willaricuy_foro.publicaciones(id) ON DELETE CASCADE,
    usuario_id uuid NOT NULL REFERENCES willaricuy_cuenta.usuario(id) ON DELETE CASCADE,
    solicitud uuid NOT NULL,
    texto text NOT NULL CHECK (char_length(btrim(texto)) BETWEEN 1 AND 400),
    creado_en timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (publicacion_id, usuario_id, solicitud)
);
CREATE INDEX IF NOT EXISTS comentarios_por_fecha ON willaricuy_foro.comentario(publicacion_id, creado_en);
ALTER TABLE willaricuy_foro.abrazo ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_foro.comentario ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON willaricuy_foro.abrazo, willaricuy_foro.comentario FROM PUBLIC;
COMMIT;
