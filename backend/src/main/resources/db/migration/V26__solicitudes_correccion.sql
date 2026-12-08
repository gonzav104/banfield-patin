-- U21-bis/C5-2: solicitudes familiares de corrección sobre el sobre de C3, con detalle y presupuesto de claves propios.
-- Aditiva: no crea ni modifica deportistas y no habilita ninguna resolución (C5-3).
ALTER TABLE gestion_patin.solicitud_familiar
    DROP CONSTRAINT ck_solicitud_tipo,
    ADD CONSTRAINT ck_solicitud_tipo CHECK (tipo IN
        ('ALTA_DEPORTISTA', 'RESPONSABILIDAD', 'CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO'));

-- Solo valores propuestos. En identidad, nulo significa «no se propone»; en contacto, los seis son un reemplazo completo.
CREATE TABLE gestion_patin.solicitud_correccion (
    solicitud_id uuid PRIMARY KEY,
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    estado varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    tipo varchar(30) NOT NULL CHECK (tipo IN ('CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO')),
    deportista_id uuid NOT NULL,
    nombre varchar(100) CHECK (btrim(nombre) <> ''),
    apellido varchar(100) CHECK (btrim(apellido) <> ''),
    dni varchar(9) CHECK (dni ~ '^[0-9]{7,9}$'),
    cuil varchar(11) CHECK (cuil ~ '^[0-9]{11}$'),
    fecha_nacimiento date,
    domicilio varchar(180) CHECK (btrim(domicilio) <> ''),
    otros_datos_domicilio varchar(250) CHECK (btrim(otros_datos_domicilio) <> ''),
    localidad varchar(100) CHECK (btrim(localidad) <> ''),
    partido varchar(100) CHECK (btrim(partido) <> ''),
    codigo_postal varchar(15) CHECK (btrim(codigo_postal) <> ''),
    telefono_contacto varchar(40) CHECK (btrim(telefono_contacto) <> ''),
    CONSTRAINT ck_c5_campos CHECK (
        (tipo = 'CORRECCION_IDENTIDAD'
            AND num_nonnulls(nombre, apellido, dni, cuil, fecha_nacimiento) > 0
            AND num_nonnulls(domicilio, otros_datos_domicilio, localidad, partido, codigo_postal, telefono_contacto) = 0)
        OR (tipo = 'CORRECCION_CONTACTO' AND num_nonnulls(nombre, apellido, dni, cuil, fecha_nacimiento) = 0)),
    CONSTRAINT fk_c5_sobre FOREIGN KEY (solicitud_id, escuela_id, familia_id, tipo)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, tipo),
    CONSTRAINT fk_c5_estado FOREIGN KEY (solicitud_id, escuela_id, familia_id, estado)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, estado) ON UPDATE CASCADE,
    CONSTRAINT fk_c5_vinculo FOREIGN KEY (escuela_id, familia_id, deportista_id)
        REFERENCES gestion_patin.familia_deportista(escuela_id, familia_id, deportista_id),
    CONSTRAINT uq_c5_alcance UNIQUE (solicitud_id, escuela_id, familia_id)
);

CREATE UNIQUE INDEX uq_c5_abierta ON gestion_patin.solicitud_correccion
    (escuela_id, familia_id, deportista_id, tipo) WHERE estado IN ('PENDIENTE', 'OBSERVADA');

CREATE TABLE gestion_patin.solicitud_correccion_clave (
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    solicitante_id uuid NOT NULL,
    clave uuid NOT NULL,
    huella varchar(64) NOT NULL CHECK (huella ~ '^[0-9a-f]{64}$'),
    solicitud_id uuid NOT NULL,
    respuesta_estado varchar(12) NOT NULL,
    respuesta_http smallint NOT NULL,
    creada_en timestamptz NOT NULL,
    vence_en timestamptz NOT NULL,
    PRIMARY KEY (escuela_id, solicitante_id, clave),
    CONSTRAINT fk_c5_clave_solicitud FOREIGN KEY (solicitud_id, escuela_id, familia_id)
        REFERENCES gestion_patin.solicitud_correccion(solicitud_id, escuela_id, familia_id),
    CONSTRAINT fk_c5_clave_actor FOREIGN KEY (solicitante_id, familia_id)
        REFERENCES gestion_patin.usuario(id, familia_id),
    CONSTRAINT ck_c5_clave_vigencia CHECK (vence_en > creada_en AND vence_en <= creada_en + interval '8760 hours'),
    CONSTRAINT ck_c5_clave_respuesta CHECK (
        (respuesta_http = 201 AND respuesta_estado = 'PENDIENTE')
        OR (respuesta_http = 200 AND respuesta_estado IN ('PENDIENTE', 'OBSERVADA')))
);
CREATE INDEX ix_c5_clave_presupuesto ON gestion_patin.solicitud_correccion_clave(escuela_id, familia_id, vence_en);

-- Única condición sobre el deportista: un vínculo ACTIVO propio. No lee sus datos ni los de otras familias.
CREATE FUNCTION gestion_patin.c5_vinculo_activo(p_e uuid, p_f uuid, p_d uuid)
RETURNS boolean LANGUAGE sql STABLE STRICT
SET search_path = pg_catalog, pg_temp AS $$
    SELECT EXISTS (
        SELECT 1 FROM gestion_patin.familia_deportista fd
         WHERE fd.escuela_id = p_e AND fd.familia_id = p_f AND fd.deportista_id = p_d AND fd.estado = 'ACTIVO'
    );
$$;

-- Reutiliza el bloqueo de la fila de la familia de C4 (la misma fila que C3). El servicio fija lock_timeout antes.
CREATE FUNCTION gestion_patin.c5_crear_solicitud(
    p_e uuid, p_f uuid, p_u uuid, p_d uuid, p_tipo text, p_datos jsonb, p_clave uuid, p_huella text,
    p_tope_abiertas integer, p_tope_claves integer, p_dias integer
) RETURNS TABLE (codigo text, id uuid, estado text, http integer)
LANGUAGE plpgsql STRICT SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_ahora timestamptz;
    v_replay gestion_patin.solicitud_correccion_clave%ROWTYPE;
    v_abierta gestion_patin.solicitud_correccion%ROWTYPE;
    v_d gestion_patin.solicitud_correccion%ROWTYPE;
BEGIN
    IF p_tope_abiertas NOT BETWEEN 1 AND 100 OR p_tope_claves NOT BETWEEN 1 AND 1000 OR p_dias NOT BETWEEN 1 AND 365 THEN
        RAISE EXCEPTION 'Límites de C5 inválidos' USING ERRCODE = '22023';
    END IF;
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    v_ahora := clock_timestamp();
    SELECT k.* INTO v_replay FROM gestion_patin.solicitud_correccion_clave k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.solicitante_id = p_u
       AND k.clave = p_clave AND k.vence_en > v_ahora;
    IF FOUND THEN
        IF v_replay.huella <> p_huella THEN
            RETURN QUERY SELECT 'OPERACION_NO_REPETIBLE'::text, NULL::uuid, NULL::text, 409;
        ELSE
            RETURN QUERY SELECT 'REPLAY'::text, v_replay.solicitud_id, v_replay.respuesta_estado::text, v_replay.respuesta_http::integer;
        END IF;
        RETURN;
    END IF;
    IF NOT gestion_patin.c5_vinculo_activo(p_e, p_f, p_d) THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    v_d := jsonb_populate_record(NULL::gestion_patin.solicitud_correccion, p_datos);
    SELECT c.* INTO v_abierta FROM gestion_patin.solicitud_correccion c
     WHERE c.escuela_id = p_e AND c.familia_id = p_f AND c.deportista_id = p_d AND c.tipo = p_tipo
       AND c.estado IN ('PENDIENTE', 'OBSERVADA');
    IF v_abierta.solicitud_id IS NOT NULL AND ROW(v_abierta.nombre, v_abierta.apellido, v_abierta.dni, v_abierta.cuil,
            v_abierta.fecha_nacimiento, v_abierta.domicilio, v_abierta.otros_datos_domicilio, v_abierta.localidad,
            v_abierta.partido, v_abierta.codigo_postal, v_abierta.telefono_contacto)
        IS DISTINCT FROM ROW(v_d.nombre, v_d.apellido, v_d.dni, v_d.cuil, v_d.fecha_nacimiento, v_d.domicilio,
            v_d.otros_datos_domicilio, v_d.localidad, v_d.partido, v_d.codigo_postal, v_d.telefono_contacto) THEN
        RETURN QUERY SELECT 'SOLICITUD_ABIERTA_DUPLICADA'::text, NULL::uuid, NULL::text, 409;
        RETURN;
    END IF;

    DELETE FROM gestion_patin.solicitud_correccion_clave k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.vence_en <= v_ahora;
    IF (SELECT count(*) FROM gestion_patin.solicitud_correccion_clave k
        WHERE k.escuela_id = p_e AND k.familia_id = p_f) >= p_tope_claves THEN
        RETURN QUERY SELECT 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO'::text, NULL::uuid, NULL::text, 429;
        RETURN;
    END IF;
    IF v_abierta.solicitud_id IS NOT NULL THEN
        codigo := 'EXISTENTE'; id := v_abierta.solicitud_id; estado := v_abierta.estado; http := 200;
    ELSE
        IF (SELECT count(*) FROM gestion_patin.solicitud_correccion c
            WHERE c.escuela_id = p_e AND c.familia_id = p_f AND c.estado IN ('PENDIENTE', 'OBSERVADA')) >= p_tope_abiertas THEN
            RETURN QUERY SELECT 'TOPE_SOLICITUDES_ALCANZADO'::text, NULL::uuid, NULL::text, 409;
            RETURN;
        END IF;
        INSERT INTO gestion_patin.solicitud_familiar(escuela_id, familia_id, solicitante_id, tipo)
            VALUES (p_e, p_f, p_u, p_tipo) RETURNING solicitud_familiar.id INTO id;
        INSERT INTO gestion_patin.solicitud_correccion
            (solicitud_id, escuela_id, familia_id, tipo, deportista_id, nombre, apellido, dni, cuil, fecha_nacimiento,
             domicilio, otros_datos_domicilio, localidad, partido, codigo_postal, telefono_contacto)
            VALUES (id, p_e, p_f, p_tipo, p_d, v_d.nombre, v_d.apellido, v_d.dni, v_d.cuil, v_d.fecha_nacimiento,
             v_d.domicilio, v_d.otros_datos_domicilio, v_d.localidad, v_d.partido, v_d.codigo_postal, v_d.telefono_contacto);
        codigo := 'CREADA'; estado := 'PENDIENTE'; http := 201;
    END IF;
    INSERT INTO gestion_patin.solicitud_correccion_clave
        (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http, creada_en, vence_en)
        VALUES (p_e, p_f, p_u, p_clave, p_huella, id, estado, http, v_ahora, v_ahora + interval '24 hours' * p_dias);
    RETURN NEXT;
END;
$$;

-- p_tipo y p_datos nulos representan el retiro; deportista y tipo nunca cambian.
CREATE FUNCTION gestion_patin.c5_transicionar_solicitud(
    p_e uuid, p_f uuid, p_u uuid, p_id uuid, p_v bigint, p_tipo text, p_datos jsonb
) RETURNS text LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_registro record;
    v_d gestion_patin.solicitud_correccion%ROWTYPE;
BEGIN
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN 'SOLICITUD_NO_ENCONTRADA';
    END IF;
    SELECT s.version, s.estado, c.tipo, c.deportista_id INTO v_registro
      FROM gestion_patin.solicitud_familiar s JOIN gestion_patin.solicitud_correccion c ON c.solicitud_id = s.id
     WHERE s.escuela_id = p_e AND s.familia_id = p_f AND s.id = p_id
       AND s.tipo IN ('CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO');
    IF NOT FOUND THEN RETURN 'SOLICITUD_NO_ENCONTRADA'; END IF;
    IF v_registro.version IS DISTINCT FROM p_v THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF v_registro.estado NOT IN ('PENDIENTE', 'OBSERVADA') THEN RETURN 'ESTADO_INCOMPATIBLE'; END IF;
    IF p_datos IS NOT NULL THEN
        IF NOT gestion_patin.c5_vinculo_activo(p_e, p_f, v_registro.deportista_id) THEN
            RETURN 'SOLICITUD_NO_ENCONTRADA';
        END IF;
        IF p_tipo IS DISTINCT FROM v_registro.tipo THEN RETURN 'SOLICITUD_INVALIDA'; END IF;
    END IF;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado = CASE WHEN p_datos IS NULL THEN 'CANCELADA' ELSE 'PENDIENTE' END,
           version = s.version + 1, motivo_codigo = NULL, motivo_detalle = NULL,
           resuelta_por = NULL, resuelta_en = NULL, actualizada_en = clock_timestamp()
     WHERE s.id = p_id AND s.escuela_id = p_e AND s.familia_id = p_f AND s.version = p_v AND s.estado = v_registro.estado;
    IF NOT FOUND THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF p_datos IS NOT NULL THEN
        v_d := jsonb_populate_record(NULL::gestion_patin.solicitud_correccion, p_datos);
        UPDATE gestion_patin.solicitud_correccion c
           SET nombre = v_d.nombre, apellido = v_d.apellido, dni = v_d.dni, cuil = v_d.cuil,
               fecha_nacimiento = v_d.fecha_nacimiento, domicilio = v_d.domicilio,
               otros_datos_domicilio = v_d.otros_datos_domicilio, localidad = v_d.localidad, partido = v_d.partido,
               codigo_postal = v_d.codigo_postal, telefono_contacto = v_d.telefono_contacto
         WHERE c.solicitud_id = p_id;
    END IF;
    RETURN 'OK';
END;
$$;

REVOKE ALL ON gestion_patin.solicitud_correccion, gestion_patin.solicitud_correccion_clave FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_vinculo_activo(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_crear_solicitud(uuid, uuid, uuid, uuid, text, jsonb, uuid, text, integer, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_transicionar_solicitud(uuid, uuid, uuid, uuid, bigint, text, jsonb) FROM PUBLIC;
