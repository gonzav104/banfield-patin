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
