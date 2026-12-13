BEGIN;
CREATE SCHEMA IF NOT EXISTS willaricuy_cuenta;
REVOKE ALL ON SCHEMA willaricuy_cuenta FROM PUBLIC;
CREATE TABLE IF NOT EXISTS willaricuy_cuenta.usuario (
    id uuid PRIMARY KEY,
    alias text NOT NULL CHECK (char_length(alias) BETWEEN 2 AND 40),
    correo text NOT NULL UNIQUE CHECK (char_length(correo) <= 254),
    clave_hash text NOT NULL,
    respaldo_contactos boolean NOT NULL DEFAULT false,
    creado_en timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS willaricuy_cuenta.sesion (
    token_hash text PRIMARY KEY CHECK (char_length(token_hash) = 64),
    usuario_id uuid NOT NULL REFERENCES willaricuy_cuenta.usuario(id) ON DELETE CASCADE,
    expira_en timestamptz NOT NULL DEFAULT now() + interval '7 days'
);
CREATE INDEX IF NOT EXISTS cuenta_sesion_usuario ON willaricuy_cuenta.sesion(usuario_id);
CREATE TABLE IF NOT EXISTS willaricuy_cuenta.respaldo_contactos (
    usuario_id uuid PRIMARY KEY REFERENCES willaricuy_cuenta.usuario(id) ON DELETE CASCADE,
    contactos jsonb NOT NULL CHECK (jsonb_typeof(contactos) = 'array'),
    actualizado_en timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE willaricuy_cuenta.usuario ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_cuenta.sesion ENABLE ROW LEVEL SECURITY;
ALTER TABLE willaricuy_cuenta.respaldo_contactos ENABLE ROW LEVEL SECURITY;
COMMIT;
