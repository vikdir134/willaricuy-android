-- El usuario del modelo 2.1 se vincula solo tras acreditar una identidad.
-- Cada sesión verificada tiene su propio dispositivo. La instalación invitada queda aparte.
BEGIN;
ALTER TABLE willaricuy_cuenta.usuario
    ADD COLUMN IF NOT EXISTS comunidad_id uuid UNIQUE REFERENCES willaricuy.usuario(usuario_id);
ALTER TABLE willaricuy_cuenta.sesion
    ADD COLUMN IF NOT EXISTS dispositivo_id uuid UNIQUE REFERENCES willaricuy.dispositivo(dispositivo_id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS reto_hash text,
    ADD COLUMN IF NOT EXISTS reto_expira_en timestamptz;

CREATE OR REPLACE FUNCTION willaricuy_cuenta.revocar_receptor() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
BEGIN
    IF OLD.dispositivo_id IS NOT NULL THEN
        UPDATE willaricuy.dispositivo SET revocado_en = COALESCE(revocado_en, now()),
            token_push = NULL, permite_notificaciones = false
        WHERE dispositivo_id = OLD.dispositivo_id;
        DELETE FROM willaricuy.ubicacion_receptor WHERE dispositivo_id = OLD.dispositivo_id;
    END IF;
    RETURN OLD;
END $$;
REVOKE ALL ON FUNCTION willaricuy_cuenta.revocar_receptor() FROM PUBLIC;
CREATE OR REPLACE TRIGGER revocar_receptor AFTER DELETE ON willaricuy_cuenta.sesion
FOR EACH ROW EXECUTE FUNCTION willaricuy_cuenta.revocar_receptor();
COMMIT;
