-- U22-4: preparación y presentación federativa del apto físico (formulario AG_AptosFisicos2026) sobre la tabla apto_fisico de V1,
-- que ningún flujo escribió hasta ahora. La aprobación médica sigue en el documento APTO_FISICO (U21); esta tabla registra solo la
-- presentación ante la federación: PENDIENTE -> LISTO_PARA_PRESENTAR -> PRESENTADO (terminal), con vuelta de listo a pendiente.
-- Exige empadronamiento EMPADRONADO, deportista activo y un apto vigente, aprobado y no vencido de esa temporada. Al preparar se
-- guarda una foto de los datos del apto presentado; la presentación conserva ese documento y esa foto aunque luego venza o cambie.
-- Las concesiones del runtime viven fuera de Flyway: backend/ops/postgresql/autorizar-runtime-u22-4.sql.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gestion_patin.apto_fisico) THEN
        RAISE EXCEPTION 'V38: apto_fisico ya tiene filas; migrarlas requiere un procedimiento propio';
    END IF;
END;
$$;

ALTER TABLE gestion_patin.apto_fisico
    -- Los estados médicos de V1 viven en el documento; esta tabla solo admite los de la presentación.
    DROP CONSTRAINT ck_apto_estado,
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN actualizado_por uuid,
    -- Versión del documento preparado: una corrección en el mismo documento (U21) la incrementa y obliga a prepararlo de nuevo.
    ADD COLUMN documento_version bigint,
    ADD CONSTRAINT fk_apto_actualizado_por_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    ADD CONSTRAINT ck_apto_version CHECK (version >= 0),
    ADD CONSTRAINT ck_apto_estado_presentacion CHECK (estado IN ('PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO')),
    -- Listo o presentado siempre tiene su documento y la foto de sus datos; pendiente no tiene ninguno.
    ADD CONSTRAINT ck_apto_documento_segun_estado CHECK (
        (estado = 'PENDIENTE' AND documento_id IS NULL AND documento_version IS NULL AND fecha_emision IS NULL
            AND medico_nombre IS NULL AND medico_matricula IS NULL)
        OR (estado <> 'PENDIENTE' AND documento_id IS NOT NULL AND documento_version IS NOT NULL
            AND fecha_emision IS NOT NULL AND medico_nombre IS NOT NULL AND medico_matricula IS NOT NULL)),
    ADD CONSTRAINT ck_apto_presentado_con_fecha CHECK (
        (estado = 'PRESENTADO') = (fecha_presentacion IS NOT NULL AND presentado_por IS NOT NULL));

COMMENT ON TABLE gestion_patin.apto_fisico IS
    'Presentación federativa del apto (U22-4). La aprobación médica es el documento APTO_FISICO; esta fila no la reemplaza.';
COMMENT ON COLUMN gestion_patin.apto_fisico.documento_id IS
    'Documento APTO_FISICO preparado (fijado al marcar listo); la presentación lo conserva aunque luego venza o se reemplace.';

CREATE TABLE gestion_patin.apto_fisico_historial (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    secuencia           bigint GENERATED ALWAYS AS IDENTITY,
    escuela_id          uuid NOT NULL,
    apto_fisico_id      uuid NOT NULL,
    estado_anterior     varchar(30),
    estado_nuevo        varchar(30) NOT NULL,
    documento_id        uuid,
    actor_id            uuid NOT NULL,
    observacion         varchar(500),
    ocurrido_en         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_apto_historial_estados CHECK (
        (estado_anterior IS NULL OR estado_anterior IN ('PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO'))
        AND estado_nuevo IN ('PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO')),
    CONSTRAINT fk_apto_historial_apto_misma_escuela
        FOREIGN KEY (apto_fisico_id, escuela_id) REFERENCES gestion_patin.apto_fisico(id, escuela_id),
    CONSTRAINT fk_apto_historial_documento_misma_escuela
        FOREIGN KEY (documento_id, escuela_id) REFERENCES gestion_patin.documento(id, escuela_id),
    CONSTRAINT fk_apto_historial_actor_misma_escuela
        FOREIGN KEY (actor_id, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT uq_apto_historial_secuencia UNIQUE (secuencia)
);

CREATE INDEX ix_apto_historial_apto ON gestion_patin.apto_fisico_historial (apto_fisico_id, secuencia);

-- Condiciones de la presentación, comunes a la apertura, a marcar listo y a presentar: deportista activo y EMPADRONADO en la
-- temporada. Con documento: APTO_FISICO vigente y APROBADO del mismo deportista y temporada, no vencido (vigencia calendario del año
-- de la temporada, en la zona de la escuela, como ReglaVigenciaApto).
CREATE FUNCTION gestion_patin.u22_exigir_condiciones_apto(p_escuela uuid, p_deportista uuid, p_temporada uuid,
                                                          p_documento uuid) RETURNS void
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM gestion_patin.deportista d
                   WHERE d.id = p_deportista AND d.escuela_id = p_escuela AND d.activo) THEN
        RAISE EXCEPTION 'U22_APTO_DEPORTISTA_INACTIVO' USING ERRCODE = '23514';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM gestion_patin.empadronamiento e
                   WHERE e.escuela_id = p_escuela AND e.deportista_id = p_deportista AND e.temporada_id = p_temporada
                     AND e.estado = 'EMPADRONADO') THEN
        RAISE EXCEPTION 'U22_APTO_SIN_EMPADRONAMIENTO' USING ERRCODE = '23514';
    END IF;
    IF p_documento IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM gestion_patin.documento doc
            JOIN gestion_patin.temporada t ON t.id = doc.temporada_id AND t.escuela_id = doc.escuela_id
            WHERE doc.id = p_documento AND doc.escuela_id = p_escuela AND doc.deportista_id = p_deportista
              AND doc.temporada_id = p_temporada AND doc.tipo = 'APTO_FISICO' AND doc.vigente AND doc.estado = 'APROBADO'
              AND (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date <= make_date(t.anio, 12, 31)) THEN
        RAISE EXCEPTION 'U22_APTO_NO_VIGENTE_APROBADO' USING ERRCODE = '23514';
    END IF;
END;
$$;

-- Segunda línea de defensa del servicio: actor ADMIN activo de la escuela, alta en PENDIENTE, transiciones permitidas, CAS de
-- versión, identidad inmutable, condiciones al abrir, preparar y presentar, y la foto del apto fijada por la base.
CREATE FUNCTION gestion_patin.u22_validar_apto_presentacion() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_doc record;
BEGIN
    IF NEW.actualizado_por IS NULL OR NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'PENDIENTE' OR NEW.version <> 0 OR NEW.documento_id IS NOT NULL
           OR NEW.documento_version IS NOT NULL OR NEW.fecha_emision IS NOT NULL
           OR NEW.medico_nombre IS NOT NULL OR NEW.medico_matricula IS NOT NULL OR NEW.fecha_presentacion IS NOT NULL
           OR NEW.presentado_por IS NOT NULL THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        PERFORM gestion_patin.u22_exigir_condiciones_apto(NEW.escuela_id, NEW.deportista_id, NEW.temporada_id, NULL);
        NEW.creado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.deportista_id <> OLD.deportista_id
       OR NEW.temporada_id <> OLD.temporada_id OR NEW.creado_en <> OLD.creado_en THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NOT ((OLD.estado, NEW.estado) IN (
            ('PENDIENTE', 'LISTO_PARA_PRESENTAR'),
            ('LISTO_PARA_PRESENTAR', 'PENDIENTE'),
            ('LISTO_PARA_PRESENTAR', 'PRESENTADO'))) THEN
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NEW.estado = 'PENDIENTE' THEN
        NEW.documento_id := NULL;
        NEW.documento_version := NULL;
        NEW.fecha_emision := NULL;
        NEW.medico_nombre := NULL;
        NEW.medico_matricula := NULL;
    ELSIF NEW.estado = 'LISTO_PARA_PRESENTAR' THEN
        IF NEW.documento_id IS NULL THEN
            RAISE EXCEPTION 'U22_APTO_NO_VIGENTE_APROBADO' USING ERRCODE = '23514';
        END IF;
        PERFORM gestion_patin.u22_exigir_condiciones_apto(NEW.escuela_id, NEW.deportista_id, NEW.temporada_id,
                                                          NEW.documento_id);
        SELECT doc.version, doc.fecha_emision, doc.medico_nombre, doc.medico_matricula INTO v_doc
        FROM gestion_patin.documento doc WHERE doc.id = NEW.documento_id;
        NEW.documento_version := v_doc.version;
        NEW.fecha_emision := v_doc.fecha_emision;
        NEW.medico_nombre := v_doc.medico_nombre;
        NEW.medico_matricula := v_doc.medico_matricula;
    ELSE
        -- Se presenta exactamente lo preparado: el mismo documento en la misma versión (sin correcciones posteriores),
        -- todavía vigente y aprobado, con la misma foto.
        IF NEW.documento_id IS DISTINCT FROM OLD.documento_id THEN
            RAISE EXCEPTION 'U22_APTO_DISTINTO_DEL_PREPARADO' USING ERRCODE = '23514';
        END IF;
        PERFORM gestion_patin.u22_exigir_condiciones_apto(NEW.escuela_id, NEW.deportista_id, NEW.temporada_id,
                                                          NEW.documento_id);
        IF NOT EXISTS (SELECT 1 FROM gestion_patin.documento doc
                       WHERE doc.id = OLD.documento_id AND doc.version = OLD.documento_version) THEN
            RAISE EXCEPTION 'U22_APTO_DISTINTO_DEL_PREPARADO' USING ERRCODE = '23514';
        END IF;
        NEW.documento_version := OLD.documento_version;
        NEW.fecha_emision := OLD.fecha_emision;
        NEW.medico_nombre := OLD.medico_nombre;
        NEW.medico_matricula := OLD.medico_matricula;
    END IF;
    NEW.fecha_presentacion := CASE WHEN NEW.estado = 'PRESENTADO' THEN now() END;
    NEW.presentado_por := CASE WHEN NEW.estado = 'PRESENTADO' THEN NEW.actualizado_por END;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

-- Historial en la misma transacción; SECURITY DEFINER para que el runtime no tenga INSERT sobre él.
CREATE FUNCTION gestion_patin.u22_registrar_historial_apto() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    INSERT INTO gestion_patin.apto_fisico_historial
        (escuela_id, apto_fisico_id, estado_anterior, estado_nuevo, documento_id, actor_id, observacion, ocurrido_en)
    VALUES (NEW.escuela_id, NEW.id, CASE WHEN TG_OP = 'UPDATE' THEN OLD.estado END, NEW.estado, NEW.documento_id,
            NEW.actualizado_por, NEW.observaciones, NEW.actualizado_en);
    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_apto_presentacion_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.apto_fisico
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_apto_presentacion();

CREATE TRIGGER trg_apto_presentacion_historial
    AFTER INSERT OR UPDATE ON gestion_patin.apto_fisico
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_registrar_historial_apto();

-- Ni la presentación ni su historial se borran (reutiliza la función de V31).
CREATE TRIGGER trg_apto_sin_borrado
    BEFORE DELETE ON gestion_patin.apto_fisico
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_apto_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.apto_fisico
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_apto_historial_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.apto_fisico_historial
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_apto_historial_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.apto_fisico_historial
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

REVOKE ALL ON gestion_patin.apto_fisico_historial FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_exigir_condiciones_apto(uuid, uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_apto_presentacion() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_registrar_historial_apto() FROM PUBLIC;
