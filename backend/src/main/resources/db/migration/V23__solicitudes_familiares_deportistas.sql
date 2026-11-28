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

-- Cambios familiares acotados: ni el llamador runtime ni esta función pueden resolver como ADMIN.
-- SQL NULL pide cancelación. Un objeto reemplaza exclusivamente los campos tipados declarados.
CREATE FUNCTION gestion_patin.transicionar_solicitud_deportista(
    p_escuela uuid, p_familia uuid, p_actor uuid, p_id uuid, p_version bigint, p_cambio jsonb
) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    UPDATE gestion_patin.solicitud_familiar AS s
       SET estado = CASE WHEN p_cambio IS NULL THEN 'CANCELADA' ELSE 'PENDIENTE' END,
           version = version + 1, actualizada_en = now(),
           motivo_codigo = NULL, motivo_detalle = NULL, resuelta_por = NULL, resuelta_en = NULL
     WHERE s.id = p_id AND s.escuela_id = p_escuela AND s.familia_id = p_familia
       AND s.tipo = 'ALTA_DEPORTISTA' AND s.version = p_version AND s.estado IN ('PENDIENTE', 'OBSERVADA')
       AND EXISTS (
           SELECT 1 FROM gestion_patin.usuario u
           JOIN gestion_patin.familia f ON f.id = u.familia_id AND f.escuela_id = u.escuela_id
           JOIN gestion_patin.escuela e ON e.id = u.escuela_id
           WHERE u.id = p_actor AND u.rol = 'FAMILIA' AND u.activo AND f.activa AND e.activa
             AND u.escuela_id = p_escuela AND u.familia_id = p_familia
       );
    IF NOT FOUND THEN
        RETURN false;
    END IF;

    IF p_cambio IS NOT NULL THEN
        UPDATE gestion_patin.solicitud_deportista AS d
           SET dni = c.dni, nombre = c.nombre, apellido = c.apellido, cuil = c.cuil,
               fecha_nacimiento = c.fecha_nacimiento, nacionalidad = c.nacionalidad, domicilio = c.domicilio,
               otros_datos_domicilio = c.otros_datos_domicilio, localidad = c.localidad, partido = c.partido,
               codigo_postal = c.codigo_postal, telefono_contacto = c.telefono_contacto,
               email_federativo = c.email_federativo, relacion_declarada = c.relacion_declarada
          FROM jsonb_to_record(p_cambio) AS c(dni text, nombre text, apellido text, cuil text, fecha_nacimiento date,
               nacionalidad text, domicilio text, otros_datos_domicilio text, localidad text, partido text,
               codigo_postal text, telefono_contacto text, email_federativo text, relacion_declarada text)
         WHERE d.solicitud_id = p_id AND d.escuela_id = p_escuela AND d.familia_id = p_familia;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'SOLICITUD_SIN_DETALLE' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.transicionar_solicitud_deportista(uuid, uuid, uuid, uuid, bigint, jsonb) FROM PUBLIC;
