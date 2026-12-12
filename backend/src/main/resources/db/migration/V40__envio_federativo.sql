-- U22-8: registro del envío asistido de un trámite a la federación. El envío lo hace ADMIN en el formulario externo; acá se
-- guarda qué preparación revisó (huella) y cómo terminó. EN_ENVIO e INCIERTO están abiertos: solo uno por deportista,
-- temporada y trámite, así no se reintenta sin resolver el anterior. CONFIRMADO y ANULADO son terminales. Nada se borra.
-- No guarda datos personales ni documentos. Concesiones del runtime: ops/postgresql/autorizar-runtime-u22-8.sql.

CREATE TABLE gestion_patin.envio_federativo (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id              uuid NOT NULL,
    deportista_id           uuid NOT NULL,
    temporada_id            uuid NOT NULL,
    tramite                 varchar(16) NOT NULL,
    estado                  varchar(12) NOT NULL DEFAULT 'EN_ENVIO',
    huella                  char(64) NOT NULL,
    observacion_inicio      varchar(500),
    observacion_resolucion  varchar(500),
    version                 bigint NOT NULL DEFAULT 0,
    iniciado_por            uuid NOT NULL,
    iniciado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_por         uuid NOT NULL,
    actualizado_en          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_envio_tramite CHECK (tramite IN ('EMPADRONAMIENTO', 'APTO')),
    CONSTRAINT ck_envio_estado CHECK (estado IN ('EN_ENVIO', 'CONFIRMADO', 'INCIERTO', 'ANULADO')),
    CONSTRAINT ck_envio_huella CHECK (huella ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_envio_version CHECK (version >= 0),
    CONSTRAINT ck_envio_observaciones CHECK (
        (observacion_inicio IS NULL OR btrim(observacion_inicio) <> '')
        AND (observacion_resolucion IS NULL OR btrim(observacion_resolucion) <> '')),
    CONSTRAINT fk_envio_deportista
        FOREIGN KEY (deportista_id, escuela_id) REFERENCES gestion_patin.deportista(id, escuela_id),
    CONSTRAINT fk_envio_temporada
        FOREIGN KEY (temporada_id, escuela_id) REFERENCES gestion_patin.temporada(id, escuela_id),
    CONSTRAINT fk_envio_iniciado_por
        FOREIGN KEY (iniciado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT fk_envio_actualizado_por
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id)
);

CREATE UNIQUE INDEX uq_envio_abierto ON gestion_patin.envio_federativo (deportista_id, temporada_id, tramite)
    WHERE estado IN ('EN_ENVIO', 'INCIERTO');
CREATE INDEX ix_envio_tramite ON gestion_patin.envio_federativo (deportista_id, temporada_id, tramite, iniciado_en);

COMMENT ON TABLE gestion_patin.envio_federativo IS
    'Envío asistido de un trámite a la federación (U22-8). Un abierto por deportista, temporada y trámite; los terminales se conservan.';

CREATE FUNCTION gestion_patin.u22_validar_envio_federativo() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'U22_ENVIO_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.actualizado_por IS NULL OR NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'EN_ENVIO' OR NEW.version <> 0 OR NEW.observacion_resolucion IS NOT NULL
           OR NEW.iniciado_por <> NEW.actualizado_por THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.iniciado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.deportista_id <> OLD.deportista_id
       OR NEW.temporada_id <> OLD.temporada_id OR NEW.tramite <> OLD.tramite OR NEW.huella <> OLD.huella
       OR NEW.observacion_inicio IS DISTINCT FROM OLD.observacion_inicio OR NEW.iniciado_por <> OLD.iniciado_por
       OR NEW.iniciado_en <> OLD.iniciado_en THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NOT ((OLD.estado, NEW.estado) IN (
            ('EN_ENVIO', 'CONFIRMADO'), ('EN_ENVIO', 'INCIERTO'), ('EN_ENVIO', 'ANULADO'),
            ('INCIERTO', 'CONFIRMADO'), ('INCIERTO', 'ANULADO'))) THEN
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    -- Anular, o resolver un resultado incierto, exige decir cómo se verificó.
    IF (NEW.estado = 'ANULADO' OR OLD.estado = 'INCIERTO') AND NEW.observacion_resolucion IS NULL THEN
        RAISE EXCEPTION 'U22_OBSERVACION_REQUERIDA' USING ERRCODE = '23514';
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_envio_federativo
    BEFORE INSERT OR UPDATE OR DELETE ON gestion_patin.envio_federativo
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_envio_federativo();
