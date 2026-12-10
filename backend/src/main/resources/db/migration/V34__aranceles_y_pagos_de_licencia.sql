-- U22-7a: aranceles por temporada y tipo de licencia, importe congelado en cada licencia y un único pago completo por licencia,
-- registrado por ADMIN con su comprobante. Sin pagos parciales, cuotas, financiación ni pasarelas. La licencia queda pagada solo
-- con su pago registrado; entonces deja de poder cancelarse (U22-3b) y recién entonces un cambio Federativa -> Nacional se hace
-- efectivo. Concesiones del runtime: ops/postgresql/autorizar-runtime-u22-7a.sql.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gestion_patin.licencia) THEN
        RAISE EXCEPTION 'V34 espera la tabla licencia vacía (U22 no se desplegó): congelar importes exige revisar los datos';
    END IF;
END
$$;

-- ---------------------------------------------------------------------------------------------------------------------------
-- Aranceles: uno por temporada y tipo. Un cambio de importe no toca las licencias ya registradas (llevan el suyo congelado).
-- ---------------------------------------------------------------------------------------------------------------------------
CREATE TABLE gestion_patin.arancel_licencia (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id      uuid NOT NULL,
    temporada_id    uuid NOT NULL,
    tipo            varchar(25) NOT NULL,
    importe         numeric(12, 2) NOT NULL,
    version         bigint NOT NULL DEFAULT 0,
    actualizado_por uuid NOT NULL,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    actualizado_en  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_arancel_tipo CHECK (tipo IN ('FEDERATIVA', 'NACIONAL')),
    CONSTRAINT ck_arancel_importe CHECK (importe > 0),
    CONSTRAINT ck_arancel_version CHECK (version >= 0),
    CONSTRAINT uq_arancel_temporada_tipo UNIQUE (temporada_id, tipo),
    CONSTRAINT fk_arancel_temporada
        FOREIGN KEY (temporada_id, escuela_id) REFERENCES gestion_patin.temporada(id, escuela_id),
    CONSTRAINT fk_arancel_actor
        FOREIGN KEY (actualizado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id)
);

CREATE FUNCTION gestion_patin.u22_validar_arancel() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.version <> 0 THEN
            RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
        END IF;
    ELSE
        IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.temporada_id <> OLD.temporada_id
           OR NEW.tipo <> OLD.tipo OR NEW.creado_en <> OLD.creado_en THEN
            RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
        END IF;
        IF NEW.version <> OLD.version + 1 THEN
            RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
        END IF;
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_arancel_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.arancel_licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_arancel();
CREATE TRIGGER trg_arancel_sin_borrado
    BEFORE DELETE ON gestion_patin.arancel_licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();
CREATE TRIGGER trg_arancel_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.arancel_licencia
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

-- ---------------------------------------------------------------------------------------------------------------------------
-- Importe congelado: lo fija la base al registrar la licencia (el del arancel de su temporada y tipo) y no cambia más. Sin
-- arancel configurado no se registra la licencia.
-- ---------------------------------------------------------------------------------------------------------------------------
ALTER TABLE gestion_patin.licencia
    ADD COLUMN importe numeric(12, 2) NOT NULL,
    ADD CONSTRAINT ck_licencia_importe CHECK (importe > 0);

COMMENT ON COLUMN gestion_patin.licencia.importe IS
    'Importe completo de la licencia, congelado al registrarla desde arancel_licencia (U22-7a).';

-- ---------------------------------------------------------------------------------------------------------------------------
-- Comprobantes: un tipo de documento propio del deportista. Las familias no lo cargan (la carga familiar tiene su lista
-- cerrada de tipos y ck_operacion_tipo no lo incluye).
-- ---------------------------------------------------------------------------------------------------------------------------
ALTER TABLE gestion_patin.documento
    DROP CONSTRAINT ck_documento_tipo,
    ADD CONSTRAINT ck_documento_tipo CHECK (tipo IN (
        'DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO', 'APTO_FISICO',
        'SOLICITUD_LICENCIA', 'CERTIFICADO_WADA', 'OTRO', 'COMPROBANTE_PAGO_LICENCIA')),
    DROP CONSTRAINT ck_documento_tipo_propietario,
    ADD CONSTRAINT ck_documento_tipo_propietario CHECK (
        (tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA', 'CERTIFICADO_WADA',
                  'COMPROBANTE_PAGO_LICENCIA') AND deportista_id IS NOT NULL)
        OR (tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO') AND tutor_id IS NOT NULL)
        OR tipo IN ('OTRO', 'APTO_FISICO'));

-- ---------------------------------------------------------------------------------------------------------------------------
-- Pagos: uno solo por licencia, por su importe completo, con un comprobante que no respalda otro pago. Inmutable.
-- ---------------------------------------------------------------------------------------------------------------------------
CREATE TABLE gestion_patin.pago_licencia (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id      uuid NOT NULL,
    licencia_id     uuid NOT NULL,
    importe         numeric(12, 2) NOT NULL,
    fecha_pago      date NOT NULL,
    comprobante_id  uuid NOT NULL,
    registrado_por  uuid NOT NULL,
    registrado_en   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_pago_importe CHECK (importe > 0),
    CONSTRAINT uq_pago_licencia UNIQUE (licencia_id),
    CONSTRAINT uq_pago_comprobante UNIQUE (comprobante_id),
    CONSTRAINT fk_pago_licencia
        FOREIGN KEY (licencia_id, escuela_id) REFERENCES gestion_patin.licencia(id, escuela_id),
    CONSTRAINT fk_pago_comprobante
        FOREIGN KEY (comprobante_id) REFERENCES gestion_patin.documento(id),
    CONSTRAINT fk_pago_actor
        FOREIGN KEY (registrado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id)
);

CREATE FUNCTION gestion_patin.u22_validar_pago_licencia() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_licencia gestion_patin.licencia%ROWTYPE;
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.registrado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    -- Mismo bloqueo que toman la cancelación y la efectivización: un pago y una cancelación simultáneos se serializan.
    SELECT * INTO v_licencia FROM gestion_patin.licencia
    WHERE id = NEW.licencia_id AND escuela_id = NEW.escuela_id
    FOR NO KEY UPDATE;
    IF NOT FOUND OR v_licencia.situacion NOT IN ('VIGENTE', 'PENDIENTE_REEMPLAZO') THEN
        RAISE EXCEPTION 'U22_PAGO_NO_PERMITIDO' USING ERRCODE = '23514';
    END IF;
    -- Pago único y completo: el importe es el congelado en la licencia.
    NEW.importe := v_licencia.importe;
    IF NEW.fecha_pago > current_date THEN
        RAISE EXCEPTION 'U22_FECHA_PAGO_FUTURA' USING ERRCODE = '23514';
    END IF;
    IF NOT EXISTS (
            SELECT 1 FROM gestion_patin.documento d
            WHERE d.id = NEW.comprobante_id AND d.escuela_id = NEW.escuela_id
              AND d.deportista_id = v_licencia.deportista_id AND d.tipo = 'COMPROBANTE_PAGO_LICENCIA'
              AND d.vigente AND d.estado IN ('CARGADO', 'APROBADO')) THEN
        RAISE EXCEPTION 'U22_COMPROBANTE_INVALIDO' USING ERRCODE = '23514';
    END IF;
    NEW.registrado_en := now();
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_pago_licencia_validar
    BEFORE INSERT ON gestion_patin.pago_licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_pago_licencia();
CREATE TRIGGER trg_pago_licencia_inmutable
    BEFORE UPDATE OR DELETE ON gestion_patin.pago_licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();
CREATE TRIGGER trg_pago_licencia_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.pago_licencia
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

-- ---------------------------------------------------------------------------------------------------------------------------
-- La licencia y su pago: importe congelado al registrarla, sin cancelación con pago registrado y sin cambio efectivo sin pago.
-- ---------------------------------------------------------------------------------------------------------------------------
CREATE FUNCTION gestion_patin.u22_licencia_importe_y_pago() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_importe numeric(12, 2);
BEGIN
    IF TG_OP = 'INSERT' THEN
        SELECT a.importe INTO v_importe FROM gestion_patin.arancel_licencia a
        WHERE a.escuela_id = NEW.escuela_id AND a.temporada_id = NEW.temporada_id AND a.tipo = NEW.tipo;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'U22_ARANCEL_NO_CONFIGURADO' USING ERRCODE = '23514';
        END IF;
        NEW.importe := v_importe;
        RETURN NEW;
    END IF;
    IF NEW.importe IS DISTINCT FROM OLD.importe THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.situacion = 'CANCELADA' AND OLD.situacion <> 'CANCELADA'
       AND EXISTS (SELECT 1 FROM gestion_patin.pago_licencia p WHERE p.licencia_id = OLD.id) THEN
        RAISE EXCEPTION 'U22_CANCELACION_NO_PERMITIDA' USING ERRCODE = '23514';
    END IF;
    IF OLD.situacion = 'PENDIENTE_REEMPLAZO' AND NEW.situacion = 'VIGENTE'
       AND NOT EXISTS (SELECT 1 FROM gestion_patin.pago_licencia p WHERE p.licencia_id = OLD.id) THEN
        RAISE EXCEPTION 'U22_PAGO_REQUERIDO' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_licencia_importe_y_pago
    BEFORE INSERT OR UPDATE ON gestion_patin.licencia
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_licencia_importe_y_pago();

REVOKE ALL ON gestion_patin.arancel_licencia FROM PUBLIC;
REVOKE ALL ON gestion_patin.pago_licencia FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_arancel() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_pago_licencia() FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_licencia_importe_y_pago() FROM PUBLIC;
