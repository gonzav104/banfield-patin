-- U22-1: empadronamiento federativo por deportista y temporada con historial de dominio (D4, O4-A).
-- La tabla empadronamiento existe desde V1 y ningún flujo la escribió hasta ahora. Las concesiones del rol de runtime
-- viven fuera de Flyway: backend/ops/postgresql/autorizar-runtime-u22-1.sql.

-- Ningún flujo escribió empadronamiento antes de V31: si hubiera filas, no tendrían historial inicial ni actor.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gestion_patin.empadronamiento) THEN
        RAISE EXCEPTION 'V31: empadronamiento ya tiene filas; migrarlas requiere un procedimiento propio';
    END IF;
END;
$$;

ALTER TABLE gestion_patin.empadronamiento
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN actualizado_por uuid,
    ADD CONSTRAINT fk_empadronamiento_actualizado_por_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    ADD CONSTRAINT ck_empadronamiento_version CHECK (version >= 0),
    ADD CONSTRAINT ck_empadronamiento_observado_con_motivo CHECK (estado <> 'OBSERVADO' OR coalesce(btrim(observaciones), '') <> '');

COMMENT ON COLUMN gestion_patin.empadronamiento.observaciones IS
    'Observación de la última transición (obligatoria en OBSERVADO). El historial conserva la de cada transición.';
COMMENT ON COLUMN gestion_patin.empadronamiento.actualizado_por IS
    'ADMIN que ejecutó la última transición; el trigger lo copia al historial.';

CREATE TABLE gestion_patin.empadronamiento_historial (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    secuencia           bigint GENERATED ALWAYS AS IDENTITY,
    escuela_id          uuid NOT NULL,
    empadronamiento_id  uuid NOT NULL,
    estado_anterior     varchar(30),
    estado_nuevo        varchar(30) NOT NULL,
    actor_id            uuid NOT NULL,
    observacion         varchar(500),
    ocurrido_en         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_empadronamiento_historial_estados CHECK (
        (estado_anterior IS NULL OR estado_anterior IN
            ('PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'EMPADRONADO', 'OBSERVADO'))
        AND estado_nuevo IN ('PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'EMPADRONADO', 'OBSERVADO')),
    CONSTRAINT fk_empadronamiento_historial_tramite_misma_escuela
        FOREIGN KEY (empadronamiento_id, escuela_id) REFERENCES gestion_patin.empadronamiento(id, escuela_id),
    CONSTRAINT fk_empadronamiento_historial_actor_misma_escuela
        FOREIGN KEY (actor_id, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT uq_empadronamiento_historial_secuencia UNIQUE (secuencia)
);

CREATE INDEX ix_empadronamiento_historial_tramite
    ON gestion_patin.empadronamiento_historial (empadronamiento_id, secuencia);

-- Valida cada escritura del trámite: alta en PENDIENTE, transiciones permitidas, CAS de versión, actor ADMIN activo de la
-- escuela e identidad inmutable. Es la segunda línea de defensa del servicio, no la única regla.
CREATE FUNCTION gestion_patin.u22_validar_empadronamiento() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NEW.actualizado_por IS NULL OR NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'PENDIENTE' OR NEW.version <> 0
           OR NEW.fecha_presentacion IS NOT NULL OR NEW.fecha_confirmacion IS NOT NULL THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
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
            ('LISTO_PARA_PRESENTAR', 'PRESENTADO'),
            ('PRESENTADO', 'EMPADRONADO'),
            ('PRESENTADO', 'OBSERVADO'),
            ('OBSERVADO', 'PENDIENTE'))) THEN
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    -- Las fechas las fija la base: la presentación al presentar, la confirmación al empadronar; las demás se conservan.
    NEW.fecha_presentacion := CASE WHEN NEW.estado = 'PRESENTADO' THEN now() ELSE OLD.fecha_presentacion END;
    NEW.fecha_confirmacion := CASE WHEN NEW.estado = 'EMPADRONADO' THEN now() ELSE OLD.fecha_confirmacion END;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

-- Escribe el historial en la misma transacción que el cambio: ninguna transición queda sin su fila. SECURITY DEFINER para
-- que el rol de runtime no necesite (ni tenga) INSERT sobre el historial.
CREATE FUNCTION gestion_patin.u22_registrar_historial_empadronamiento() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    INSERT INTO gestion_patin.empadronamiento_historial
        (escuela_id, empadronamiento_id, estado_anterior, estado_nuevo, actor_id, observacion, ocurrido_en)
    VALUES (NEW.escuela_id, NEW.id, CASE WHEN TG_OP = 'UPDATE' THEN OLD.estado END, NEW.estado, NEW.actualizado_por,
            NEW.observaciones, NEW.actualizado_en);
    RETURN NULL;
END;
$$;

CREATE FUNCTION gestion_patin.u22_rechazar_borrado_federativo() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    RAISE EXCEPTION 'U22_HISTORIAL_INMUTABLE: % no admite %', TG_TABLE_NAME, TG_OP USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER trg_empadronamiento_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.empadronamiento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_empadronamiento();

CREATE TRIGGER trg_empadronamiento_historial
    AFTER INSERT OR UPDATE ON gestion_patin.empadronamiento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_registrar_historial_empadronamiento();

CREATE TRIGGER trg_empadronamiento_sin_borrado
    BEFORE DELETE ON gestion_patin.empadronamiento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_empadronamiento_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.empadronamiento
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_empadronamiento_historial_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.empadronamiento_historial
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_empadronamiento_historial_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.empadronamiento_historial
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

REVOKE ALL ON gestion_patin.empadronamiento_historial FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_empadronamiento() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_registrar_historial_empadronamiento() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_rechazar_borrado_federativo() FROM PUBLIC;
