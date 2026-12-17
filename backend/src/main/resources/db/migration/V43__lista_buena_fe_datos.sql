-- F7-2: datos de la lista de buena fe que no tienen origen en otra tabla. Las concesiones del rol de runtime viven fuera de
-- Flyway: backend/ops/postgresql/autorizar-runtime-f7.sql.

-- Cabecera propia de la lista. Va aparte de competencia porque se completa cuando esta ya no admite cambios.
CREATE TABLE gestion_patin.lista_cabecera (
    competencia_id        uuid PRIMARY KEY,
    escuela_id            uuid NOT NULL,
    organizador           varchar(150),
    categoria_encabezado  varchar(80),
    version               bigint NOT NULL DEFAULT 1,
    actualizado_por       uuid NOT NULL,
    actualizado_en        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_lista_cabecera_competencia_misma_escuela
        FOREIGN KEY (competencia_id, escuela_id) REFERENCES gestion_patin.competencia(id, escuela_id),
    CONSTRAINT fk_lista_cabecera_actor_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_cabecera_version CHECK (version > 0)
);

-- Entrenador y delegado. Sin competencia es el predeterminado del club; con competencia lo reemplaza solo para ella.
-- DNI y nacimiento admiten vacío: la vista previa informa el faltante en vez de inventarlo.
-- La versión sale de una secuencia: volver al predeterminado borra la fila, y la siguiente no puede repetir una versión que
-- alguien todavía tenga a la vista.
CREATE SEQUENCE gestion_patin.lista_responsable_version_seq;
CREATE TABLE gestion_patin.lista_responsable (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id        uuid NOT NULL,
    competencia_id    uuid,
    funcion           varchar(20) NOT NULL,
    apellido          varchar(100) NOT NULL,
    nombre            varchar(100) NOT NULL,
    dni               varchar(20),
    fecha_nacimiento  date,
    version           bigint NOT NULL DEFAULT nextval('gestion_patin.lista_responsable_version_seq'),
    actualizado_por   uuid NOT NULL,
    actualizado_en    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_lista_responsable_escuela
        FOREIGN KEY (escuela_id) REFERENCES gestion_patin.escuela(id),
    CONSTRAINT fk_lista_responsable_competencia_misma_escuela
        FOREIGN KEY (competencia_id, escuela_id) REFERENCES gestion_patin.competencia(id, escuela_id),
    CONSTRAINT fk_lista_responsable_actor_misma_escuela
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT ck_lista_responsable_funcion CHECK (funcion IN ('ENTRENADOR', 'DELEGADO')),
    CONSTRAINT ck_lista_responsable_version CHECK (version > 0)
);

CREATE UNIQUE INDEX ux_lista_responsable_club
    ON gestion_patin.lista_responsable (escuela_id, funcion) WHERE competencia_id IS NULL;
CREATE UNIQUE INDEX ux_lista_responsable_competencia
    ON gestion_patin.lista_responsable (competencia_id, funcion) WHERE competencia_id IS NOT NULL;

REVOKE ALL ON gestion_patin.lista_cabecera, gestion_patin.lista_responsable FROM PUBLIC;
REVOKE ALL ON SEQUENCE gestion_patin.lista_responsable_version_seq FROM PUBLIC;
