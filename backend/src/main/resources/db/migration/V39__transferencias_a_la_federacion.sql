-- U22-7b (simplificada): marca de que el importe cobrado de una licencia se transfirió a la federación. Una marca vigente por
-- licencia pagada; el importe es el del pago (el congelado de la licencia), la fecha no es futura ni anterior al pago y la nota
-- es opcional (por ejemplo, la referencia a la carpeta de Drive donde el club guarda el comprobante). Sin comprobantes en el
-- sistema, sin transferencias agrupadas ni conciliación. Una marca errónea se anula con motivo (VIGENTE -> ANULADA, terminal) y
-- se registra de nuevo: las filas anuladas son el historial. Nada se borra. U22-7a no cambia.
-- Concesiones del runtime: ops/postgresql/autorizar-runtime-u22-7b.sql.

CREATE TABLE gestion_patin.transferencia_federacion (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    escuela_id          uuid NOT NULL,
    licencia_id         uuid NOT NULL,
    importe             numeric(12, 2) NOT NULL,
    fecha_transferencia date NOT NULL,
    nota                varchar(500),
    estado              varchar(10) NOT NULL DEFAULT 'VIGENTE',
    version             bigint NOT NULL DEFAULT 0,
    registrado_por      uuid NOT NULL,
    registrado_en       timestamptz NOT NULL DEFAULT now(),
    motivo_anulacion    varchar(500),
    anulado_por         uuid,
    anulado_en          timestamptz,
    CONSTRAINT ck_transferencia_estado CHECK (estado IN ('VIGENTE', 'ANULADA')),
    CONSTRAINT ck_transferencia_importe CHECK (importe > 0),
    CONSTRAINT ck_transferencia_version CHECK (version >= 0),
    CONSTRAINT ck_transferencia_nota CHECK (nota IS NULL OR btrim(nota) <> ''),
    CONSTRAINT ck_transferencia_anulacion CHECK (
        (estado = 'VIGENTE' AND motivo_anulacion IS NULL AND anulado_por IS NULL AND anulado_en IS NULL)
        OR (estado = 'ANULADA' AND motivo_anulacion IS NOT NULL AND btrim(motivo_anulacion) <> '' AND anulado_por IS NOT NULL
            AND anulado_en IS NOT NULL)),
    CONSTRAINT fk_transferencia_licencia
        FOREIGN KEY (licencia_id, escuela_id) REFERENCES gestion_patin.licencia(id, escuela_id),
    CONSTRAINT fk_transferencia_registrado_por
        FOREIGN KEY (registrado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id),
    CONSTRAINT fk_transferencia_anulado_por
        FOREIGN KEY (anulado_por, escuela_id) REFERENCES gestion_patin.usuario(id, escuela_id)
);

-- Una sola marca vigente por licencia: dos registros simultáneos se resuelven aquí.
CREATE UNIQUE INDEX uq_transferencia_vigente_por_licencia
    ON gestion_patin.transferencia_federacion (licencia_id) WHERE estado = 'VIGENTE';
CREATE INDEX ix_transferencia_licencia ON gestion_patin.transferencia_federacion (licencia_id, registrado_en);

COMMENT ON TABLE gestion_patin.transferencia_federacion IS
    'Transferencia a la federación del importe cobrado de una licencia (U22-7b). Una vigente por licencia; las anuladas se conservan.';

CREATE FUNCTION gestion_patin.u22_validar_transferencia_federacion() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_pago gestion_patin.pago_licencia%ROWTYPE;
    v_actor uuid;
BEGIN
    v_actor := CASE WHEN TG_OP = 'INSERT' THEN NEW.registrado_por ELSE NEW.anulado_por END;
    IF v_actor IS NULL OR NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = v_actor AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'VIGENTE' OR NEW.version <> 0 OR NEW.motivo_anulacion IS NOT NULL OR NEW.anulado_por IS NOT NULL
           OR NEW.anulado_en IS NOT NULL THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        -- Solo una licencia pagada, cualquiera sea hoy su situación (una reemplazada conserva su pago). El pago es inmutable.
        SELECT * INTO v_pago FROM gestion_patin.pago_licencia p
        WHERE p.licencia_id = NEW.licencia_id AND p.escuela_id = NEW.escuela_id;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'U22_TRANSFERENCIA_SIN_PAGO' USING ERRCODE = '23514';
        END IF;
        NEW.importe := v_pago.importe;
        IF NEW.fecha_transferencia > current_date OR NEW.fecha_transferencia < v_pago.fecha_pago THEN
            RAISE EXCEPTION 'U22_FECHA_TRANSFERENCIA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.registrado_en := now();
        RETURN NEW;
    END IF;
    -- Lo único que cambia es la anulación de una marca vigente; el resto es inmutable y la anulada es terminal.
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.licencia_id <> OLD.licencia_id
       OR NEW.importe <> OLD.importe OR NEW.fecha_transferencia <> OLD.fecha_transferencia
       OR NEW.nota IS DISTINCT FROM OLD.nota OR NEW.registrado_por <> OLD.registrado_por
       OR NEW.registrado_en <> OLD.registrado_en THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF OLD.estado <> 'VIGENTE' OR NEW.estado <> 'ANULADA' THEN
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    NEW.anulado_en := now();
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_transferencia_validar
    BEFORE INSERT OR UPDATE ON gestion_patin.transferencia_federacion
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_validar_transferencia_federacion();
CREATE TRIGGER trg_transferencia_sin_borrado
    BEFORE DELETE ON gestion_patin.transferencia_federacion
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();
CREATE TRIGGER trg_transferencia_sin_truncate
    BEFORE TRUNCATE ON gestion_patin.transferencia_federacion
    FOR EACH STATEMENT EXECUTE FUNCTION gestion_patin.u22_rechazar_borrado_federativo();

REVOKE ALL ON gestion_patin.transferencia_federacion FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.u22_validar_transferencia_federacion() FROM PUBLIC;
