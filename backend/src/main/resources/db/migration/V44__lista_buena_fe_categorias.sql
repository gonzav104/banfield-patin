-- F7-3: excepción deportiva de categoría por convocatoria. La calculada no se guarda (sale del nacimiento); la fila se
-- conserva aunque el ajuste se quite, para que la versión nunca retroceda.
CREATE TABLE gestion_patin.lista_ajuste_categoria (
    inscripcion_id    uuid PRIMARY KEY,
    escuela_id        uuid NOT NULL,
    categoria         varchar(20),
    version           bigint NOT NULL DEFAULT 1,
    actualizado_por   uuid NOT NULL,
    actualizado_en    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_lista_ajuste_inscripcion_misma_escuela
        FOREIGN KEY (inscripcion_id, escuela_id) REFERENCES gestion_patin.inscripcion_competencia(id, escuela_id),
    CONSTRAINT fk_lista_ajuste_actor_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_ajuste_categoria
        CHECK (categoria IN ('MAYOR', 'JUVENIL', 'CUARTA', 'QUINTA', 'SEXTA', 'PROMOCIONAL')),
    CONSTRAINT ck_lista_ajuste_version CHECK (version > 0)
);

REVOKE ALL ON gestion_patin.lista_ajuste_categoria FROM PUBLIC;
