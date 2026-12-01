-- Solo el registro técnico de idempotencia; no cambia solicitudes ni datos declarados.
ALTER TABLE gestion_patin.solicitud_idempotencia ADD COLUMN vence_en timestamptz;

-- La protección de las claves preexistentes empieza en su creación original: treinta días de tiempo transcurrido.
UPDATE gestion_patin.solicitud_idempotencia SET vence_en = creada_en + interval '720 hours';

ALTER TABLE gestion_patin.solicitud_idempotencia
    ALTER COLUMN vence_en SET DEFAULT (now() + interval '720 hours'),
    ALTER COLUMN vence_en SET NOT NULL,
    ADD CONSTRAINT ck_solicitud_idempotencia_vencimiento CHECK (vence_en > creada_en);

CREATE INDEX ix_solicitud_idempotencia_familia_vencimiento
    ON gestion_patin.solicitud_idempotencia (escuela_id, familia_id, vence_en);

-- La aplicación conserva el bloqueo familiar hasta comprobar el cupo e insertar.
-- La función verifica el alcance y usa un único instante también si se invoca por separado.
CREATE FUNCTION gestion_patin.preparar_alta_solicitud(
    p_escuela uuid, p_familia uuid, p_actor uuid, p_clave uuid
) RETURNS TABLE (
    instante timestamptz, huella varchar, respuesta_http smallint, solicitud_id uuid, respuesta_estado varchar
)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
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
        RETURN;
    END IF;

    instante := clock_timestamp();
    SELECT i.huella, i.respuesta_http, i.solicitud_id, i.respuesta_estado
      INTO huella, respuesta_http, solicitud_id, respuesta_estado
      FROM gestion_patin.solicitud_idempotencia i
     WHERE i.escuela_id = p_escuela AND i.familia_id = p_familia
       AND i.solicitante_id = p_actor AND i.clave = p_clave AND i.vence_en > instante;
    IF NOT FOUND THEN
        DELETE FROM gestion_patin.solicitud_idempotencia
         WHERE escuela_id = p_escuela AND familia_id = p_familia AND vence_en <= instante;
    END IF;
    RETURN NEXT;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.preparar_alta_solicitud(uuid, uuid, uuid, uuid) FROM PUBLIC;
