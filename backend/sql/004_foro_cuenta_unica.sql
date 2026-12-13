BEGIN;

-- Las cuentas y publicaciones antiguas se conservan. No es posible vincular
-- de forma fiable los nombres de usuario históricos con los correos nuevos.
ALTER TABLE willaricuy_foro.publicaciones
    ADD COLUMN IF NOT EXISTS usuario_id uuid REFERENCES willaricuy_cuenta.usuario(id);
ALTER TABLE willaricuy_foro.publicaciones ALTER COLUMN autora_id DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'willaricuy_foro.publicaciones'::regclass
          AND conname = 'publicaciones_una_identidad'
    ) THEN
        ALTER TABLE willaricuy_foro.publicaciones
            ADD CONSTRAINT publicaciones_una_identidad
            CHECK ((autora_id IS NOT NULL) <> (usuario_id IS NOT NULL));
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS publicaciones_usuario_fecha
    ON willaricuy_foro.publicaciones(usuario_id, creada_en DESC);

COMMIT;
