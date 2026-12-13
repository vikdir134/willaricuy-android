-- Un permiso del origen (sin copiar su GPS) y, al aceptar, el último punto del ayudante.
-- Las alertas anteriores no se convierten en precisas.
CREATE TABLE IF NOT EXISTS willaricuy.encuentro_alerta (
    alerta_id uuid NOT NULL REFERENCES willaricuy.alerta(alerta_id) ON DELETE CASCADE,
    usuario_id uuid NOT NULL REFERENCES willaricuy.usuario(usuario_id) ON DELETE CASCADE,
    dispositivo_id uuid NOT NULL REFERENCES willaricuy.dispositivo(dispositivo_id) ON DELETE CASCADE,
    latitud numeric(9,6) CHECK (latitud BETWEEN -90 AND 90),
    longitud numeric(9,6) CHECK (longitud BETWEEN -180 AND 180),
    actualizada_en timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (alerta_id, usuario_id),
    CHECK ((latitud IS NULL) = (longitud IS NULL))
);
ALTER TABLE willaricuy.encuentro_alerta ENABLE ROW LEVEL SECURITY;
