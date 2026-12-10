-- U22-3: licencias competitivas por deportista y temporada con una sola vigente, historial de dominio y cambio
-- Federativa -> Nacional que conserva la licencia anterior. La tabla licencia existe desde V1 y ningún flujo la escribió.
-- Las concesiones del rol de runtime viven fuera de Flyway: backend/ops/postgresql/autorizar-runtime-u22-3.sql.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gestion_patin.licencia) THEN
        RAISE EXCEPTION 'V32: licencia ya tiene filas; migrarlas requiere un procedimiento propio';
    END IF;
END;
$$;

-- V1 admitía una sola licencia por deportista y temporada; ahora conviven la vigente, una pendiente de reemplazo y las
-- reemplazadas. La unicidad pasa a «una vigente» y «una pendiente de reemplazo» (índices parciales).
ALTER TABLE gestion_patin.licencia DROP CONSTRAINT uq_licencia_deportista_temporada;

-- REGIONAL y PROMOCIONAL siguen en ck_licencia_tipo solo por compatibilidad: el trigger no deja crear licencias de esos
-- tipos. VENCIDA sigue en ck_licencia_estado y ninguna transición la alcanza.
ALTER TABLE gestion_patin.licencia
    ADD COLUMN situacion varchar(25) NOT NULL,
    ADD COLUMN reemplaza_a uuid,
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN actualizado_por uuid,
    ADD CONSTRAINT ck_licencia_situacion CHECK (situacion IN ('VIGENTE', 'PENDIENTE_REEMPLAZO', 'REEMPLAZADA')),
    ADD CONSTRAINT ck_licencia_pendiente_reemplaza CHECK (situacion <> 'PENDIENTE_REEMPLAZO' OR reemplaza_a IS NOT NULL),
    ADD CONSTRAINT ck_licencia_version CHECK (version >= 0),
    ADD CONSTRAINT ck_licencia_observada_con_motivo CHECK (estado <> 'OBSERVADA' OR coalesce(btrim(observaciones), '') <> ''),
    ADD CONSTRAINT fk_licencia_reemplaza_a_misma_escuela
        FOREIGN KEY (reemplaza_a, escuela_id) REFERENCES gestion_patin.licencia(id, escuela_id),
    ADD CONSTRAINT fk_licencia_actualizado_por_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id);

CREATE UNIQUE INDEX uq_licencia_vigente
    ON gestion_patin.licencia (deportista_id, temporada_id) WHERE situacion = 'VIGENTE';
CREATE UNIQUE INDEX uq_licencia_pendiente_reemplazo
    ON gestion_patin.licencia (deportista_id, temporada_id) WHERE situacion = 'PENDIENTE_REEMPLAZO';
CREATE UNIQUE INDEX uq_licencia_reemplaza_a
    ON gestion_patin.licencia (reemplaza_a) WHERE reemplaza_a IS NOT NULL;
CREATE INDEX ix_licencia_deportista_temporada
    ON gestion_patin.licencia (deportista_id, temporada_id);

COMMENT ON COLUMN gestion_patin.licencia.situacion IS
    'VIGENTE (una por deportista y temporada), PENDIENTE_REEMPLAZO (cambio Federativa -> Nacional en curso) o REEMPLAZADA.';
COMMENT ON COLUMN gestion_patin.licencia.reemplaza_a IS 'Licencia vigente que esta reemplaza al hacerse efectivo el cambio.';
COMMENT ON COLUMN gestion_patin.licencia.observaciones IS
    'Observación de la última transición (obligatoria en OBSERVADA). El historial conserva la de cada transición.';

CREATE TABLE gestion_patin.licencia_historial (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    secuencia           bigint GENERATED ALWAYS AS IDENTITY,
    escuela_id          uuid NOT NULL,
    licencia_id         uuid NOT NULL,
    estado_anterior     varchar(25),
    estado_nuevo        varchar(25) NOT NULL,
    situacion_anterior  varchar(25),
    situacion_nueva     varchar(25) NOT NULL,
    actor_id            uuid NOT NULL,
    observacion         varchar(500),
    ocurrido_en         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_licencia_historial_licencia_misma_escuela
        FOREIGN KEY (licencia_id, escuela_id) REFERENCES gestion_patin.licencia(id, escuela_id),
    CONSTRAINT fk_licencia_historial_actor_misma_escuela
        FOREIGN KEY (actor_id, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT uq_licencia_historial_secuencia UNIQUE (secuencia)
);

CREATE INDEX ix_licencia_historial_licencia ON gestion_patin.licencia_historial (licencia_id, secuencia);

-- Segunda línea de defensa del servicio: actor ADMIN activo de la escuela, altas válidas, identidad inmutable, CAS de
-- versión, transiciones de estado permitidas y el cambio Federativa -> Nacional en dos pasos dentro de una transacción
-- (la vigente pasa a REEMPLAZADA y después la nueva, ya APROBADA, pasa a VIGENTE).
CREATE FUNCTION gestion_patin.u22_validar_licencia() RETURNS trigger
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
        IF NEW.estado <> 'PENDIENTE' OR NEW.version <> 0 OR NEW.tipo IS NULL OR NEW.tipo NOT IN ('FEDERATIVA', 'NACIONAL')
           OR NEW.numero IS NOT NULL OR NEW.documento_solicitud_id IS NOT NULL
           OR NEW.fecha_solicitud IS NOT NULL OR NEW.fecha_aprobacion IS NOT NULL
           OR NEW.situacion NOT IN ('VIGENTE', 'PENDIENTE_REEMPLAZO') THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        -- Una segunda vigente la rechaza el índice único uq_licencia_vigente (no este trigger, que en una carrera no ve la fila
        -- sin confirmar de la otra transacción): así ON CONFLICT DO NOTHING resuelve la carrera sin error. Toda temporada con
        -- alguna licencia tiene siempre exactamente una vigente (trigger diferido), así que el índice basta.
        IF NEW.situacion = 'VIGENTE' AND NEW.reemplaza_a IS NOT NULL THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        IF NEW.situacion = 'PENDIENTE_REEMPLAZO' AND (NEW.tipo <> 'NACIONAL' OR NOT EXISTS (
                SELECT 1 FROM gestion_patin.licencia l
                WHERE l.id = NEW.reemplaza_a AND l.escuela_id = NEW.escuela_id AND l.deportista_id = NEW.deportista_id
                  AND l.temporada_id = NEW.temporada_id AND l.situacion = 'VIGENTE' AND l.tipo = 'FEDERATIVA')) THEN
            RAISE EXCEPTION 'U22_CAMBIO_NO_PERMITIDO' USING ERRCODE = '23514';
        END IF;
        NEW.creado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.deportista_id <> OLD.deportista_id
       OR NEW.temporada_id <> OLD.temporada_id OR NEW.tipo IS DISTINCT FROM OLD.tipo
       OR NEW.reemplaza_a IS DISTINCT FROM OLD.reemplaza_a OR NEW.creado_en <> OLD.creado_en
       OR NEW.numero IS DISTINCT FROM OLD.numero OR NEW.documento_solicitud_id IS DISTINCT FROM OLD.documento_solicitud_id THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF (NEW.estado <> OLD.estado) = (NEW.situacion <> OLD.situacion) THEN
        -- Cada escritura cambia el estado o la situación, nunca ambos ni ninguno.
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NEW.estado <> OLD.estado THEN
        IF OLD.situacion = 'REEMPLAZADA' OR NOT ((OLD.estado, NEW.estado) IN (
                ('PENDIENTE', 'SOLICITADA'),
                ('SOLICITADA', 'APROBADA'),
                ('SOLICITADA', 'OBSERVADA'),
                ('OBSERVADA', 'SOLICITADA'))) THEN
            RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.fecha_solicitud := CASE WHEN NEW.estado = 'SOLICITADA' THEN current_date ELSE OLD.fecha_solicitud END;
        NEW.fecha_aprobacion := CASE WHEN NEW.estado = 'APROBADA' THEN current_date ELSE OLD.fecha_aprobacion END;
    ELSE
        IF OLD.situacion = 'VIGENTE' AND NEW.situacion = 'REEMPLAZADA' THEN
            IF NOT EXISTS (
                    SELECT 1 FROM gestion_patin.licencia l
                    WHERE l.reemplaza_a = OLD.id AND l.situacion = 'PENDIENTE_REEMPLAZO' AND l.estado = 'APROBADA') THEN
                RAISE EXCEPTION 'U22_REEMPLAZO_PREMATURO' USING ERRCODE = '23514';
            END IF;
        ELSIF OLD.situacion = 'PENDIENTE_REEMPLAZO' AND NEW.situacion = 'VIGENTE' THEN
            IF OLD.estado <> 'APROBADA' OR NOT EXISTS (
                    SELECT 1 FROM gestion_patin.licencia l
                    WHERE l.id = OLD.reemplaza_a AND l.situacion = 'REEMPLAZADA') THEN
                RAISE EXCEPTION 'U22_REEMPLAZO_PREMATURO' USING ERRCODE = '23514';
            END IF;
        ELSE
            RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

-- Al confirmar la transacción, una licencia reemplazada siempre deja otra vigente: el cambio no puede quedar a medias.
CREATE FUNCTION gestion_patin.u22_exigir_licencia_vigente() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.licencia l
            WHERE l.deportista_id = NEW.deportista_id AND l.temporada_id = NEW.temporada_id AND l.situacion = 'VIGENTE'
              AND l.reemplaza_a = NEW.id) THEN
        RAISE EXCEPTION 'U22_SIN_LICENCIA_VIGENTE' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END;
$$;

CREATE FUNCTION gestion_patin.u22_registrar_historial_licencia() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    INSERT INTO gestion_patin.licencia_historial
        (escuela_id, licencia_id, estado_anterior, estado_nuevo, situacion_anterior, situacion_nueva, actor_id, observacion,
         ocurrido_en)
    -- Un cambio de situación (reemplazo) no lleva observación: la que conserva la licencia es la de su último cambio de estado.
    VALUES (NEW.escuela_id, NEW.id, CASE WHEN TG_OP = 'UPDATE' THEN OLD.estado END, NEW.estado,
            CASE WHEN TG_OP = 'UPDATE' THEN OLD.situacion END, NEW.situacion, NEW.actualizado_por,
            CASE WHEN TG_OP = 'UPDATE' AND NEW.situacion <> OLD.situacion THEN NULL ELSE NEW.observaciones END,
            NEW.actualizado_en);
    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_licencia_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_licencia();

CREATE CONSTRAINT TRIGGER trg_licencia_reemplazo_completo
    AFTER UPDATE ON gestion_patin.licencia
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW WHEN (NEW.situacion = 'REEMPLAZADA' AND OLD.situacion <> 'REEMPLAZADA')
    EXECUTE FUNCTION gestion_patin.u22_exigir_licencia_vigente();

CREATE TRIGGER trg_licencia_historial
    AFTER INSERT OR UPDATE ON gestion_patin.licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_registrar_historial_licencia();

CREATE TRIGGER trg_licencia_sin_borrado
    BEFORE DELETE ON gestion_patin.licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_licencia_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.licencia
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_licencia_historial_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.licencia_historial
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

CREATE TRIGGER trg_licencia_historial_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.licencia_historial
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

-- El trámite federativo solo se abre con una licencia competitiva vigente (Federativa o Nacional). No exige pago ni
-- aprobación federativa de la licencia: eso lo pide el checklist para presentar (U22-2), sin ciclo entre licencia, pago y
-- empadronamiento. Mismo cuerpo que V31 más esa condición en el alta.
CREATE OR REPLACE FUNCTION gestion_patin.u22_validar_empadronamiento() RETURNS trigger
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
        IF NOT EXISTS (
                SELECT 1 FROM gestion_patin.licencia l
                WHERE l.escuela_id = NEW.escuela_id AND l.deportista_id = NEW.deportista_id
                  AND l.temporada_id = NEW.temporada_id AND l.situacion = 'VIGENTE'
                  AND l.tipo IN ('FEDERATIVA', 'NACIONAL')) THEN
            RAISE EXCEPTION 'U22_LICENCIA_REQUERIDA' USING ERRCODE = '23514';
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
    NEW.fecha_presentacion := CASE WHEN NEW.estado = 'PRESENTADO' THEN now() ELSE OLD.fecha_presentacion END;
    NEW.fecha_confirmacion := CASE WHEN NEW.estado = 'EMPADRONADO' THEN now() ELSE OLD.fecha_confirmacion END;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

REVOKE ALL ON gestion_patin.licencia_historial FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_licencia() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_exigir_licencia_vigente() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_registrar_historial_licencia() FROM PUBLIC;
