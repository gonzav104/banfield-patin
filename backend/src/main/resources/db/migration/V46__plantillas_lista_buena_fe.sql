-- U10-BIS B2: plantillas oficiales de la lista de buena fe, por escuela, temporada y tipo de competencia. El archivo queda en el
-- almacenamiento privado; aquí van la referencia, la huella, el mapa de celdas y quién la cargó. Cada carga es una revisión nueva y nada se
-- modifica ni se borra: la plantilla vigente surge del último evento de activación o retiro.
CREATE TABLE gestion_patin.lista_plantilla (
    id              uuid PRIMARY KEY,
    escuela_id      uuid NOT NULL,
    temporada_id    uuid NOT NULL,
    tipo            varchar(20) NOT NULL,
    revision        integer NOT NULL,
    storage_bucket  varchar(63) NOT NULL,
    objeto_id       uuid NOT NULL,
    tamanio_bytes   bigint NOT NULL,
    sha256          varchar(64) NOT NULL,
    mapa            jsonb NOT NULL,
    avisos          jsonb NOT NULL,
    creado_por      uuid NOT NULL,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_lista_plantilla_revision UNIQUE (escuela_id, temporada_id, tipo, revision),
    CONSTRAINT uq_lista_plantilla_contenido UNIQUE (escuela_id, temporada_id, tipo, sha256),
    CONSTRAINT uq_lista_plantilla_objeto UNIQUE (objeto_id),
    -- Para que un evento no pueda apuntar a una plantilla de otra escuela, temporada o tipo.
    CONSTRAINT uq_lista_plantilla_clave UNIQUE (id, escuela_id, temporada_id, tipo),
    CONSTRAINT fk_lista_plantilla_temporada_misma_escuela
        FOREIGN KEY (temporada_id, escuela_id) REFERENCES gestion_patin.temporada(id, escuela_id),
    CONSTRAINT fk_lista_plantilla_autor_misma_escuela
        FOREIGN KEY (creado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_plantilla_tipo CHECK (tipo IN ('APM', 'NACIONAL')),
    CONSTRAINT ck_lista_plantilla_revision CHECK (revision > 0),
    CONSTRAINT ck_lista_plantilla_tamanio CHECK (tamanio_bytes > 0),
    CONSTRAINT ck_lista_plantilla_sha CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_lista_plantilla_mapa CHECK (jsonb_typeof(mapa) = 'object' AND jsonb_typeof(avisos) = 'array')
);

CREATE TABLE gestion_patin.lista_plantilla_evento (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    escuela_id    uuid NOT NULL,
    temporada_id  uuid NOT NULL,
    tipo          varchar(20) NOT NULL,
    plantilla_id  uuid NOT NULL,
    evento        varchar(20) NOT NULL,
    -- Número de orden de las activaciones y retiros; una prueba no cambia la vigencia. Es también la versión que ADMIN observó.
    vigencia      integer,
    creado_por    uuid NOT NULL,
    creado_en     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_lista_plantilla_evento_vigencia UNIQUE (escuela_id, temporada_id, tipo, vigencia),
    CONSTRAINT fk_lista_plantilla_evento_plantilla
        FOREIGN KEY (plantilla_id, escuela_id, temporada_id, tipo)
        REFERENCES gestion_patin.lista_plantilla(id, escuela_id, temporada_id, tipo),
    CONSTRAINT fk_lista_plantilla_evento_autor_misma_escuela
        FOREIGN KEY (creado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_plantilla_evento CHECK (evento IN ('PROBADA', 'ACTIVADA', 'RETIRADA'))
);
CREATE INDEX idx_lista_plantilla_evento_plantilla ON gestion_patin.lista_plantilla_evento (plantilla_id, evento);

REVOKE ALL ON gestion_patin.lista_plantilla, gestion_patin.lista_plantilla_evento FROM PUBLIC;

-- Segunda línea de defensa del servicio. Dos altas simultáneas ven el mismo máximo y la segunda choca con la clave única.
CREATE FUNCTION gestion_patin.u10bis_validar_plantilla() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.creado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'PLANTILLA_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF NEW.revision <> 1 + (
            SELECT coalesce(max(p.revision), 0) FROM gestion_patin.lista_plantilla p
            WHERE p.escuela_id = NEW.escuela_id AND p.temporada_id = NEW.temporada_id AND p.tipo = NEW.tipo) THEN
        RAISE EXCEPTION 'PLANTILLA_REVISION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_lista_plantilla_validar
    BEFORE INSERT ON gestion_patin.lista_plantilla
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u10bis_validar_plantilla();

CREATE FUNCTION gestion_patin.u10bis_validar_evento() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    ultimo record;
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.creado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'PLANTILLA_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF NEW.evento = 'PROBADA' THEN
        IF NEW.vigencia IS NOT NULL THEN
            RAISE EXCEPTION 'PLANTILLA_VIGENCIA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    SELECT e.plantilla_id, e.evento, e.vigencia INTO ultimo
    FROM gestion_patin.lista_plantilla_evento e
    WHERE e.escuela_id = NEW.escuela_id AND e.temporada_id = NEW.temporada_id AND e.tipo = NEW.tipo
      AND e.vigencia IS NOT NULL
    ORDER BY e.vigencia DESC LIMIT 1;
    IF NEW.evento = 'ACTIVADA' AND NOT EXISTS (
            SELECT 1 FROM gestion_patin.lista_plantilla_evento e
            WHERE e.plantilla_id = NEW.plantilla_id AND e.evento = 'PROBADA') THEN
        RAISE EXCEPTION 'PLANTILLA_SIN_PRUEBA' USING ERRCODE = '23514';
    END IF;
    IF NEW.evento = 'RETIRADA'
       AND (ultimo.evento IS DISTINCT FROM 'ACTIVADA' OR ultimo.plantilla_id IS DISTINCT FROM NEW.plantilla_id) THEN
        RAISE EXCEPTION 'PLANTILLA_NO_VIGENTE' USING ERRCODE = '23514';
    END IF;
    IF NEW.vigencia IS DISTINCT FROM coalesce(ultimo.vigencia, 0) + 1 THEN
        RAISE EXCEPTION 'PLANTILLA_VIGENCIA_INVALIDA' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_lista_plantilla_evento_validar
    BEFORE INSERT ON gestion_patin.lista_plantilla_evento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u10bis_validar_evento();

CREATE FUNCTION gestion_patin.u10bis_rechazar_cambio() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    RAISE EXCEPTION 'El historial de plantillas es inmutable';
END;
$$;
CREATE TRIGGER trg_lista_plantilla_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.lista_plantilla
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u10bis_rechazar_cambio();
CREATE TRIGGER trg_lista_plantilla_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.lista_plantilla
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u10bis_rechazar_cambio();
CREATE TRIGGER trg_lista_plantilla_evento_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.lista_plantilla_evento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u10bis_rechazar_cambio();
CREATE TRIGGER trg_lista_plantilla_evento_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.lista_plantilla_evento
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u10bis_rechazar_cambio();

REVOKE ALL ON FUNCTION gestion_patin.u10bis_validar_plantilla(), gestion_patin.u10bis_validar_evento(),
    gestion_patin.u10bis_rechazar_cambio() FROM PUBLIC;
