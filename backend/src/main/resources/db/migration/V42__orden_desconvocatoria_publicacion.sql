-- El reloj de inicio de transacción no determina el orden de publicación y desconvocatoria.
-- Las filas anteriores conservan NULL: no es posible reconstruir el orden real de operaciones concurrentes.
ALTER TABLE gestion_patin.inscripcion_competencia
    ADD COLUMN desconvocada_publicada boolean;

COMMENT ON COLUMN gestion_patin.inscripcion_competencia.desconvocada_publicada IS
    'Estado de publicación al desconvocar; NULL para filas anteriores a V42 o convocadas.';

CREATE FUNCTION gestion_patin.f6_marcar_desconvocatoria_publicada() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        NEW.desconvocada_publicada := NULL;
    ELSIF OLD.desconvocado_en IS NULL AND NEW.desconvocado_en IS NOT NULL THEN
        -- El trigger de validación anterior ya mantiene FOR SHARE sobre esta competencia.
        SELECT c.publicada_en IS NOT NULL INTO NEW.desconvocada_publicada
        FROM gestion_patin.competencia c
        WHERE c.id = NEW.competencia_id AND c.escuela_id = NEW.escuela_id;
    ELSIF NEW.desconvocado_en IS NULL THEN
        NEW.desconvocada_publicada := NULL;
    ELSE
        NEW.desconvocada_publicada := OLD.desconvocada_publicada;
    END IF;
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.f6_marcar_desconvocatoria_publicada() FROM PUBLIC;
-- PostgreSQL ejecuta triggers del mismo tipo por nombre: debe correr después de validar.
CREATE TRIGGER trg_inscripcion_competencia_z_publicacion
    BEFORE INSERT OR UPDATE ON gestion_patin.inscripcion_competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_marcar_desconvocatoria_publicada();
