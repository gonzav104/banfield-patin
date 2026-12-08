-- U21-bis/C5-4: solicitudes familiares para corregir la identidad de un adulto verificado, con detalle y claves propios.
-- Aditiva: no crea ni modifica tutores y no habilita ninguna resolución (V29). Cupos de abiertas y de claves compartidos
-- con las correcciones de deportistas (V26).
ALTER TABLE gestion_patin.solicitud_familiar
    DROP CONSTRAINT ck_solicitud_tipo,
    ADD CONSTRAINT ck_solicitud_tipo CHECK (tipo IN
        ('ALTA_DEPORTISTA', 'RESPONSABILIDAD', 'CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO', 'CORRECCION_IDENTIDAD_ADULTO')),
    -- Aprobar la corrección de un adulto no produce un deportista; los demás tipos siguen exigiéndolo.
    DROP CONSTRAINT ck_solicitud_resolucion,
    ADD CONSTRAINT ck_solicitud_resolucion CHECK (
        (resuelta_por IS NULL) = (resuelta_en IS NULL)
        AND (estado IN ('OBSERVADA', 'APROBADA', 'RECHAZADA')) = (resuelta_por IS NOT NULL)
        AND (estado = 'APROBADA' AND tipo <> 'CORRECCION_IDENTIDAD_ADULTO') = (resultado_deportista_id IS NOT NULL)
    );

-- Solo valores propuestos: nulo significa «no se propone».
CREATE TABLE gestion_patin.solicitud_correccion_adulto (
    solicitud_id uuid PRIMARY KEY,
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    estado varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    tipo varchar(30) NOT NULL DEFAULT 'CORRECCION_IDENTIDAD_ADULTO' CHECK (tipo = 'CORRECCION_IDENTIDAD_ADULTO'),
    tutor_id uuid NOT NULL,
    nombre varchar(100) CHECK (btrim(nombre) <> ''),
    apellido varchar(100) CHECK (btrim(apellido) <> ''),
    dni varchar(9) CHECK (dni ~ '^[0-9]{7,9}$'),
    CONSTRAINT ck_c5a_campos CHECK (num_nonnulls(nombre, apellido, dni) > 0),
    CONSTRAINT fk_c5a_sobre FOREIGN KEY (solicitud_id, escuela_id, familia_id, tipo)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, tipo),
    CONSTRAINT fk_c5a_estado FOREIGN KEY (solicitud_id, escuela_id, familia_id, estado)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, estado) ON UPDATE CASCADE,
    CONSTRAINT fk_c5a_tutor FOREIGN KEY (escuela_id, familia_id, tutor_id)
        REFERENCES gestion_patin.tutor(escuela_id, familia_id, id),
    CONSTRAINT uq_c5a_alcance UNIQUE (solicitud_id, escuela_id, familia_id)
);

CREATE UNIQUE INDEX uq_c5a_abierta ON gestion_patin.solicitud_correccion_adulto
    (escuela_id, familia_id, tutor_id) WHERE estado IN ('PENDIENTE', 'OBSERVADA');

CREATE TABLE gestion_patin.solicitud_correccion_adulto_clave (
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
    CONSTRAINT fk_c5a_clave_solicitud FOREIGN KEY (solicitud_id, escuela_id, familia_id)
        REFERENCES gestion_patin.solicitud_correccion_adulto(solicitud_id, escuela_id, familia_id),
    CONSTRAINT fk_c5a_clave_actor FOREIGN KEY (solicitante_id, familia_id)
        REFERENCES gestion_patin.usuario(id, familia_id),
    CONSTRAINT ck_c5a_clave_vigencia CHECK (vence_en > creada_en AND vence_en <= creada_en + interval '8760 hours'),
    CONSTRAINT ck_c5a_clave_respuesta CHECK (
        (respuesta_http = 201 AND respuesta_estado = 'PENDIENTE')
        OR (respuesta_http = 200 AND respuesta_estado IN ('PENDIENTE', 'OBSERVADA')))
);
CREATE INDEX ix_c5a_clave_presupuesto ON gestion_patin.solicitud_correccion_adulto_clave(escuela_id, familia_id, vence_en);

-- Presupuesto común de las correcciones. Solo las usan las funciones de escritura, con la familia ya bloqueada.
CREATE FUNCTION gestion_patin.c5_huella_de_clave(p_e uuid, p_f uuid, p_u uuid, p_clave uuid, p_ahora timestamptz)
RETURNS TABLE (huella text, solicitud_id uuid, respuesta_estado text, respuesta_http integer)
LANGUAGE sql STABLE SET search_path = pg_catalog, pg_temp AS $$
    SELECT k.huella::text, k.solicitud_id, k.respuesta_estado::text, k.respuesta_http::integer
      FROM (SELECT * FROM gestion_patin.solicitud_correccion_clave
            UNION ALL
            SELECT * FROM gestion_patin.solicitud_correccion_adulto_clave) k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.solicitante_id = p_u
       AND k.clave = p_clave AND k.vence_en > p_ahora;
$$;

-- Purga las vencidas y cuenta las que siguen protegidas.
CREATE FUNCTION gestion_patin.c5_claves_protegidas(p_e uuid, p_f uuid, p_ahora timestamptz)
RETURNS bigint LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    DELETE FROM gestion_patin.solicitud_correccion_clave k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.vence_en <= p_ahora;
    DELETE FROM gestion_patin.solicitud_correccion_adulto_clave k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.vence_en <= p_ahora;
    RETURN (SELECT count(*) FROM gestion_patin.solicitud_correccion_clave k
             WHERE k.escuela_id = p_e AND k.familia_id = p_f)
         + (SELECT count(*) FROM gestion_patin.solicitud_correccion_adulto_clave k
             WHERE k.escuela_id = p_e AND k.familia_id = p_f);
END;
$$;

CREATE FUNCTION gestion_patin.c5_correcciones_abiertas(p_e uuid, p_f uuid)
RETURNS bigint LANGUAGE sql STABLE SET search_path = pg_catalog, pg_temp AS $$
    SELECT (SELECT count(*) FROM gestion_patin.solicitud_correccion c
             WHERE c.escuela_id = p_e AND c.familia_id = p_f AND c.estado IN ('PENDIENTE', 'OBSERVADA'))
         + (SELECT count(*) FROM gestion_patin.solicitud_correccion_adulto c
             WHERE c.escuela_id = p_e AND c.familia_id = p_f AND c.estado IN ('PENDIENTE', 'OBSERVADA'));
$$;

-- Igual que en V26 salvo el presupuesto, ahora común con las correcciones de adultos.
CREATE OR REPLACE FUNCTION gestion_patin.c5_crear_solicitud(
    p_e uuid, p_f uuid, p_u uuid, p_d uuid, p_tipo text, p_datos jsonb, p_clave uuid, p_huella text,
    p_tope_abiertas integer, p_tope_claves integer, p_dias integer
) RETURNS TABLE (codigo text, id uuid, estado text, http integer)
LANGUAGE plpgsql STRICT SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_ahora timestamptz;
    v_replay record;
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
    SELECT k.* INTO v_replay FROM gestion_patin.c5_huella_de_clave(p_e, p_f, p_u, p_clave, v_ahora) k;
    IF FOUND THEN
        IF v_replay.huella <> p_huella THEN
            RETURN QUERY SELECT 'OPERACION_NO_REPETIBLE'::text, NULL::uuid, NULL::text, 409;
        ELSE
            RETURN QUERY SELECT 'REPLAY'::text, v_replay.solicitud_id, v_replay.respuesta_estado, v_replay.respuesta_http;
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

    IF gestion_patin.c5_claves_protegidas(p_e, p_f, v_ahora) >= p_tope_claves THEN
        RETURN QUERY SELECT 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO'::text, NULL::uuid, NULL::text, 429;
        RETURN;
    END IF;
    IF v_abierta.solicitud_id IS NOT NULL THEN
        codigo := 'EXISTENTE'; id := v_abierta.solicitud_id; estado := v_abierta.estado; http := 200;
    ELSE
        IF gestion_patin.c5_correcciones_abiertas(p_e, p_f) >= p_tope_abiertas THEN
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

-- Orden de bloqueo: familia y después el adulto, como la edición familiar. No compara ni busca ningún otro adulto.
CREATE FUNCTION gestion_patin.c5_crear_solicitud_adulto(
    p_e uuid, p_f uuid, p_u uuid, p_t uuid, p_datos jsonb, p_clave uuid, p_huella text,
    p_tope_abiertas integer, p_tope_claves integer, p_dias integer
) RETURNS TABLE (codigo text, id uuid, estado text, http integer)
LANGUAGE plpgsql STRICT SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_ahora timestamptz;
    v_replay record;
    v_abierta gestion_patin.solicitud_correccion_adulto%ROWTYPE;
    v_d gestion_patin.solicitud_correccion_adulto%ROWTYPE;
    v_cuenta uuid;
BEGIN
    IF p_tope_abiertas NOT BETWEEN 1 AND 100 OR p_tope_claves NOT BETWEEN 1 AND 1000 OR p_dias NOT BETWEEN 1 AND 365 THEN
        RAISE EXCEPTION 'Límites de C5 inválidos' USING ERRCODE = '22023';
    END IF;
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    v_ahora := clock_timestamp();
    SELECT k.* INTO v_replay FROM gestion_patin.c5_huella_de_clave(p_e, p_f, p_u, p_clave, v_ahora) k;
    IF FOUND THEN
        IF v_replay.huella <> p_huella THEN
            RETURN QUERY SELECT 'OPERACION_NO_REPETIBLE'::text, NULL::uuid, NULL::text, 409;
        ELSE
            RETURN QUERY SELECT 'REPLAY'::text, v_replay.solicitud_id, v_replay.respuesta_estado, v_replay.respuesta_http;
        END IF;
        RETURN;
    END IF;
    -- Activo, verificado y sin cuenta ajena: quien tiene cuenta propia solo se corrige desde ella.
    SELECT t.usuario_id INTO v_cuenta FROM gestion_patin.tutor t
     WHERE t.escuela_id = p_e AND t.familia_id = p_f AND t.id = p_t AND t.activo AND t.verificacion = 'VERIFICADO'
       AND (t.usuario_id IS NULL OR t.usuario_id = p_u)
     FOR SHARE;
    IF NOT FOUND THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    v_d := jsonb_populate_record(NULL::gestion_patin.solicitud_correccion_adulto, p_datos);
    SELECT c.* INTO v_abierta FROM gestion_patin.solicitud_correccion_adulto c
     WHERE c.escuela_id = p_e AND c.familia_id = p_f AND c.tutor_id = p_t AND c.estado IN ('PENDIENTE', 'OBSERVADA');
    -- Con cuenta propia, una abierta que pidió otra persona ya no vale: no se devuelve como propia, solo se puede retirar.
    IF v_abierta.solicitud_id IS NOT NULL AND (ROW(v_abierta.nombre, v_abierta.apellido, v_abierta.dni)
            IS DISTINCT FROM ROW(v_d.nombre, v_d.apellido, v_d.dni)
        OR (v_cuenta IS NOT NULL AND EXISTS (SELECT 1 FROM gestion_patin.solicitud_familiar s
             WHERE s.id = v_abierta.solicitud_id AND s.solicitante_id <> v_cuenta))) THEN
        RETURN QUERY SELECT 'SOLICITUD_ABIERTA_DUPLICADA'::text, NULL::uuid, NULL::text, 409;
        RETURN;
    END IF;

    IF gestion_patin.c5_claves_protegidas(p_e, p_f, v_ahora) >= p_tope_claves THEN
        RETURN QUERY SELECT 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO'::text, NULL::uuid, NULL::text, 429;
        RETURN;
    END IF;
    IF v_abierta.solicitud_id IS NOT NULL THEN
        codigo := 'EXISTENTE'; id := v_abierta.solicitud_id; estado := v_abierta.estado; http := 200;
    ELSE
        IF gestion_patin.c5_correcciones_abiertas(p_e, p_f) >= p_tope_abiertas THEN
            RETURN QUERY SELECT 'TOPE_SOLICITUDES_ALCANZADO'::text, NULL::uuid, NULL::text, 409;
            RETURN;
        END IF;
        INSERT INTO gestion_patin.solicitud_familiar(escuela_id, familia_id, solicitante_id, tipo)
            VALUES (p_e, p_f, p_u, 'CORRECCION_IDENTIDAD_ADULTO') RETURNING solicitud_familiar.id INTO id;
        INSERT INTO gestion_patin.solicitud_correccion_adulto
            (solicitud_id, escuela_id, familia_id, tutor_id, nombre, apellido, dni)
            VALUES (id, p_e, p_f, p_t, v_d.nombre, v_d.apellido, v_d.dni);
        codigo := 'CREADA'; estado := 'PENDIENTE'; http := 201;
    END IF;
    INSERT INTO gestion_patin.solicitud_correccion_adulto_clave
        (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http, creada_en, vence_en)
        VALUES (p_e, p_f, p_u, p_clave, p_huella, id, estado, http, v_ahora, v_ahora + interval '24 hours' * p_dias);
    RETURN NEXT;
END;
$$;

-- p_datos nulo representa el retiro; el adulto nunca cambia. Retirar no exige que el adulto siga elegible. Si el adulto
-- tiene cuenta, solo corrige esa cuenta y solo lo que ella misma pidió; retiran esa cuenta y quien lo pidió.
CREATE FUNCTION gestion_patin.c5_transicionar_solicitud_adulto(
    p_e uuid, p_f uuid, p_u uuid, p_id uuid, p_v bigint, p_tipo text, p_datos jsonb
) RETURNS text LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_registro record;
    v_tutor record;
    v_d gestion_patin.solicitud_correccion_adulto%ROWTYPE;
BEGIN
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN 'SOLICITUD_NO_ENCONTRADA';
    END IF;
    SELECT s.version, s.estado, s.solicitante_id, c.tutor_id INTO v_registro
      FROM gestion_patin.solicitud_familiar s JOIN gestion_patin.solicitud_correccion_adulto c ON c.solicitud_id = s.id
     WHERE s.escuela_id = p_e AND s.familia_id = p_f AND s.id = p_id AND s.tipo = 'CORRECCION_IDENTIDAD_ADULTO';
    IF NOT FOUND THEN RETURN 'SOLICITUD_NO_ENCONTRADA'; END IF;
    SELECT t.activo, t.verificacion, t.usuario_id INTO v_tutor FROM gestion_patin.tutor t
     WHERE t.escuela_id = p_e AND t.familia_id = p_f AND t.id = v_registro.tutor_id FOR SHARE;
    IF v_tutor.usuario_id IS NOT NULL AND (
            (p_datos IS NULL AND p_u NOT IN (v_tutor.usuario_id, v_registro.solicitante_id))
            OR (p_datos IS NOT NULL AND (v_tutor.usuario_id <> p_u OR v_registro.solicitante_id <> p_u))) THEN
        RETURN 'SOLICITUD_NO_ENCONTRADA';
    END IF;
    IF v_registro.version IS DISTINCT FROM p_v THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF v_registro.estado NOT IN ('PENDIENTE', 'OBSERVADA') THEN RETURN 'ESTADO_INCOMPATIBLE'; END IF;
    IF p_datos IS NOT NULL THEN
        IF NOT (v_tutor.activo AND v_tutor.verificacion = 'VERIFICADO') THEN RETURN 'SOLICITUD_NO_ENCONTRADA'; END IF;
        IF p_tipo IS DISTINCT FROM 'CORRECCION_IDENTIDAD_ADULTO' THEN RETURN 'SOLICITUD_INVALIDA'; END IF;
    END IF;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado = CASE WHEN p_datos IS NULL THEN 'CANCELADA' ELSE 'PENDIENTE' END,
           version = s.version + 1, motivo_codigo = NULL, motivo_detalle = NULL,
           resuelta_por = NULL, resuelta_en = NULL, actualizada_en = clock_timestamp()
     WHERE s.id = p_id AND s.escuela_id = p_e AND s.familia_id = p_f AND s.version = p_v AND s.estado = v_registro.estado;
    IF NOT FOUND THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF p_datos IS NOT NULL THEN
        v_d := jsonb_populate_record(NULL::gestion_patin.solicitud_correccion_adulto, p_datos);
        UPDATE gestion_patin.solicitud_correccion_adulto c
           SET nombre = v_d.nombre, apellido = v_d.apellido, dni = v_d.dni
         WHERE c.solicitud_id = p_id;
    END IF;
    RETURN 'OK';
END;
$$;

REVOKE ALL ON gestion_patin.solicitud_correccion_adulto, gestion_patin.solicitud_correccion_adulto_clave FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_huella_de_clave(uuid, uuid, uuid, uuid, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_claves_protegidas(uuid, uuid, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_correcciones_abiertas(uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_crear_solicitud_adulto(uuid, uuid, uuid, uuid, jsonb, uuid, text, integer, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c5_transicionar_solicitud_adulto(uuid, uuid, uuid, uuid, bigint, text, jsonb) FROM PUBLIC;
