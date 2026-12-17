-- F7-6: versiones definitivas de la lista. Son inmutables: el runtime solo inserta y lee. Los bytes quedan en el
-- almacenamiento privado; aquí van la referencia, la huella y quién confirmó.
CREATE TABLE gestion_patin.lista_version (
    id                uuid PRIMARY KEY,
    escuela_id        uuid NOT NULL,
    competencia_id    uuid NOT NULL,
    numero            integer NOT NULL,
    revision          varchar(64) NOT NULL,
    participantes     integer NOT NULL,
    plantilla_sha256  varchar(64) NOT NULL,
    storage_bucket    varchar(63) NOT NULL,
    objeto_id         uuid NOT NULL,
    tamanio_bytes     bigint NOT NULL,
    sha256            varchar(64) NOT NULL,
    confirmada_por    uuid NOT NULL,
    confirmada_en     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_lista_version_numero UNIQUE (competencia_id, numero),
    CONSTRAINT uq_lista_version_objeto UNIQUE (objeto_id),
    CONSTRAINT fk_lista_version_competencia_misma_escuela
        FOREIGN KEY (competencia_id, escuela_id) REFERENCES gestion_patin.competencia(id, escuela_id),
    CONSTRAINT fk_lista_version_actor_misma_escuela
        FOREIGN KEY (confirmada_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_version_numero CHECK (numero > 0),
    CONSTRAINT ck_lista_version_tamanio CHECK (tamanio_bytes > 0)
);

REVOKE ALL ON gestion_patin.lista_version FROM PUBLIC;

-- Además de las concesiones, la base misma rechaza reescribir o borrar una versión, sea quien sea.
CREATE FUNCTION gestion_patin.f7_rechazar_cambio_version() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    RAISE EXCEPTION 'Las versiones definitivas de la lista son inmutables';
END;
$$;
CREATE TRIGGER trg_lista_version_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.lista_version
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.f7_rechazar_cambio_version();
CREATE TRIGGER trg_lista_version_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.lista_version
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.f7_rechazar_cambio_version();
REVOKE ALL ON FUNCTION gestion_patin.f7_rechazar_cambio_version() FROM PUBLIC;
