-- C3-A: el sobre conserva el resultado; el detalle tipado se puede eliminar sin perder el reenvío.
CREATE TABLE gestion_patin.solicitud_familiar (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    solicitante_id uuid NOT NULL,
    tipo varchar(30) NOT NULL DEFAULT 'ALTA_DEPORTISTA',
    estado varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    version bigint NOT NULL DEFAULT 0,
    motivo_codigo varchar(40),
    motivo_detalle varchar(500),
    resuelta_por uuid,
    resuelta_en timestamptz,
    resultado_deportista_id uuid,
    creada_en timestamptz NOT NULL DEFAULT now(),
    actualizada_en timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_solicitud_tipo CHECK (tipo = 'ALTA_DEPORTISTA'),
    CONSTRAINT ck_solicitud_estado CHECK (estado IN ('PENDIENTE', 'OBSERVADA', 'APROBADA', 'RECHAZADA', 'CANCELADA')),
    CONSTRAINT ck_solicitud_version CHECK (version >= 0),
    CONSTRAINT ck_solicitud_motivo CHECK (
        (estado IN ('OBSERVADA', 'RECHAZADA')) = (motivo_codigo IS NOT NULL)
        AND (motivo_detalle IS NULL OR motivo_codigo IS NOT NULL)
        AND (motivo_codigo IS NULL OR btrim(motivo_codigo) <> '')
    ),
    CONSTRAINT ck_solicitud_resolucion CHECK (
        (resuelta_por IS NULL) = (resuelta_en IS NULL)
        AND (estado IN ('OBSERVADA', 'APROBADA', 'RECHAZADA')) = (resuelta_por IS NOT NULL)
        AND (estado = 'APROBADA') = (resultado_deportista_id IS NOT NULL)
    ),
    CONSTRAINT fk_solicitud_familia FOREIGN KEY (familia_id, escuela_id) REFERENCES gestion_patin.familia(id, escuela_id),
    CONSTRAINT fk_solicitud_solicitante FOREIGN KEY (solicitante_id, familia_id) REFERENCES gestion_patin.usuario(id, familia_id),
    CONSTRAINT fk_solicitud_resolutor FOREIGN KEY (resuelta_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT fk_solicitud_resultado FOREIGN KEY (resultado_deportista_id, escuela_id)
        REFERENCES gestion_patin.deportista(id, escuela_id),
    CONSTRAINT uq_solicitud_alcance UNIQUE (id, escuela_id, familia_id),
    CONSTRAINT uq_solicitud_proyeccion UNIQUE (id, escuela_id, familia_id, estado)
);

CREATE INDEX ix_solicitud_familia ON gestion_patin.solicitud_familiar (escuela_id, familia_id, creada_en DESC, id);
CREATE INDEX ix_solicitud_abierta_familia ON gestion_patin.solicitud_familiar (escuela_id, familia_id)
    WHERE estado IN ('PENDIENTE', 'OBSERVADA');

CREATE TABLE gestion_patin.solicitud_deportista (
    solicitud_id uuid PRIMARY KEY,
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    estado varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    dni varchar(9) NOT NULL CHECK (dni ~ '^[0-9]{7,9}$'),
    nombre varchar(100) NOT NULL CHECK (btrim(nombre) <> ''),
    apellido varchar(100) NOT NULL CHECK (btrim(apellido) <> ''),
    cuil varchar(11) CHECK (cuil ~ '^[0-9]{11}$'),
    fecha_nacimiento date,
    nacionalidad varchar(80),
    domicilio varchar(180),
    otros_datos_domicilio varchar(250),
    localidad varchar(100),
    partido varchar(100),
    codigo_postal varchar(15),
    telefono_contacto varchar(40),
    email_federativo varchar(180),
    relacion_declarada varchar(100) NOT NULL CHECK (btrim(relacion_declarada) <> ''),
    -- La FK proyecta el estado del sobre en el índice de abiertas sin copiar el DNI al sobre.
    CONSTRAINT fk_solicitud_deportista_proyeccion FOREIGN KEY (solicitud_id, escuela_id, familia_id, estado)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, estado) ON UPDATE CASCADE
);

CREATE UNIQUE INDEX uq_solicitud_abierta_familia_dni
    ON gestion_patin.solicitud_deportista (escuela_id, familia_id, dni)
    WHERE estado IN ('PENDIENTE', 'OBSERVADA');

-- Una clave alternativa también queda registrada. El resultado original no depende de que el detalle siga presente.
CREATE TABLE gestion_patin.solicitud_idempotencia (
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    solicitante_id uuid NOT NULL,
    clave uuid NOT NULL,
    huella varchar(64) NOT NULL CHECK (huella ~ '^[0-9a-f]{64}$'),
    solicitud_id uuid NOT NULL,
    respuesta_estado varchar(12) NOT NULL,
    respuesta_http smallint NOT NULL,
    creada_en timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (escuela_id, solicitante_id, clave),
    CONSTRAINT fk_solicitud_idempotencia_solicitud FOREIGN KEY (solicitud_id, escuela_id, familia_id)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id),
    CONSTRAINT fk_solicitud_idempotencia_actor FOREIGN KEY (solicitante_id, familia_id)
        REFERENCES gestion_patin.usuario(id, familia_id),
    CONSTRAINT ck_solicitud_idempotencia_respuesta CHECK (
        (respuesta_http = 201 AND respuesta_estado = 'PENDIENTE')
        OR (respuesta_http = 200 AND respuesta_estado IN ('PENDIENTE', 'OBSERVADA'))
    )
);
