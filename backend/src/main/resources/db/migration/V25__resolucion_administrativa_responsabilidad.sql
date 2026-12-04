-- C4 T2: resultado privado y resolución sin permisos de tabla para los logins de aplicación.
ALTER TABLE gestion_patin.solicitud_responsabilidad
    ADD CONSTRAINT uq_c4_resultado_par UNIQUE (solicitud_id, escuela_id, familia_id, tutor_id, deportista_id);
ALTER TABLE gestion_patin.tutor_deportista
    ADD CONSTRAINT uq_td_resultado_par UNIQUE (id, escuela_id, familia_id, tutor_id, deportista_id);

CREATE TABLE gestion_patin.solicitud_responsabilidad_resultado (
    solicitud_id uuid PRIMARY KEY,
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    tutor_id uuid NOT NULL,
    deportista_id uuid NOT NULL,
    vigencia_id uuid NOT NULL UNIQUE,
    CONSTRAINT fk_c4r_solicitud FOREIGN KEY (solicitud_id, escuela_id, familia_id, tutor_id, deportista_id)
        REFERENCES gestion_patin.solicitud_responsabilidad (solicitud_id, escuela_id, familia_id, tutor_id, deportista_id),
    CONSTRAINT fk_c4r_vigencia FOREIGN KEY (vigencia_id, escuela_id, familia_id, tutor_id, deportista_id)
        REFERENCES gestion_patin.tutor_deportista (id, escuela_id, familia_id, tutor_id, deportista_id)
);

CREATE FUNCTION gestion_patin.c4_consultar_solicitud_admin(p_escuela uuid, p_actor uuid, p_id uuid)
RETURNS TABLE (id uuid, familia_id uuid, familia_nombre text, tipo text, estado text, version bigint,
               creada_en timestamptz, actualizada_en timestamptz, solicitante_id uuid, tutor_id uuid,
               deportista_id uuid, tipo_declarado text, elegible boolean, motivo_codigo text,
               motivo_detalle text, vigencia_id uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF session_user <> 'banfield_resolucion_admin' OR NOT EXISTS (
        SELECT 1 FROM gestion_patin.usuario u JOIN gestion_patin.escuela e ON e.id=u.escuela_id
        WHERE u.id=p_actor AND u.escuela_id=p_escuela AND u.activo AND u.rol='ADMIN' AND e.activa
    ) THEN
        RAISE insufficient_privilege USING MESSAGE = 'Consulta administrativa no autorizada';
    END IF;
    RETURN QUERY
        SELECT s.id, s.familia_id, f.nombre_referencia::text, s.tipo::text, s.estado::text, s.version,
               s.creada_en, s.actualizada_en, s.solicitante_id, r.tutor_id, r.deportista_id, r.tipo_declarado::text,
               f.activa AND gestion_patin.c4_referencias_elegibles(s.escuela_id, s.familia_id, r.tutor_id, r.deportista_id),
               s.motivo_codigo::text, s.motivo_detalle::text, rs.vigencia_id
        FROM gestion_patin.solicitud_familiar s
        JOIN gestion_patin.familia f ON f.id=s.familia_id AND f.escuela_id=s.escuela_id
        JOIN gestion_patin.solicitud_responsabilidad r ON r.solicitud_id=s.id
        LEFT JOIN gestion_patin.solicitud_responsabilidad_resultado rs ON rs.solicitud_id=s.id
        WHERE s.id=p_id AND s.escuela_id=p_escuela AND s.tipo='RESPONSABILIDAD';
END;
$$;

CREATE FUNCTION gestion_patin.c4_resolver_solicitud_admin(
    p_escuela uuid, p_actor uuid, p_id uuid, p_version bigint, p_accion text, p_codigo text, p_detalle text
) RETURNS TABLE (codigo text, estado text, version bigint, vigencia_id uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_s gestion_patin.solicitud_familiar%ROWTYPE;
    v_r gestion_patin.solicitud_responsabilidad%ROWTYPE;
    v_familia_activa boolean;
    v_creada boolean;
BEGIN
    IF session_user <> 'banfield_resolucion_admin' OR NOT EXISTS (
        SELECT 1 FROM gestion_patin.usuario u JOIN gestion_patin.escuela e ON e.id=u.escuela_id
        WHERE u.id=p_actor AND u.escuela_id=p_escuela AND u.activo AND u.rol='ADMIN' AND e.activa
    ) THEN
        RAISE insufficient_privilege USING MESSAGE = 'Resolución administrativa no autorizada';
    END IF;

    IF p_version IS NULL OR p_version < 0 OR p_accion IS NULL
        OR p_accion NOT IN ('CONFIRMAR', 'OBSERVAR', 'RECHAZAR')
        OR (p_accion='CONFIRMAR' AND (p_codigo IS NOT NULL OR p_detalle IS NOT NULL))
        OR (p_accion IN ('OBSERVAR', 'RECHAZAR') AND
            (p_codigo IS NULL OR p_codigo NOT IN ('DATOS_INCOMPLETOS','NO_PUDIMOS_VERIFICAR','CONTACTE_AL_CLUB')))
        OR (p_accion='OBSERVAR' AND (p_detalle IS NULL OR btrim(p_detalle)='' OR length(p_detalle)>500))
        OR (p_accion='RECHAZAR' AND p_detalle IS NOT NULL)
    THEN
        codigo := 'SOLICITUD_INVALIDA'; RETURN NEXT; RETURN;
    END IF;

    SELECT f.activa INTO v_familia_activa
    FROM gestion_patin.solicitud_familiar s
    JOIN gestion_patin.familia f ON f.id=s.familia_id AND f.escuela_id=s.escuela_id
    WHERE s.id=p_id AND s.escuela_id=p_escuela AND s.tipo='RESPONSABILIDAD'
    FOR NO KEY UPDATE OF f;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;

    SELECT s.* INTO v_s FROM gestion_patin.solicitud_familiar s
    WHERE s.id=p_id AND s.escuela_id=p_escuela AND s.tipo='RESPONSABILIDAD' FOR UPDATE;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.version<>p_version THEN codigo := 'EDICION_DESACTUALIZADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.estado<>'PENDIENTE' THEN codigo := 'ESTADO_INCOMPATIBLE'; RETURN NEXT; RETURN; END IF;

    IF p_accion='CONFIRMAR' THEN
        SELECT r.* INTO STRICT v_r FROM gestion_patin.solicitud_responsabilidad r WHERE r.solicitud_id=v_s.id;

        -- El alta directa y la revocación pueden tomar el deportista antes de necesitar la familia.
        -- No esperar ese bloqueo mientras esta transacción tiene la familia.
        PERFORM 1 FROM gestion_patin.deportista d
        WHERE d.id=v_r.deportista_id AND d.escuela_id=v_s.escuela_id FOR UPDATE NOWAIT;
        PERFORM 1 FROM gestion_patin.tutor t
        WHERE t.id=v_r.tutor_id AND t.escuela_id=v_s.escuela_id AND t.familia_id=v_s.familia_id FOR SHARE;
        PERFORM 1 FROM gestion_patin.familia_deportista fd
        WHERE fd.escuela_id=v_s.escuela_id AND fd.familia_id=v_s.familia_id AND fd.deportista_id=v_r.deportista_id FOR SHARE;

        IF NOT v_familia_activa OR NOT gestion_patin.c4_referencias_elegibles(
            v_s.escuela_id, v_s.familia_id, v_r.tutor_id, v_r.deportista_id) THEN
            codigo := 'RESPONSABILIDAD_NO_ELEGIBLE'; RETURN NEXT; RETURN;
        END IF;
        BEGIN
            SELECT alta.vigencia_id, alta.creada INTO STRICT vigencia_id, v_creada
            FROM gestion_patin.crear_vigencia_tutor(
                p_escuela, p_actor, v_r.deportista_id, v_r.tutor_id, v_r.tipo_declarado, gen_random_uuid(),
                encode(sha256(convert_to('C4:' || p_id::text, 'UTF8')), 'hex')) alta;
        EXCEPTION
            WHEN SQLSTATE 'BP413' THEN
                codigo := 'RESPONSABILIDAD_YA_VIGENTE'; RETURN NEXT; RETURN;
            WHEN SQLSTATE 'BP404' OR SQLSTATE 'BP412' THEN
                codigo := 'RESPONSABILIDAD_NO_ELEGIBLE'; RETURN NEXT; RETURN;
        END;
        IF NOT v_creada THEN
            -- Nunca asociar una vigencia de otra operación, incluso ante una colisión de clave.
            RAISE serialization_failure USING MESSAGE = 'La operación no creó una vigencia';
        END IF;
        INSERT INTO gestion_patin.solicitud_responsabilidad_resultado
            (solicitud_id, escuela_id, familia_id, tutor_id, deportista_id, vigencia_id)
        VALUES (p_id, p_escuela, v_s.familia_id, v_r.tutor_id, v_r.deportista_id, vigencia_id);
    END IF;

    estado := CASE p_accion WHEN 'CONFIRMAR' THEN 'APROBADA' WHEN 'OBSERVAR' THEN 'OBSERVADA' ELSE 'RECHAZADA' END;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado=c4_resolver_solicitud_admin.estado, version=s.version+1, actualizada_en=clock_timestamp(),
           resuelta_por=p_actor, resuelta_en=clock_timestamp(), motivo_codigo=p_codigo,
           motivo_detalle=btrim(p_detalle), resultado_deportista_id=v_r.deportista_id
     WHERE s.id=p_id AND s.escuela_id=p_escuela AND s.tipo='RESPONSABILIDAD'
       AND s.estado='PENDIENTE' AND s.version=p_version
     RETURNING s.version INTO version;
    IF NOT FOUND THEN
        RAISE serialization_failure USING MESSAGE = 'La solicitud cambió durante la resolución';
    END IF;
    codigo := 'OK';
    RETURN NEXT;
END;
$$;

-- Conserva el login, payload y condiciones de V23.4 para C3; C4 registra su resultado por separado.
CREATE OR REPLACE FUNCTION gestion_patin.auditar_resolucion_solicitud_admin() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_vigencia uuid;
BEGIN
    IF NEW.estado NOT IN ('APROBADA', 'OBSERVADA', 'RECHAZADA') THEN RETURN NEW; END IF;
    IF session_user <> 'banfield_resolucion_admin' THEN
        RAISE EXCEPTION 'CONEXION_RESOLUCION_NO_AUTORIZADA' USING ERRCODE = '42501';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.estado = NEW.estado THEN RETURN NEW; END IF;
    IF NEW.tipo = 'RESPONSABILIDAD' THEN
        SELECT rs.vigencia_id INTO v_vigencia
        FROM gestion_patin.solicitud_responsabilidad_resultado rs
        WHERE rs.solicitud_id=NEW.id AND rs.escuela_id=NEW.escuela_id AND rs.familia_id=NEW.familia_id
          AND rs.deportista_id=NEW.resultado_deportista_id;
        IF (NEW.estado='APROBADA') <> (v_vigencia IS NOT NULL) THEN
            RAISE check_violation USING MESSAGE = 'Resultado de responsabilidad incompatible';
        END IF;
        INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
        VALUES (NEW.escuela_id, NEW.resuelta_por, 'SOLICITUD_RESPONSABILIDAD_' || NEW.estado,
                'SOLICITUD_FAMILIAR', NEW.id,
                jsonb_strip_nulls(jsonb_build_object('motivoCodigo', NEW.motivo_codigo, 'vigenciaId', v_vigencia)));
    ELSE
        INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
        VALUES (NEW.escuela_id, NEW.resuelta_por, 'SOLICITUD_DEPORTISTA_' || NEW.estado,
                'SOLICITUD_FAMILIAR', NEW.id,
                jsonb_strip_nulls(jsonb_build_object('motivoCodigo', NEW.motivo_codigo,
                                                    'deportistaId', NEW.resultado_deportista_id)));
    END IF;
    RETURN NEW;
END;
$$;

REVOKE ALL ON gestion_patin.solicitud_responsabilidad_resultado FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_consultar_solicitud_admin(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_resolver_solicitud_admin(uuid, uuid, uuid, bigint, text, text, text) FROM PUBLIC;
DO $$
DECLARE
    v_rol text;
BEGIN
    FOR v_rol IN SELECT rolname FROM pg_roles WHERE rolname IN ('banfield_runtime', 'banfield_resolucion_admin') LOOP
        EXECUTE format('REVOKE ALL ON gestion_patin.solicitud_responsabilidad_resultado FROM %I', v_rol);
        EXECUTE format('REVOKE ALL ON FUNCTION gestion_patin.c4_consultar_solicitud_admin(uuid,uuid,uuid) FROM %I', v_rol);
        EXECUTE format('REVOKE ALL ON FUNCTION gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text) FROM %I', v_rol);
    END LOOP;
END;
$$;
