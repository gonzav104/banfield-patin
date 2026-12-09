-- U21-bis/C5-4: resolución administrativa de correcciones de adultos. Aditiva: no modifica datos ni migraciones previas.
-- Solo NOMBRES de los campos aplicados, nunca valores: la auditoría los toma de aquí en la misma transacción.
ALTER TABLE gestion_patin.solicitud_correccion_adulto
    ADD COLUMN campos_aplicados text[],
    ADD CONSTRAINT ck_c5a_campos_aplicados CHECK (campos_aplicados <@ ARRAY['nombre', 'apellido', 'dni']::text[]);

-- Resuelve y aplica en una sola transacción. El servicio configura lock_timeout antes de invocarla.
-- Orden de bloqueo, el de las escrituras de adultos: familia, bloqueo consultivo de la familia, tutor y documentos.
-- La familia se toma FOR NO KEY UPDATE (como C3, C4 y C5-3), que excluye a todo camino que la toma FOR SHARE.
CREATE FUNCTION gestion_patin.c5_resolver_solicitud_adulto_admin(
    p_escuela uuid, p_actor uuid, p_id uuid, p_version bigint, p_version_tutor bigint,
    p_accion text, p_codigo text, p_detalle text
) RETURNS TABLE (codigo text, estado text, version bigint, tutor_id uuid, version_tutor bigint,
                 campos text[], documentos integer)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_s gestion_patin.solicitud_familiar%ROWTYPE;
    v_c gestion_patin.solicitud_correccion_adulto%ROWTYPE;
    v_t gestion_patin.tutor%ROWTYPE;
    v_n gestion_patin.tutor%ROWTYPE;
    v_familia_activa boolean;
BEGIN
    IF session_user <> 'banfield_resolucion_admin' OR NOT EXISTS (
        SELECT 1 FROM gestion_patin.usuario u JOIN gestion_patin.escuela e ON e.id = u.escuela_id
        WHERE u.id = p_actor AND u.escuela_id = p_escuela AND u.activo AND u.rol = 'ADMIN' AND e.activa
    ) THEN
        RAISE insufficient_privilege USING MESSAGE = 'Resolución administrativa no autorizada';
    END IF;
    documentos := 0;

    IF p_version IS NULL OR p_version < 0 OR p_accion IS NULL
        OR p_accion NOT IN ('APROBAR', 'OBSERVAR', 'RECHAZAR')
        OR (p_accion = 'APROBAR' AND (p_version_tutor IS NULL OR p_version_tutor < 0
            OR p_codigo IS NOT NULL OR p_detalle IS NOT NULL))
        OR (p_accion IN ('OBSERVAR', 'RECHAZAR') AND (p_version_tutor IS NOT NULL OR p_codigo IS NULL
            OR p_codigo NOT IN ('DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB')))
        OR (p_accion = 'OBSERVAR' AND (p_detalle IS NULL OR btrim(p_detalle) = '' OR length(p_detalle) > 500))
        OR (p_accion = 'RECHAZAR' AND p_detalle IS NOT NULL)
    THEN
        codigo := 'SOLICITUD_INVALIDA'; RETURN NEXT; RETURN;
    END IF;

    SELECT f.activa INTO v_familia_activa
    FROM gestion_patin.solicitud_familiar s
    JOIN gestion_patin.familia f ON f.id = s.familia_id AND f.escuela_id = s.escuela_id
    WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo = 'CORRECCION_IDENTIDAD_ADULTO'
    FOR NO KEY UPDATE OF f;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;

    SELECT s.* INTO v_s FROM gestion_patin.solicitud_familiar s
    WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo = 'CORRECCION_IDENTIDAD_ADULTO'
    FOR UPDATE;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.version <> p_version THEN codigo := 'EDICION_DESACTUALIZADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.estado <> 'PENDIENTE' THEN codigo := 'ESTADO_INCOMPATIBLE'; RETURN NEXT; RETURN; END IF;

    IF p_accion = 'APROBAR' THEN
        IF NOT v_familia_activa THEN codigo := 'FAMILIA_INACTIVA'; RETURN NEXT; RETURN; END IF;
        SELECT c.* INTO STRICT v_c FROM gestion_patin.solicitud_correccion_adulto c WHERE c.solicitud_id = v_s.id;
        -- El mismo bloqueo consultivo que ReglasAutoservicioTutores (tope y duplicados sin carreras).
        PERFORM pg_advisory_xact_lock(2102, hashtext(v_s.escuela_id::text || '/' || v_s.familia_id::text));
        SELECT t.* INTO STRICT v_t FROM gestion_patin.tutor t
        WHERE t.id = v_c.tutor_id AND t.escuela_id = v_s.escuela_id AND t.familia_id = v_s.familia_id
        FOR NO KEY UPDATE;
        IF v_t.version <> p_version_tutor THEN codigo := 'EDICION_DESACTUALIZADA'; RETURN NEXT; RETURN; END IF;
        -- Activo, verificado y, si tiene cuenta propia, pedido desde ella.
        IF NOT v_t.activo OR v_t.verificacion <> 'VERIFICADO'
            OR (v_t.usuario_id IS NOT NULL AND v_t.usuario_id <> v_s.solicitante_id) THEN
            codigo := 'ADULTO_NO_ELEGIBLE'; RETURN NEXT; RETURN;
        END IF;

        -- Solo lo propuesto.
        v_n := v_t;
        v_n.nombre := coalesce(v_c.nombre, v_t.nombre);
        v_n.apellido := coalesce(v_c.apellido, v_t.apellido);
        v_n.dni := coalesce(v_c.dni, v_t.dni);
        campos := array_remove(ARRAY[
            CASE WHEN v_n.dni IS DISTINCT FROM v_t.dni THEN 'dni' END,
            CASE WHEN v_n.nombre IS DISTINCT FROM v_t.nombre THEN 'nombre' END,
            CASE WHEN v_n.apellido IS DISTINCT FROM v_t.apellido THEN 'apellido' END
        ], NULL);
        version_tutor := v_t.version;

        IF cardinality(campos) > 0 THEN
            -- La regla de ReglasAutoservicioTutores: mismo DNI, o mismo nombre y apellido si falta un DNI, entre los
            -- adultos activos de la propia familia. Otras familias nunca impiden aprobar.
            PERFORM 1 FROM gestion_patin.tutor o
            WHERE o.escuela_id = v_s.escuela_id AND o.familia_id = v_s.familia_id AND o.activo AND o.id <> v_t.id
              AND ((v_n.dni IS NOT NULL AND o.dni = v_n.dni)
                OR ((v_n.dni IS NULL OR o.dni IS NULL)
                  AND lower(btrim(o.nombre)) = lower(btrim(v_n.nombre))
                  AND lower(btrim(o.apellido)) = lower(btrim(v_n.apellido))));
            IF FOUND THEN
                codigo := 'TUTOR_DUPLICADO'; campos := NULL; version_tutor := NULL; RETURN NEXT; RETURN;
            END IF;

            -- Sigue VERIFICADO: la verificación registra quién y cuándo aprobó la corrección.
            UPDATE gestion_patin.tutor t
               SET nombre = v_n.nombre, apellido = v_n.apellido, dni = v_n.dni, verificado_por = p_actor,
                   verificado_en = clock_timestamp(), version = t.version + 1
             WHERE t.id = v_t.id AND t.escuela_id = v_s.escuela_id;
            version_tutor := v_t.version + 1;

            -- El DNI aprobado vuelve a revisión: se bloquean los dos vigentes, sin tocar archivo ni historial.
            PERFORM 1 FROM gestion_patin.documento doc
            WHERE doc.escuela_id = v_s.escuela_id AND doc.tutor_id = v_t.id AND doc.vigente
              AND doc.tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO')
            ORDER BY doc.id FOR UPDATE;
            -- Antes de limpiar la revisión, la auditoría conserva quién y cuándo había aprobado.
            INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
            SELECT v_s.escuela_id, p_actor, 'DOCUMENTO_DNI_DEVUELTO_A_REVISION', 'DOCUMENTO', doc.id,
                   jsonb_build_object('solicitudId', v_s.id, 'revisadoPor', doc.revisado_por,
                                      'revisadoEn', doc.revisado_en)
            FROM gestion_patin.documento doc
            WHERE doc.escuela_id = v_s.escuela_id AND doc.tutor_id = v_t.id AND doc.vigente
              AND doc.tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO') AND doc.estado = 'APROBADO';
            UPDATE gestion_patin.documento doc
               SET estado = 'CARGADO', motivo_observacion = NULL, revisado_por = NULL, revisado_en = NULL,
                   version = doc.version + 1
             WHERE doc.escuela_id = v_s.escuela_id AND doc.tutor_id = v_t.id AND doc.vigente
               AND doc.tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO') AND doc.estado = 'APROBADO';
            GET DIAGNOSTICS documentos = ROW_COUNT;
        END IF;

        -- Antes de cerrar el sobre: el trigger de auditoría lee estos nombres.
        UPDATE gestion_patin.solicitud_correccion_adulto c
           SET campos_aplicados = c5_resolver_solicitud_adulto_admin.campos
         WHERE c.solicitud_id = v_s.id;
        tutor_id := v_t.id;
    END IF;

    estado := CASE p_accion WHEN 'APROBAR' THEN 'APROBADA' WHEN 'OBSERVAR' THEN 'OBSERVADA' ELSE 'RECHAZADA' END;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado = c5_resolver_solicitud_adulto_admin.estado, version = s.version + 1, actualizada_en = clock_timestamp(),
           resuelta_por = p_actor, resuelta_en = clock_timestamp(), motivo_codigo = p_codigo,
           motivo_detalle = btrim(p_detalle)
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.estado = 'PENDIENTE' AND s.version = p_version
     RETURNING s.version INTO version;
    IF NOT FOUND THEN
        RAISE serialization_failure USING MESSAGE = 'La solicitud cambió durante la resolución';
    END IF;
    codigo := 'OK';
    RETURN NEXT;
END;
$$;

-- Conserva las ramas de V27 y agrega la de las correcciones de adultos (sin ella caerían como alta de deportista).
CREATE OR REPLACE FUNCTION gestion_patin.auditar_resolucion_solicitud_admin() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_vigencia uuid;
    v_campos text[];
    v_tutor uuid;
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
    ELSIF NEW.tipo IN ('CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO') THEN
        SELECT c.campos_aplicados INTO v_campos FROM gestion_patin.solicitud_correccion c
        WHERE c.solicitud_id=NEW.id AND c.escuela_id=NEW.escuela_id AND c.familia_id=NEW.familia_id;
        IF (NEW.estado='APROBADA') <> (v_campos IS NOT NULL) THEN
            RAISE check_violation USING MESSAGE = 'Resultado de corrección incompatible';
        END IF;
        INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
        VALUES (NEW.escuela_id, NEW.resuelta_por, 'SOLICITUD_CORRECCION_' || NEW.estado,
                'SOLICITUD_CORRECCION', NEW.id,
                jsonb_strip_nulls(jsonb_build_object('motivoCodigo', NEW.motivo_codigo,
                        'deportistaId', NEW.resultado_deportista_id, 'campos', to_jsonb(v_campos))));
    ELSIF NEW.tipo = 'CORRECCION_IDENTIDAD_ADULTO' THEN
        SELECT c.campos_aplicados, c.tutor_id INTO v_campos, v_tutor FROM gestion_patin.solicitud_correccion_adulto c
        WHERE c.solicitud_id=NEW.id AND c.escuela_id=NEW.escuela_id AND c.familia_id=NEW.familia_id;
        IF (NEW.estado='APROBADA') <> (v_campos IS NOT NULL) THEN
            RAISE check_violation USING MESSAGE = 'Resultado de corrección incompatible';
        END IF;
        INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
        VALUES (NEW.escuela_id, NEW.resuelta_por, 'SOLICITUD_CORRECCION_' || NEW.estado,
                'SOLICITUD_CORRECCION', NEW.id,
                jsonb_strip_nulls(jsonb_build_object('motivoCodigo', NEW.motivo_codigo,
                        'tutorId', CASE WHEN NEW.estado='APROBADA' THEN v_tutor END, 'campos', to_jsonb(v_campos))));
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

REVOKE ALL ON FUNCTION gestion_patin.c5_resolver_solicitud_adulto_admin(uuid, uuid, uuid, bigint, bigint, text, text, text) FROM PUBLIC;
DO $$
DECLARE
    v_rol text;
BEGIN
    FOR v_rol IN SELECT rolname FROM pg_roles WHERE rolname IN ('banfield_runtime', 'banfield_resolucion_admin') LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION gestion_patin.c5_resolver_solicitud_adulto_admin(uuid,uuid,uuid,bigint,bigint,text,text,text) FROM %I', v_rol);
    END LOOP;
END;
$$;
