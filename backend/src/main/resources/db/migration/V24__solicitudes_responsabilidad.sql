-- U21-bis/C4 T1: reutiliza el sobre de C3, pero no sus procedimientos ni su presupuesto de claves.
ALTER TABLE gestion_patin.solicitud_familiar
    DROP CONSTRAINT ck_solicitud_tipo,
    ADD CONSTRAINT ck_solicitud_tipo CHECK (tipo IN ('ALTA_DEPORTISTA', 'RESPONSABILIDAD')),
    ADD CONSTRAINT uq_solicitud_alcance_tipo UNIQUE (id, escuela_id, familia_id, tipo);

-- Ninguna escritura de detalle o replay de C3 puede apuntar al sobre de C4.
-- Los defaults constantes preservan las filas y los INSERT existentes de C3.
ALTER TABLE gestion_patin.solicitud_deportista
    ADD COLUMN tipo varchar(30) NOT NULL DEFAULT 'ALTA_DEPORTISTA' CHECK (tipo = 'ALTA_DEPORTISTA'),
    ADD CONSTRAINT fk_c3_detalle_tipo FOREIGN KEY (solicitud_id, escuela_id, familia_id, tipo)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, tipo);

ALTER TABLE gestion_patin.solicitud_idempotencia
    ADD COLUMN tipo varchar(30) NOT NULL DEFAULT 'ALTA_DEPORTISTA' CHECK (tipo = 'ALTA_DEPORTISTA'),
    ADD CONSTRAINT fk_c3_replay_tipo FOREIGN KEY (solicitud_id, escuela_id, familia_id, tipo)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, tipo);

CREATE TABLE gestion_patin.solicitud_responsabilidad (
    solicitud_id uuid PRIMARY KEY,
    escuela_id uuid NOT NULL,
    familia_id uuid NOT NULL,
    estado varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    tipo varchar(30) NOT NULL DEFAULT 'RESPONSABILIDAD' CHECK (tipo = 'RESPONSABILIDAD'),
    tutor_id uuid NOT NULL,
    deportista_id uuid NOT NULL,
    tipo_declarado varchar(24) NOT NULL CHECK (tipo_declarado IN
        ('MADRE', 'PADRE', 'TUTOR_LEGAL', 'OTRO_RESPONSABLE', 'SIN_DETERMINAR')),
    CONSTRAINT fk_c4_sobre FOREIGN KEY (solicitud_id, escuela_id, familia_id, tipo)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, tipo),
    CONSTRAINT fk_c4_estado FOREIGN KEY (solicitud_id, escuela_id, familia_id, estado)
        REFERENCES gestion_patin.solicitud_familiar(id, escuela_id, familia_id, estado) ON UPDATE CASCADE,
    CONSTRAINT fk_c4_tutor FOREIGN KEY (escuela_id, familia_id, tutor_id)
        REFERENCES gestion_patin.tutor(escuela_id, familia_id, id),
    CONSTRAINT fk_c4_vinculo FOREIGN KEY (escuela_id, familia_id, deportista_id)
        REFERENCES gestion_patin.familia_deportista(escuela_id, familia_id, deportista_id),
    CONSTRAINT uq_c4_alcance UNIQUE (solicitud_id, escuela_id, familia_id)
);

CREATE UNIQUE INDEX uq_c4_par_abierto ON gestion_patin.solicitud_responsabilidad
    (escuela_id, familia_id, tutor_id, deportista_id) WHERE estado IN ('PENDIENTE', 'OBSERVADA');

CREATE TABLE gestion_patin.solicitud_responsabilidad_clave (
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
    CONSTRAINT fk_c4_clave_solicitud FOREIGN KEY (solicitud_id, escuela_id, familia_id)
        REFERENCES gestion_patin.solicitud_responsabilidad(solicitud_id, escuela_id, familia_id),
    CONSTRAINT fk_c4_clave_actor FOREIGN KEY (solicitante_id, familia_id)
        REFERENCES gestion_patin.usuario(id, familia_id),
    CONSTRAINT ck_c4_clave_vigencia CHECK (vence_en > creada_en AND vence_en <= creada_en + interval '8760 hours'),
    CONSTRAINT ck_c4_clave_respuesta CHECK (
        (respuesta_http = 201 AND respuesta_estado = 'PENDIENTE')
        OR (respuesta_http = 200 AND respuesta_estado IN ('PENDIENTE', 'OBSERVADA')))
);
CREATE INDEX ix_c4_clave_presupuesto ON gestion_patin.solicitud_responsabilidad_clave(escuela_id, familia_id, vence_en);

-- Lee solo el alcance y los estados; no proyecta datos personales.
CREATE FUNCTION gestion_patin.c4_referencias_elegibles(p_e uuid, p_f uuid, p_t uuid, p_d uuid)
RETURNS boolean LANGUAGE sql STABLE STRICT
SET search_path = pg_catalog, pg_temp AS $$
    SELECT EXISTS (
        SELECT 1 FROM gestion_patin.familia_deportista fd
        JOIN gestion_patin.deportista d ON d.escuela_id = fd.escuela_id AND d.id = fd.deportista_id AND d.activo
        JOIN gestion_patin.tutor t ON t.escuela_id = fd.escuela_id AND t.familia_id = fd.familia_id
            AND t.id = p_t AND t.activo
        WHERE fd.escuela_id = p_e AND fd.familia_id = p_f AND fd.deportista_id = p_d AND fd.estado = 'ACTIVO'
    );
$$;

-- La misma fila serializa altas, cambios, cuotas y alias de C4 para todas las cuentas de la familia.
-- El servicio configura lock_timeout antes de invocar cualquier mutación.
CREATE FUNCTION gestion_patin.c4_bloquear_familia(p_e uuid, p_f uuid, p_u uuid)
RETURNS boolean LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    PERFORM 1
      FROM gestion_patin.familia f JOIN gestion_patin.escuela e ON e.id = f.escuela_id AND e.activa
     WHERE f.escuela_id = p_e AND f.id = p_f AND f.activa AND EXISTS (
         SELECT 1 FROM gestion_patin.usuario u
          WHERE u.escuela_id = p_e AND u.familia_id = p_f AND u.id = p_u AND u.rol = 'FAMILIA' AND u.activo)
     FOR UPDATE OF f;
    RETURN FOUND;
END;
$$;

CREATE FUNCTION gestion_patin.c4_crear_solicitud(
    p_e uuid, p_f uuid, p_u uuid, p_t uuid, p_d uuid, p_tipo text, p_clave uuid, p_huella text,
    p_tope_abiertas integer, p_tope_claves integer, p_dias integer
) RETURNS TABLE (codigo text, id uuid, estado text, http integer)
LANGUAGE plpgsql STRICT SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_ahora timestamptz;
    v_replay gestion_patin.solicitud_responsabilidad_clave%ROWTYPE;
    v_abierta gestion_patin.solicitud_responsabilidad%ROWTYPE;
BEGIN
    -- Límites físicos en el único escritor del registro técnico; no dependen de configuración externa.
    IF p_tope_abiertas NOT BETWEEN 1 AND 100 OR p_tope_claves NOT BETWEEN 1 AND 1000 OR p_dias NOT BETWEEN 1 AND 365 THEN
        RAISE EXCEPTION 'Límites de C4 inválidos' USING ERRCODE = '22023';
    END IF;
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    v_ahora := clock_timestamp();
    SELECT k.* INTO v_replay FROM gestion_patin.solicitud_responsabilidad_clave k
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
    IF NOT gestion_patin.c4_referencias_elegibles(p_e, p_f, p_t, p_d) THEN
        RETURN QUERY SELECT 'SOLICITUD_NO_ENCONTRADA'::text, NULL::uuid, NULL::text, 404;
        RETURN;
    END IF;

    SELECT r.* INTO v_abierta FROM gestion_patin.solicitud_responsabilidad r
     WHERE r.escuela_id = p_e AND r.familia_id = p_f AND r.tutor_id = p_t AND r.deportista_id = p_d
       AND r.estado IN ('PENDIENTE', 'OBSERVADA');
    IF v_abierta.solicitud_id IS NOT NULL AND v_abierta.tipo_declarado <> p_tipo THEN
        RETURN QUERY SELECT 'SOLICITUD_ABIERTA_DUPLICADA'::text, NULL::uuid, NULL::text, 409;
        RETURN;
    END IF;
    IF v_abierta.solicitud_id IS NULL AND EXISTS (
        SELECT 1 FROM gestion_patin.tutor_deportista td
         WHERE td.escuela_id = p_e AND td.familia_id = p_f AND td.tutor_id = p_t AND td.deportista_id = p_d AND td.cerrado_en IS NULL
    ) THEN
        RETURN QUERY SELECT 'RESPONSABILIDAD_YA_VIGENTE'::text, NULL::uuid, NULL::text, 409;
        RETURN;
    END IF;

    DELETE FROM gestion_patin.solicitud_responsabilidad_clave k
     WHERE k.escuela_id = p_e AND k.familia_id = p_f AND k.vence_en <= v_ahora;
    IF (SELECT count(*) FROM gestion_patin.solicitud_responsabilidad_clave k
        WHERE k.escuela_id = p_e AND k.familia_id = p_f) >= p_tope_claves THEN
        RETURN QUERY SELECT 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO'::text, NULL::uuid, NULL::text, 429;
        RETURN;
    END IF;
    IF v_abierta.solicitud_id IS NOT NULL THEN
        codigo := 'EXISTENTE'; id := v_abierta.solicitud_id; estado := v_abierta.estado; http := 200;
    ELSE
        IF (SELECT count(*) FROM gestion_patin.solicitud_responsabilidad r
            WHERE r.escuela_id = p_e AND r.familia_id = p_f AND r.estado IN ('PENDIENTE', 'OBSERVADA')) >= p_tope_abiertas THEN
            RETURN QUERY SELECT 'TOPE_SOLICITUDES_ALCANZADO'::text, NULL::uuid, NULL::text, 409;
            RETURN;
        END IF;
        INSERT INTO gestion_patin.solicitud_familiar(escuela_id, familia_id, solicitante_id, tipo)
            VALUES (p_e, p_f, p_u, 'RESPONSABILIDAD') RETURNING solicitud_familiar.id INTO id;
        INSERT INTO gestion_patin.solicitud_responsabilidad(solicitud_id, escuela_id, familia_id, tutor_id, deportista_id, tipo_declarado)
            VALUES (id, p_e, p_f, p_t, p_d, p_tipo);
        codigo := 'CREADA'; estado := 'PENDIENTE'; http := 201;
    END IF;
    INSERT INTO gestion_patin.solicitud_responsabilidad_clave
        (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http, creada_en, vence_en)
        VALUES (p_e, p_f, p_u, p_clave, p_huella, id, estado, http, v_ahora, v_ahora + interval '24 hours' * p_dias);
    RETURN NEXT;
END;
$$;

-- p_tipo nulo representa retiro; las referencias nunca pueden cambiar.
CREATE FUNCTION gestion_patin.c4_transicionar_solicitud(
    p_e uuid, p_f uuid, p_u uuid, p_id uuid, p_v bigint, p_tipo text
) RETURNS text LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_registro record;
BEGIN
    IF NOT gestion_patin.c4_bloquear_familia(p_e, p_f, p_u) THEN
        RETURN 'SOLICITUD_NO_ENCONTRADA';
    END IF;
    SELECT s.version, s.estado, r.tutor_id, r.deportista_id INTO v_registro
      FROM gestion_patin.solicitud_familiar s JOIN gestion_patin.solicitud_responsabilidad r ON r.solicitud_id = s.id
     WHERE s.escuela_id = p_e AND s.familia_id = p_f AND s.id = p_id AND s.tipo = 'RESPONSABILIDAD';
    IF NOT FOUND THEN RETURN 'SOLICITUD_NO_ENCONTRADA'; END IF;
    IF v_registro.version IS DISTINCT FROM p_v THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF v_registro.estado NOT IN ('PENDIENTE', 'OBSERVADA') THEN RETURN 'ESTADO_INCOMPATIBLE'; END IF;
    IF p_tipo IS NOT NULL AND NOT gestion_patin.c4_referencias_elegibles(p_e, p_f, v_registro.tutor_id, v_registro.deportista_id) THEN
        RETURN 'SOLICITUD_NO_ENCONTRADA';
    END IF;
    UPDATE gestion_patin.solicitud_familiar s
       SET estado = CASE WHEN p_tipo IS NULL THEN 'CANCELADA' ELSE 'PENDIENTE' END,
           version = s.version + 1, motivo_codigo = NULL, motivo_detalle = NULL,
           resuelta_por = NULL, resuelta_en = NULL, actualizada_en = clock_timestamp()
     WHERE s.id = p_id AND s.escuela_id = p_e AND s.familia_id = p_f AND s.tipo = 'RESPONSABILIDAD'
       AND s.version = p_v AND s.estado = v_registro.estado;
    IF NOT FOUND THEN RETURN 'EDICION_DESACTUALIZADA'; END IF;
    IF p_tipo IS NOT NULL THEN
        UPDATE gestion_patin.solicitud_responsabilidad SET tipo_declarado = p_tipo WHERE solicitud_id = p_id;
    END IF;
    RETURN 'OK';
END;
$$;

REVOKE ALL ON gestion_patin.solicitud_responsabilidad, gestion_patin.solicitud_responsabilidad_clave FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_referencias_elegibles(uuid, uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_bloquear_familia(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_crear_solicitud(uuid, uuid, uuid, uuid, uuid, text, uuid, text, integer, integer, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.c4_transicionar_solicitud(uuid, uuid, uuid, uuid, bigint, text) FROM PUBLIC;
