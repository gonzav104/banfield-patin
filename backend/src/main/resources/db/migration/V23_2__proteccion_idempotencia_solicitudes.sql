-- Solo el registro técnico de idempotencia; no cambia solicitudes ni datos declarados.
ALTER TABLE gestion_patin.solicitud_idempotencia ADD COLUMN vence_en timestamptz;

-- La protección de las claves preexistentes empieza en su creación original: treinta días de tiempo transcurrido.
UPDATE gestion_patin.solicitud_idempotencia SET vence_en = creada_en + interval '720 hours';

ALTER TABLE gestion_patin.solicitud_idempotencia
    ALTER COLUMN vence_en SET NOT NULL,
    ADD CONSTRAINT ck_solicitud_idempotencia_vencimiento CHECK (vence_en > creada_en);

CREATE INDEX ix_solicitud_idempotencia_familia_vencimiento
    ON gestion_patin.solicitud_idempotencia (escuela_id, familia_id, vence_en);

-- La aplicación toma el mismo bloqueo antes de leer la clave y lo conserva hasta contar e insertar.
-- También se exige aquí para no permitir una depuración concurrente o fuera del alcance autorizado.
CREATE FUNCTION gestion_patin.depurar_claves_solicitud(
    p_escuela uuid, p_familia uuid, p_actor uuid, p_corte timestamptz
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF p_corte IS NULL THEN
        RETURN false;
    END IF;

    PERFORM 1
      FROM gestion_patin.familia f
      JOIN gestion_patin.escuela e ON e.id = f.escuela_id
     WHERE f.id = p_familia AND f.escuela_id = p_escuela AND f.activa AND e.activa
       AND EXISTS (
           SELECT 1 FROM gestion_patin.usuario u
           WHERE u.id = p_actor AND u.familia_id = f.id AND u.escuela_id = e.id
             AND u.rol = 'FAMILIA' AND u.activo
       )
     FOR UPDATE OF f;
    IF NOT FOUND THEN
        RETURN false;
    END IF;

    DELETE FROM gestion_patin.solicitud_idempotencia
    WHERE escuela_id = p_escuela AND familia_id = p_familia
      AND vence_en <= least(p_corte, clock_timestamp());
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.depurar_claves_solicitud(uuid, uuid, uuid, timestamptz) FROM PUBLIC;
