-- U22-7a (cierre): el pago bloquea su comprobante. Tras bloquear la licencia, el trigger del pago toma el comprobante FOR SHARE:
-- ningún cambio de estado o de vigencia del comprobante se intercala entre su validación y el registro del pago, y el cambio
-- espera a que el pago confirme. Mismo orden que el servicio (licencia, luego comprobante); la revisión documental solo toma el
-- documento, así que no hay ciclo. Un comprobante que más adelante deje de ser válido no borra el pago: el checklist federativo
-- deja de dar por cumplido el requisito económico (docs/U22-EMPADRONAMIENTO.md §8).

CREATE OR REPLACE FUNCTION gestion_patin.u22_validar_pago_licencia() RETURNS trigger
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
              AND d.vigente AND d.estado IN ('CARGADO', 'APROBADO')
            FOR SHARE) THEN
        RAISE EXCEPTION 'U22_COMPROBANTE_INVALIDO' USING ERRCODE = '23514';
    END IF;
    NEW.registrado_en := now();
    RETURN NEW;
END
$$;
