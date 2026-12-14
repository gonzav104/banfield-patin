-- F6: competencias e inscripciones con concurrencia optimista, historial de dominio y guardas para toda la fase 6.
-- Las tablas existen desde V1 y ningún flujo las escribió hasta ahora. Las concesiones del rol de runtime viven fuera de
-- Flyway: backend/ops/postgresql/autorizar-runtime-f6.sql.

-- Ningún flujo escribió competencias antes de V41: si hubiera filas, no tendrían historial inicial ni actor.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gestion_patin.competencia) OR EXISTS (SELECT 1 FROM gestion_patin.inscripcion_competencia) THEN
        RAISE EXCEPTION 'V41: competencia o inscripcion_competencia ya tienen filas; migrarlas requiere un procedimiento propio';
    END IF;
END;
$$;

-- V1 comparaba fecha_limite_confirmacion::date, que depende de la zona horaria de la sesión: un límite la noche del día de
-- la carrera se rechazaba en UTC. La fecha del límite se compara siempre en la zona de la escuela (R11).
ALTER TABLE gestion_patin.competencia
    DROP CONSTRAINT ck_competencia_limite,
    ADD CONSTRAINT ck_competencia_limite
        CHECK ((fecha_limite_confirmacion AT TIME ZONE 'America/Argentina/Buenos_Aires')::date <= fecha),
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN actualizado_por uuid NOT NULL,
    ADD COLUMN publicada_en timestamptz,
    ADD COLUMN motivo_cancelacion varchar(500),
    ADD COLUMN motivo_cambio varchar(500),
    ADD CONSTRAINT fk_competencia_actualizado_por_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    ADD CONSTRAINT ck_competencia_version CHECK (version >= 0),
    ADD CONSTRAINT ck_competencia_publicacion CHECK (
        (estado <> 'BORRADOR' OR publicada_en IS NULL)
        AND (estado NOT IN ('ABIERTA', 'CERRADA', 'FINALIZADA') OR publicada_en IS NOT NULL)),
    ADD CONSTRAINT ck_competencia_cancelacion_motivo CHECK (
        (estado = 'CANCELADA' AND coalesce(btrim(motivo_cancelacion), '') <> '')
        OR (estado <> 'CANCELADA' AND motivo_cancelacion IS NULL));

COMMENT ON COLUMN gestion_patin.competencia.motivo_cambio IS
    'Motivo opcional de la última escritura; el historial conserva el de cada una.';

ALTER TABLE gestion_patin.inscripcion_competencia
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN actualizado_por uuid NOT NULL,
    ADD COLUMN desconvocado_en timestamptz,
    ADD COLUMN motivo_desconvocatoria varchar(500),
    ADD CONSTRAINT fk_inscripcion_actualizado_por_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    ADD CONSTRAINT ck_inscripcion_version CHECK (version >= 0),
    ADD CONSTRAINT ck_inscripcion_motivo_desconvocatoria
        CHECK (motivo_desconvocatoria IS NULL OR desconvocado_en IS NOT NULL),
    ADD CONSTRAINT ck_inscripcion_respuesta CHECK (
        (estado = 'SIN_RESPONDER') = (respondido_por IS NULL) AND (estado = 'SIN_RESPONDER') = (fecha_respuesta IS NULL));

COMMENT ON COLUMN gestion_patin.inscripcion_competencia.desconvocado_en IS
    'Marca de desconvocatoria: la fila y su respuesta se conservan; convocados son las filas sin marca.';

CREATE TABLE gestion_patin.competencia_historial (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    secuencia       bigint GENERATED ALWAYS AS IDENTITY,
    escuela_id      uuid NOT NULL,
    competencia_id  uuid NOT NULL,
    campo           varchar(40) NOT NULL,
    valor_anterior  text,
    valor_nuevo     text,
    actor_id        uuid NOT NULL,
    motivo          varchar(500),
    version         bigint NOT NULL,
    ocurrido_en     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_competencia_historial_competencia_misma_escuela
        FOREIGN KEY (competencia_id, escuela_id) REFERENCES gestion_patin.competencia(id, escuela_id),
    CONSTRAINT fk_competencia_historial_actor_misma_escuela
        FOREIGN KEY (actor_id, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT uq_competencia_historial_secuencia UNIQUE (secuencia)
);

CREATE INDEX ix_competencia_historial_competencia
    ON gestion_patin.competencia_historial (competencia_id, secuencia);

CREATE TABLE gestion_patin.inscripcion_competencia_historial (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    secuencia        bigint GENERATED ALWAYS AS IDENTITY,
    escuela_id       uuid NOT NULL,
    inscripcion_id   uuid NOT NULL,
    competencia_id   uuid NOT NULL,
    tipo             varchar(20) NOT NULL,
    estado_anterior  varchar(20),
    estado_nuevo     varchar(20) NOT NULL,
    actor_id         uuid NOT NULL,
    observacion      varchar(500),
    ocurrido_en      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_inscripcion_historial_tipo
        CHECK (tipo IN ('CONVOCADA', 'DESCONVOCADA', 'RECONVOCADA', 'RESPUESTA')),
    CONSTRAINT fk_inscripcion_historial_inscripcion_misma_escuela
        FOREIGN KEY (inscripcion_id, escuela_id) REFERENCES gestion_patin.inscripcion_competencia(id, escuela_id),
    CONSTRAINT fk_inscripcion_historial_competencia_misma_escuela
        FOREIGN KEY (competencia_id, escuela_id) REFERENCES gestion_patin.competencia(id, escuela_id),
    CONSTRAINT fk_inscripcion_historial_actor_misma_escuela
        FOREIGN KEY (actor_id, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT uq_inscripcion_historial_secuencia UNIQUE (secuencia)
);

CREATE INDEX ix_inscripcion_historial_inscripcion
    ON gestion_patin.inscripcion_competencia_historial (inscripcion_id, secuencia);
CREATE INDEX ix_inscripcion_historial_competencia
    ON gestion_patin.inscripcion_competencia_historial (competencia_id, secuencia);

-- Segunda línea de defensa del servicio: actor ADMIN activo de la escuela, alta en BORRADOR, identidad inmutable, CAS de
-- versión, transiciones permitidas (nunca junto a un cambio de datos), publicación con convocados y campos editables según
-- el estado (R6, R5-bis).
CREATE FUNCTION gestion_patin.f6_validar_competencia() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'F6_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'BORRADOR' OR NEW.version <> 0 OR NEW.publicada_en IS NOT NULL
           OR NEW.creado_por <> NEW.actualizado_por THEN
            RAISE EXCEPTION 'F6_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.creado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.creado_por <> OLD.creado_por
       OR NEW.creado_en <> OLD.creado_en THEN
        RAISE EXCEPTION 'F6_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'F6_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NEW.estado <> OLD.estado THEN
        IF NOT ((OLD.estado, NEW.estado) IN (
                ('BORRADOR', 'ABIERTA'), ('ABIERTA', 'CERRADA'), ('CERRADA', 'FINALIZADA'),
                ('BORRADOR', 'CANCELADA'), ('ABIERTA', 'CANCELADA'), ('CERRADA', 'CANCELADA')))
           OR (NEW.temporada_id, NEW.nombre, NEW.tipo, NEW.lugar, NEW.fecha, NEW.fecha_limite_confirmacion, NEW.descripcion)
              IS DISTINCT FROM
              (OLD.temporada_id, OLD.nombre, OLD.tipo, OLD.lugar, OLD.fecha, OLD.fecha_limite_confirmacion, OLD.descripcion) THEN
            RAISE EXCEPTION 'F6_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
        -- S2. El UPDATE ya bloqueó la competencia: las inscripciones concurrentes esperan (la toman FOR SHARE).
        IF NEW.estado = 'ABIERTA' AND NOT EXISTS (
                SELECT 1 FROM gestion_patin.inscripcion_competencia i
                WHERE i.competencia_id = NEW.id AND i.desconvocado_en IS NULL) THEN
            RAISE EXCEPTION 'F6_SIN_CONVOCADOS' USING ERRCODE = '23514';
        END IF;
        NEW.publicada_en := CASE WHEN NEW.estado = 'ABIERTA' THEN now() ELSE OLD.publicada_en END;
    ELSE
        IF OLD.estado NOT IN ('BORRADOR', 'ABIERTA')
           OR (OLD.estado = 'ABIERTA' AND (NEW.tipo <> OLD.tipo OR NEW.temporada_id <> OLD.temporada_id))
           OR (NEW.temporada_id <> OLD.temporada_id AND EXISTS (
                SELECT 1 FROM gestion_patin.inscripcion_competencia i
                WHERE i.competencia_id = OLD.id AND i.desconvocado_en IS NULL)) THEN
            RAISE EXCEPTION 'F6_CAMPO_NO_EDITABLE' USING ERRCODE = '23514';
        END IF;
        NEW.publicada_en := OLD.publicada_en;
    END IF;
    -- El motivo pertenece a una sola escritura: uno que no cambió no se arrastra al historial de la siguiente.
    IF TG_OP = 'UPDATE' AND NEW.motivo_cambio IS NOT DISTINCT FROM OLD.motivo_cambio THEN
        NEW.motivo_cambio := NULL;
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

-- Historial en la misma transacción que el cambio, una fila por campo modificado. SECURITY DEFINER para que el rol de
-- runtime no necesite (ni tenga) INSERT sobre el historial. Los formatos no dependen de la sesión.
CREATE FUNCTION gestion_patin.f6_registrar_historial_competencia() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    formato constant text := 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"';
BEGIN
    IF TG_OP = 'INSERT' THEN
        INSERT INTO gestion_patin.competencia_historial
            (escuela_id, competencia_id, campo, valor_nuevo, actor_id, version, ocurrido_en)
        VALUES (NEW.escuela_id, NEW.id, 'estado', NEW.estado, NEW.actualizado_por, NEW.version, NEW.actualizado_en);
        RETURN NULL;
    END IF;
    INSERT INTO gestion_patin.competencia_historial
        (escuela_id, competencia_id, campo, valor_anterior, valor_nuevo, actor_id, motivo, version, ocurrido_en)
    SELECT NEW.escuela_id, NEW.id, c.campo, c.anterior, c.nuevo, NEW.actualizado_por,
           CASE WHEN c.campo = 'estado' AND NEW.estado = 'CANCELADA' THEN NEW.motivo_cancelacion ELSE NEW.motivo_cambio END,
           NEW.version, NEW.actualizado_en
    FROM (VALUES
            (1, 'estado', OLD.estado::text, NEW.estado::text),
            (2, 'temporada_id', OLD.temporada_id::text, NEW.temporada_id::text),
            (3, 'nombre', OLD.nombre::text, NEW.nombre::text),
            (4, 'tipo', OLD.tipo::text, NEW.tipo::text),
            (5, 'lugar', OLD.lugar::text, NEW.lugar::text),
            (6, 'fecha', to_char(OLD.fecha, 'YYYY-MM-DD'), to_char(NEW.fecha, 'YYYY-MM-DD')),
            (7, 'fecha_limite_confirmacion', to_char(OLD.fecha_limite_confirmacion AT TIME ZONE 'UTC', formato),
                to_char(NEW.fecha_limite_confirmacion AT TIME ZONE 'UTC', formato)),
            (8, 'descripcion', OLD.descripcion, NEW.descripcion)
        ) AS c(orden, campo, anterior, nuevo)
    WHERE c.anterior IS DISTINCT FROM c.nuevo
    ORDER BY c.orden;
    RETURN NULL;
END;
$$;

-- Segunda línea de defensa de las inscripciones. Toma la competencia FOR SHARE: un cierre o cancelación concurrente y una
-- escritura del listado se serializan, así que CERRADA conserva su listado definitivo (R5-bis). Cada escritura es una sola
-- cosa: desconvocar (conserva la respuesta, R3), volver a convocar o responder (S4: la familia dentro del plazo; ADMIN
-- siempre con observación, mientras la competencia esté ABIERTA). La pertenencia del deportista a la familia la valida el
-- servicio.
CREATE FUNCTION gestion_patin.f6_validar_inscripcion() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    estado_competencia text;
    limite timestamptz;
    rol_actor text;
BEGIN
    IF TG_OP = 'UPDATE' AND (NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id
            OR NEW.competencia_id <> OLD.competencia_id OR NEW.deportista_id <> OLD.deportista_id
            OR NEW.creado_en <> OLD.creado_en) THEN
        RAISE EXCEPTION 'F6_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    SELECT c.estado, c.fecha_limite_confirmacion INTO estado_competencia, limite
    FROM gestion_patin.competencia c
    WHERE c.id = NEW.competencia_id AND c.escuela_id = NEW.escuela_id
    FOR SHARE;
    IF estado_competencia NOT IN ('BORRADOR', 'ABIERTA') THEN
        RAISE EXCEPTION 'F6_LISTADO_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    SELECT u.rol INTO rol_actor FROM gestion_patin.usuario u
    WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.activo;

    IF TG_OP = 'INSERT' THEN
        IF rol_actor IS DISTINCT FROM 'ADMIN' THEN
            RAISE EXCEPTION 'F6_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado <> 'SIN_RESPONDER' OR NEW.version <> 0 OR NEW.desconvocado_en IS NOT NULL
           OR NEW.respondido_por IS NOT NULL OR NEW.fecha_respuesta IS NOT NULL OR NEW.observaciones IS NOT NULL THEN
            RAISE EXCEPTION 'F6_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.convocado_en := now();
        NEW.creado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;

    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'F6_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF (OLD.desconvocado_en IS NULL) <> (NEW.desconvocado_en IS NULL) THEN
        -- Desconvocar o volver a convocar: la respuesta no cambia.
        IF rol_actor IS DISTINCT FROM 'ADMIN' THEN
            RAISE EXCEPTION 'F6_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado <> OLD.estado OR NEW.observaciones IS DISTINCT FROM OLD.observaciones THEN
            RAISE EXCEPTION 'F6_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
        IF NEW.desconvocado_en IS NULL THEN
            NEW.motivo_desconvocatoria := NULL;
            NEW.convocado_en := now();
        ELSE
            IF estado_competencia = 'ABIERTA' AND coalesce(btrim(NEW.motivo_desconvocatoria), '') = '' THEN
                RAISE EXCEPTION 'F6_MOTIVO_REQUERIDO' USING ERRCODE = '23514';
            END IF;
            NEW.desconvocado_en := now();
            NEW.convocado_en := OLD.convocado_en;
        END IF;
        NEW.respondido_por := OLD.respondido_por;
        NEW.fecha_respuesta := OLD.fecha_respuesta;
    ELSE
        IF OLD.desconvocado_en IS NOT NULL OR estado_competencia <> 'ABIERTA' OR NEW.estado = 'SIN_RESPONDER'
           OR NEW.motivo_desconvocatoria IS NOT NULL THEN
            RAISE EXCEPTION 'F6_RESPUESTA_NO_PERMITIDA' USING ERRCODE = '23514';
        END IF;
        IF rol_actor = 'ADMIN' THEN
            -- Cada respuesta de ADMIN trae su propia observación; la anterior no cuenta.
            IF coalesce(btrim(NEW.observaciones), '') = '' OR NEW.observaciones IS NOT DISTINCT FROM OLD.observaciones THEN
                RAISE EXCEPTION 'F6_OBSERVACION_REQUERIDA' USING ERRCODE = '23514';
            END IF;
        ELSIF rol_actor = 'FAMILIA' THEN
            -- La hora real de la escritura: una transacción abierta antes del límite no lo estira.
            IF clock_timestamp() > limite THEN
                RAISE EXCEPTION 'F6_FUERA_DE_PLAZO' USING ERRCODE = '23514';
            END IF;
            -- Las observaciones son de ADMIN: la respuesta de la familia no las conserva ni las firma.
            NEW.observaciones := NULL;
        ELSE
            RAISE EXCEPTION 'F6_ACTOR_NO_PERMITIDO' USING ERRCODE = '23514';
        END IF;
        NEW.convocado_en := OLD.convocado_en;
        NEW.respondido_por := NEW.actualizado_por;
        NEW.fecha_respuesta := now();
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

CREATE FUNCTION gestion_patin.f6_registrar_historial_inscripcion() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    tipo_evento text := 'CONVOCADA';
    anterior text;
    nota text;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        anterior := OLD.estado;
        IF OLD.desconvocado_en IS NULL AND NEW.desconvocado_en IS NOT NULL THEN
            tipo_evento := 'DESCONVOCADA';
            nota := NEW.motivo_desconvocatoria;
        ELSIF OLD.desconvocado_en IS NOT NULL AND NEW.desconvocado_en IS NULL THEN
            tipo_evento := 'RECONVOCADA';
        ELSE
            tipo_evento := 'RESPUESTA';
            nota := NEW.observaciones;
        END IF;
    END IF;
    INSERT INTO gestion_patin.inscripcion_competencia_historial
        (escuela_id, inscripcion_id, competencia_id, tipo, estado_anterior, estado_nuevo, actor_id, observacion, ocurrido_en)
    VALUES (NEW.escuela_id, NEW.id, NEW.competencia_id, tipo_evento, anterior, NEW.estado, NEW.actualizado_por, nota,
            NEW.actualizado_en);
    RETURN NULL;
END;
$$;

CREATE FUNCTION gestion_patin.f6_rechazar_borrado() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    RAISE EXCEPTION 'F6_HISTORIAL_INMUTABLE: % no admite %', TG_TABLE_NAME, TG_OP USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER trg_competencia_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_validar_competencia();
CREATE TRIGGER trg_competencia_historial
    AFTER INSERT OR UPDATE ON gestion_patin.competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_registrar_historial_competencia();
CREATE TRIGGER trg_competencia_sin_borrado
    BEFORE DELETE ON gestion_patin.competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();
CREATE TRIGGER trg_competencia_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.competencia
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();

CREATE TRIGGER trg_inscripcion_competencia_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.inscripcion_competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_validar_inscripcion();
CREATE TRIGGER trg_inscripcion_competencia_historial
    AFTER INSERT OR UPDATE ON gestion_patin.inscripcion_competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_registrar_historial_inscripcion();
CREATE TRIGGER trg_inscripcion_competencia_sin_borrado
    BEFORE DELETE ON gestion_patin.inscripcion_competencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();
CREATE TRIGGER trg_inscripcion_competencia_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.inscripcion_competencia
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();

CREATE TRIGGER trg_competencia_historial_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.competencia_historial
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();
CREATE TRIGGER trg_competencia_historial_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.competencia_historial
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();
CREATE TRIGGER trg_inscripcion_historial_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.inscripcion_competencia_historial
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();
CREATE TRIGGER trg_inscripcion_historial_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.inscripcion_competencia_historial
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.f6_rechazar_borrado();

REVOKE ALL ON gestion_patin.competencia_historial, gestion_patin.inscripcion_competencia_historial FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.f6_validar_competencia() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.f6_registrar_historial_competencia() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.f6_validar_inscripcion() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.f6_registrar_historial_inscripcion() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.f6_rechazar_borrado() FROM PUBLIC;
