-- Las rutas familiares mantienen sus funciones y permisos previos. La resolución exige otro login.
REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
    FROM PUBLIC;
DO $$
BEGIN
    IF to_regrole('banfield_runtime') IS NOT NULL THEN
        REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM banfield_runtime;
        REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
            FROM banfield_runtime;
    END IF;
END;
$$;

CREATE FUNCTION gestion_patin.auditar_resolucion_solicitud_admin() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NEW.estado NOT IN ('APROBADA', 'OBSERVADA', 'RECHAZADA') THEN
        RETURN NEW;
    END IF;
    IF session_user <> 'banfield_resolucion_admin' THEN
        RAISE EXCEPTION 'CONEXION_RESOLUCION_NO_AUTORIZADA' USING ERRCODE = '42501';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.estado = NEW.estado THEN
        RETURN NEW;
    END IF;

    INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
    VALUES (NEW.escuela_id, NEW.resuelta_por, 'SOLICITUD_DEPORTISTA_' || NEW.estado,
            'SOLICITUD_FAMILIAR', NEW.id,
            jsonb_strip_nulls(jsonb_build_object('motivoCodigo', NEW.motivo_codigo,
                                                'deportistaId', NEW.resultado_deportista_id)));
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION gestion_patin.auditar_resolucion_solicitud_admin() FROM PUBLIC;

CREATE TRIGGER auditar_resolucion_solicitud_admin
AFTER INSERT OR UPDATE OF estado ON gestion_patin.solicitud_familiar
FOR EACH ROW EXECUTE FUNCTION gestion_patin.auditar_resolucion_solicitud_admin();
