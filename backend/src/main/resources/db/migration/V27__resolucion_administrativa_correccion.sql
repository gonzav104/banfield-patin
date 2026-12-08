-- U21-bis/C5-3: resolución administrativa de correcciones. Aditiva: no modifica datos ni migraciones previas.
-- Solo NOMBRES de los campos aplicados, nunca valores: la auditoría los toma de aquí en la misma transacción.
ALTER TABLE gestion_patin.solicitud_correccion
    ADD COLUMN campos_aplicados text[],
    ADD CONSTRAINT ck_c5_campos_aplicados CHECK (campos_aplicados <@ ARRAY['nombre', 'apellido', 'dni', 'cuil',
        'fechaNacimiento', 'domicilio', 'otrosDatosDomicilio', 'localidad', 'partido', 'codigoPostal',
        'telefonoContacto']::text[]);

-- Resuelve y aplica en una sola transacción. El servicio configura lock_timeout antes de invocarla.
-- Orden de bloqueo: familia (como C3 y C4), solicitud, deportista (sin esperar, como C4), vínculo y documentos.
CREATE FUNCTION gestion_patin.c5_resolver_solicitud_admin(
    p_escuela uuid, p_actor uuid, p_id uuid, p_version bigint, p_version_deportista bigint,
    p_accion text, p_codigo text, p_detalle text
) RETURNS TABLE (codigo text, estado text, version bigint, deportista_id uuid, version_deportista bigint,
                 campos text[], documentos integer)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_s gestion_patin.solicitud_familiar%ROWTYPE;
    v_c gestion_patin.solicitud_correccion%ROWTYPE;
    v_d gestion_patin.deportista%ROWTYPE;
    v_n gestion_patin.deportista%ROWTYPE;
    v_titular_activo boolean;
    v_familia_activa boolean;
    v_restriccion text;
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
        OR (p_accion = 'APROBAR' AND (p_version_deportista IS NULL OR p_version_deportista < 0
            OR p_codigo IS NOT NULL OR p_detalle IS NOT NULL))
        OR (p_accion IN ('OBSERVAR', 'RECHAZAR') AND (p_version_deportista IS NOT NULL OR p_codigo IS NULL
            OR p_codigo NOT IN ('DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB')))
        OR (p_accion = 'OBSERVAR' AND (p_detalle IS NULL OR btrim(p_detalle) = '' OR length(p_detalle) > 500))
        OR (p_accion = 'RECHAZAR' AND p_detalle IS NOT NULL)
    THEN
        codigo := 'SOLICITUD_INVALIDA'; RETURN NEXT; RETURN;
    END IF;

    SELECT f.activa INTO v_familia_activa
    FROM gestion_patin.solicitud_familiar s
    JOIN gestion_patin.familia f ON f.id = s.familia_id AND f.escuela_id = s.escuela_id
    WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo IN ('CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO')
    FOR NO KEY UPDATE OF f;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;

    SELECT s.* INTO v_s FROM gestion_patin.solicitud_familiar s
    WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.tipo IN ('CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO')
    FOR UPDATE;
    IF NOT FOUND THEN codigo := 'SOLICITUD_NO_ENCONTRADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.version <> p_version THEN codigo := 'EDICION_DESACTUALIZADA'; RETURN NEXT; RETURN; END IF;
    IF v_s.estado <> 'PENDIENTE' THEN codigo := 'ESTADO_INCOMPATIBLE'; RETURN NEXT; RETURN; END IF;

    IF p_accion = 'APROBAR' THEN
        -- Como C4: una familia inactiva no recibe aprobaciones; observar y rechazar siguen disponibles.
        IF NOT v_familia_activa THEN codigo := 'FAMILIA_INACTIVA'; RETURN NEXT; RETURN; END IF;
        SELECT c.* INTO STRICT v_c FROM gestion_patin.solicitud_correccion c WHERE c.solicitud_id = v_s.id;
        -- La vinculación y la revocación toman primero el deportista: no esperarlo mientras se tiene la familia.
        SELECT d.* INTO STRICT v_d FROM gestion_patin.deportista d
        WHERE d.id = v_c.deportista_id AND d.escuela_id = v_s.escuela_id FOR UPDATE NOWAIT;
        IF v_d.version <> p_version_deportista THEN codigo := 'EDICION_DESACTUALIZADA'; RETURN NEXT; RETURN; END IF;
        PERFORM 1 FROM gestion_patin.familia_deportista fd
        WHERE fd.escuela_id = v_s.escuela_id AND fd.familia_id = v_s.familia_id AND fd.deportista_id = v_d.id
          AND fd.estado = 'ACTIVO'
        FOR SHARE;
        IF NOT FOUND THEN codigo := 'VINCULO_NO_ACTIVO'; RETURN NEXT; RETURN; END IF;

        v_n := v_d;
        IF v_s.tipo = 'CORRECCION_IDENTIDAD' THEN
            -- Solo lo propuesto.
            v_n.nombre := coalesce(v_c.nombre, v_d.nombre);
            v_n.apellido := coalesce(v_c.apellido, v_d.apellido);
            v_n.dni := coalesce(v_c.dni, v_d.dni);
            v_n.cuil := coalesce(v_c.cuil, v_d.cuil);
            v_n.fecha_nacimiento := coalesce(v_c.fecha_nacimiento, v_d.fecha_nacimiento);

            SELECT o.activo INTO v_titular_activo FROM gestion_patin.deportista o
            WHERE o.escuela_id = v_s.escuela_id AND o.id <> v_d.id AND o.dni = v_c.dni;
            IF FOUND THEN
                codigo := CASE WHEN v_titular_activo THEN 'DNI_DUPLICADO' ELSE 'DNI_RESERVADO_POR_INACTIVO' END;
                RETURN NEXT; RETURN;
            END IF;
            PERFORM 1 FROM gestion_patin.deportista o
            WHERE o.escuela_id = v_s.escuela_id AND o.id <> v_d.id AND o.cuil = v_c.cuil;
            IF FOUND THEN codigo := 'CUIL_DUPLICADO'; RETURN NEXT; RETURN; END IF;
        ELSE
            -- Reemplazo completo de los seis: vacío es sin dato.
            v_n.domicilio := v_c.domicilio;
            v_n.otros_datos_domicilio := v_c.otros_datos_domicilio;
            v_n.localidad := v_c.localidad;
            v_n.partido := v_c.partido;
            v_n.codigo_postal := v_c.codigo_postal;
            v_n.telefono_contacto := v_c.telefono_contacto;
        END IF;

        campos := array_remove(ARRAY[
            CASE WHEN v_n.dni IS DISTINCT FROM v_d.dni THEN 'dni' END,
            CASE WHEN v_n.nombre IS DISTINCT FROM v_d.nombre THEN 'nombre' END,
            CASE WHEN v_n.apellido IS DISTINCT FROM v_d.apellido THEN 'apellido' END,
            CASE WHEN v_n.cuil IS DISTINCT FROM v_d.cuil THEN 'cuil' END,
            CASE WHEN v_n.fecha_nacimiento IS DISTINCT FROM v_d.fecha_nacimiento THEN 'fechaNacimiento' END,
            CASE WHEN v_n.domicilio IS DISTINCT FROM v_d.domicilio THEN 'domicilio' END,
            CASE WHEN v_n.otros_datos_domicilio IS DISTINCT FROM v_d.otros_datos_domicilio THEN 'otrosDatosDomicilio' END,
            CASE WHEN v_n.localidad IS DISTINCT FROM v_d.localidad THEN 'localidad' END,
            CASE WHEN v_n.partido IS DISTINCT FROM v_d.partido THEN 'partido' END,
            CASE WHEN v_n.codigo_postal IS DISTINCT FROM v_d.codigo_postal THEN 'codigoPostal' END,
            CASE WHEN v_n.telefono_contacto IS DISTINCT FROM v_d.telefono_contacto THEN 'telefonoContacto' END
        ], NULL);
        version_deportista := v_d.version;

        IF cardinality(campos) > 0 THEN
            BEGIN
                UPDATE gestion_patin.deportista d
                   SET nombre = v_n.nombre, apellido = v_n.apellido, dni = v_n.dni, cuil = v_n.cuil,
                       fecha_nacimiento = v_n.fecha_nacimiento, domicilio = v_n.domicilio,
                       otros_datos_domicilio = v_n.otros_datos_domicilio, localidad = v_n.localidad,
                       partido = v_n.partido, codigo_postal = v_n.codigo_postal,
                       telefono_contacto = v_n.telefono_contacto, version = d.version + 1
                 WHERE d.id = v_d.id AND d.escuela_id = v_s.escuela_id;
            EXCEPTION WHEN unique_violation THEN
                -- Un alta o edición concurrente ganó la carrera a la comprobación previa; nada quedó escrito.
                GET STACKED DIAGNOSTICS v_restriccion = CONSTRAINT_NAME;
                IF v_restriccion = 'uq_deportista_dni_escuela' THEN codigo := 'DNI_DUPLICADO';
                ELSIF v_restriccion = 'uq_deportista_cuil_escuela' THEN codigo := 'CUIL_DUPLICADO';
                ELSE RAISE;
                END IF;
                campos := NULL; version_deportista := NULL; RETURN NEXT; RETURN;
            END;
            version_deportista := v_d.version + 1;

            IF v_s.tipo = 'CORRECCION_IDENTIDAD' THEN
                -- El DNI aprobado vuelve a revisión: se bloquean los dos vigentes, sin tocar archivo ni historial.
                PERFORM 1 FROM gestion_patin.documento doc
                WHERE doc.escuela_id = v_s.escuela_id AND doc.deportista_id = v_d.id AND doc.vigente
                  AND doc.tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO')
                ORDER BY doc.id FOR UPDATE;
                -- Antes de limpiar la revisión, la auditoría conserva quién y cuándo había aprobado.
                INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
                SELECT v_s.escuela_id, p_actor, 'DOCUMENTO_DNI_DEVUELTO_A_REVISION', 'DOCUMENTO', doc.id,
                       jsonb_build_object('solicitudId', v_s.id, 'revisadoPor', doc.revisado_por,
                                          'revisadoEn', doc.revisado_en)
                FROM gestion_patin.documento doc
                WHERE doc.escuela_id = v_s.escuela_id AND doc.deportista_id = v_d.id AND doc.vigente
                  AND doc.tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO') AND doc.estado = 'APROBADO';
                UPDATE gestion_patin.documento doc
                   SET estado = 'CARGADO', motivo_observacion = NULL, revisado_por = NULL, revisado_en = NULL,
                       version = doc.version + 1
                 WHERE doc.escuela_id = v_s.escuela_id AND doc.deportista_id = v_d.id AND doc.vigente
                   AND doc.tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO') AND doc.estado = 'APROBADO';
                GET DIAGNOSTICS documentos = ROW_COUNT;
            END IF;
        END IF;

        -- Antes de cerrar el sobre: el trigger de auditoría lee estos nombres.
        UPDATE gestion_patin.solicitud_correccion c SET campos_aplicados = c5_resolver_solicitud_admin.campos
        WHERE c.solicitud_id = v_s.id;
        deportista_id := v_d.id;
    END IF;

    estado := CASE p_accion WHEN 'APROBAR' THEN 'APROBADA' WHEN 'OBSERVAR' THEN 'OBSERVADA' ELSE 'RECHAZADA' END;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado = c5_resolver_solicitud_admin.estado, version = s.version + 1, actualizada_en = clock_timestamp(),
           resuelta_por = p_actor, resuelta_en = clock_timestamp(), motivo_codigo = p_codigo,
           motivo_detalle = btrim(p_detalle), resultado_deportista_id = c5_resolver_solicitud_admin.deportista_id
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.estado = 'PENDIENTE' AND s.version = p_version
     RETURNING s.version INTO version;
    IF NOT FOUND THEN
        RAISE serialization_failure USING MESSAGE = 'La solicitud cambió durante la resolución';
    END IF;
    codigo := 'OK';
    RETURN NEXT;
END;
$$;

-- Conserva las ramas de C3 y C4 de V25 y agrega la de las correcciones.
CREATE OR REPLACE FUNCTION gestion_patin.auditar_resolucion_solicitud_admin() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_vigencia uuid;
    v_campos text[];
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

REVOKE ALL ON FUNCTION gestion_patin.c5_resolver_solicitud_admin(uuid, uuid, uuid, bigint, bigint, text, text, text) FROM PUBLIC;
DO $$
DECLARE
    v_rol text;
BEGIN
    FOR v_rol IN SELECT rolname FROM pg_roles WHERE rolname IN ('banfield_runtime', 'banfield_resolucion_admin') LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION gestion_patin.c5_resolver_solicitud_admin(uuid,uuid,uuid,bigint,bigint,text,text,text) FROM %I', v_rol);
    END LOOP;
END;
$$;
