-- Cambios familiares acotados: ni el llamador runtime ni esta función pueden resolver como ADMIN.
-- SQL NULL pide cancelación. Un objeto reemplaza exclusivamente los campos tipados declarados.
CREATE FUNCTION gestion_patin.transicionar_solicitud_deportista(
    p_escuela uuid, p_familia uuid, p_actor uuid, p_id uuid, p_version bigint, p_cambio jsonb
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    UPDATE gestion_patin.solicitud_familiar AS s
       SET estado = CASE WHEN p_cambio IS NULL THEN 'CANCELADA' ELSE 'PENDIENTE' END,
           version = version + 1, actualizada_en = now(),
           motivo_codigo = NULL, motivo_detalle = NULL, resuelta_por = NULL, resuelta_en = NULL
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.familia_id = p_familia
       AND s.tipo = 'ALTA_DEPORTISTA' AND s.version = p_version AND s.estado IN ('PENDIENTE', 'OBSERVADA')
       AND EXISTS (
           SELECT 1 FROM gestion_patin.usuario u
           JOIN gestion_patin.familia f ON f.id = u.familia_id AND f.escuela_id = u.escuela_id
           JOIN gestion_patin.escuela e ON e.id = u.escuela_id
           WHERE u.id = p_actor AND u.rol = 'FAMILIA' AND u.activo AND f.activa AND e.activa
             AND u.escuela_id = p_escuela AND u.familia_id = p_familia
       );
    IF NOT FOUND THEN
        RETURN false;
    END IF;

    IF p_cambio IS NOT NULL THEN
        UPDATE gestion_patin.solicitud_deportista AS d
           SET dni = c.dni, nombre = c.nombre, apellido = c.apellido, cuil = c.cuil,
               fecha_nacimiento = c.fecha_nacimiento, nacionalidad = c.nacionalidad, domicilio = c.domicilio,
               otros_datos_domicilio = c.otros_datos_domicilio, localidad = c.localidad, partido = c.partido,
               codigo_postal = c.codigo_postal, telefono_contacto = c.telefono_contacto,
               email_federativo = c.email_federativo, relacion_declarada = c.relacion_declarada
          FROM jsonb_to_record(p_cambio) AS c(dni text, nombre text, apellido text, cuil text, fecha_nacimiento date,
               nacionalidad text, domicilio text, otros_datos_domicilio text, localidad text, partido text,
               codigo_postal text, telefono_contacto text, email_federativo text, relacion_declarada text)
         WHERE d.solicitud_id = p_id AND d.escuela_id = p_escuela AND d.familia_id = p_familia;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'SOLICITUD_SIN_DETALLE' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.transicionar_solicitud_deportista(uuid, uuid, uuid, uuid, bigint, jsonb) FROM PUBLIC;
