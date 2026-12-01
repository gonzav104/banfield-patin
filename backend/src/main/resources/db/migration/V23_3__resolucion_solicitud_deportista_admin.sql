-- El resultado conserva una referencia inequívoca al vínculo, aun si se revoca posteriormente.
ALTER TABLE gestion_patin.solicitud_familiar
    ADD CONSTRAINT fk_solicitud_resultado_vinculo
    FOREIGN KEY (escuela_id, familia_id, resultado_deportista_id)
    REFERENCES gestion_patin.familia_deportista(escuela_id, familia_id, deportista_id);

CREATE FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(p_escuela uuid, p_actor uuid, p_id uuid)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    -- Orden: familia, solicitud, deportista y vínculo. NO KEY UPDATE evita bloquear la
    -- comprobación de FK de una vinculación ordinaria que ya tomó el bloqueo de deportista.
    PERFORM 1 FROM gestion_patin.solicitud_familiar s
      JOIN gestion_patin.familia f ON f.id = s.familia_id AND f.escuela_id = s.escuela_id
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo = 'ALTA_DEPORTISTA'
       AND EXISTS (SELECT 1 FROM gestion_patin.usuario u JOIN gestion_patin.escuela e ON e.id = u.escuela_id
                    WHERE u.id = p_actor AND u.escuela_id = p_escuela AND u.rol = 'ADMIN' AND u.activo AND e.activa)
     FOR NO KEY UPDATE OF f;
    IF NOT FOUND THEN
        RETURN false;
    END IF;
    PERFORM 1 FROM gestion_patin.solicitud_familiar s
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo = 'ALTA_DEPORTISTA'
     FOR UPDATE;
    RETURN FOUND;
END;
$$;

CREATE FUNCTION gestion_patin.resolver_solicitud_deportista_admin(
    p_escuela uuid, p_actor uuid, p_id uuid, p_version bigint, p_estado text,
    p_codigo text, p_detalle text, p_vinculo uuid
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_deportista uuid;
BEGIN
    IF NOT gestion_patin.bloquear_solicitud_deportista_admin(p_escuela, p_actor, p_id)
       OR p_version IS NULL OR p_version < 0 OR p_estado IS NULL THEN
        RETURN false;
    END IF;
    IF p_estado = 'APROBADA' THEN
        IF p_codigo IS NOT NULL OR p_detalle IS NOT NULL OR p_vinculo IS NULL THEN
            RETURN false;
        END IF;
        -- Comparte la exclusión del servicio de vínculos incluso en una invocación directa.
        PERFORM 1 FROM gestion_patin.deportista d
          JOIN gestion_patin.familia_deportista fd ON fd.escuela_id = d.escuela_id AND fd.deportista_id = d.id
          JOIN gestion_patin.solicitud_familiar s ON s.escuela_id = fd.escuela_id AND s.familia_id = fd.familia_id
         WHERE s.id = p_id AND s.escuela_id = p_escuela AND fd.id = p_vinculo
         FOR UPDATE OF d;
        IF NOT FOUND THEN
            RETURN false;
        END IF;
        SELECT fd.deportista_id INTO v_deportista
          FROM gestion_patin.solicitud_deportista sd
          JOIN gestion_patin.familia_deportista fd ON fd.escuela_id = sd.escuela_id AND fd.familia_id = sd.familia_id
          JOIN gestion_patin.deportista d ON d.id = fd.deportista_id AND d.escuela_id = fd.escuela_id
          JOIN gestion_patin.familia f ON f.id = fd.familia_id AND f.escuela_id = fd.escuela_id
         WHERE sd.solicitud_id = p_id AND sd.escuela_id = p_escuela AND fd.id = p_vinculo
           AND fd.estado = 'ACTIVO' AND d.activo AND f.activa AND d.dni = sd.dni;
        IF NOT FOUND THEN
            RETURN false;
        END IF;
    ELSIF p_estado IN ('OBSERVADA', 'RECHAZADA') THEN
        IF p_vinculo IS NOT NULL OR p_codigo IS NULL
           OR p_codigo NOT IN ('DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB')
           OR (p_estado = 'OBSERVADA' AND (p_detalle IS NULL OR btrim(p_detalle) = '' OR length(p_detalle) > 500))
           OR (p_estado = 'RECHAZADA' AND p_detalle IS NOT NULL) THEN
            RETURN false;
        END IF;
    ELSE
        RETURN false;
    END IF;

    UPDATE gestion_patin.solicitud_familiar s
       SET estado = p_estado, version = version + 1, actualizada_en = now(),
           resuelta_por = p_actor, resuelta_en = now(), resultado_deportista_id = v_deportista,
           motivo_codigo = p_codigo, motivo_detalle = p_detalle
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo = 'ALTA_DEPORTISTA'
       AND s.version = p_version AND s.estado = 'PENDIENTE';
    IF NOT FOUND THEN
        RETURN false;
    END IF;
    IF p_estado = 'APROBADA' THEN
        DELETE FROM gestion_patin.solicitud_deportista
         WHERE solicitud_id = p_id AND escuela_id = p_escuela;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'SOLICITUD_SIN_DETALLE' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid) FROM PUBLIC;
