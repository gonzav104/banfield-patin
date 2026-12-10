-- U22-2: ADMIN revisa la solicitud de licencia y el certificado WADA (decisión del responsable, 2026-12-10). Al aprobar un
-- WADA registra su fecha de emisión y la de vencimiento: el checklist federativo respeta su vigencia real. Las fechas son
-- exclusivas del WADA, se fijan en la misma sentencia que lo aprueba y después no cambian (una observación posterior las
-- conserva). El vencimiento usa la columna `fecha_vencimiento` de V1, que hasta ahora ningún flujo escribía.
-- Aditiva: no cambia los metadatos del apto (V17). Un documento existente con `fecha_vencimiento` haría fallar el CHECK: se
-- corrige a mano, nunca se rellena.

ALTER TABLE gestion_patin.documento
    ADD COLUMN fecha_emision_wada date,
    ADD CONSTRAINT ck_documento_wada_fechas CHECK (
        (tipo <> 'CERTIFICADO_WADA' AND fecha_emision_wada IS NULL AND fecha_vencimiento IS NULL)
        OR (tipo = 'CERTIFICADO_WADA' AND num_nonnulls(fecha_emision_wada, fecha_vencimiento) = 0 AND estado <> 'APROBADO')
        OR (tipo = 'CERTIFICADO_WADA' AND num_nonnulls(fecha_emision_wada, fecha_vencimiento) = 2
            AND fecha_emision_wada >= DATE '2000-01-01' AND fecha_vencimiento > fecha_emision_wada));

CREATE FUNCTION gestion_patin.u22_proteger_fechas_wada() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, gestion_patin AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF num_nonnulls(NEW.fecha_emision_wada, NEW.fecha_vencimiento) > 0 THEN
            RAISE EXCEPTION USING ERRCODE = '23514', MESSAGE = 'U22_FECHAS_WADA_NO_EDITABLES';
        END IF;
        RETURN NEW;
    END IF;
    IF ROW(NEW.fecha_emision_wada, NEW.fecha_vencimiento) IS DISTINCT FROM ROW(OLD.fecha_emision_wada, OLD.fecha_vencimiento) THEN
        IF OLD.estado <> 'CARGADO' OR NEW.estado <> 'APROBADO' OR NOT OLD.vigente OR NOT NEW.vigente
           OR num_nonnulls(OLD.fecha_emision_wada, OLD.fecha_vencimiento) > 0 THEN
            RAISE EXCEPTION USING ERRCODE = '23514', MESSAGE = 'U22_FECHAS_WADA_NO_EDITABLES';
        END IF;
        IF NEW.fecha_emision_wada > current_date THEN
            RAISE EXCEPTION USING ERRCODE = '23514', MESSAGE = 'U22_FECHA_EMISION_WADA_FUTURA';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_documento_fechas_wada BEFORE INSERT OR UPDATE ON gestion_patin.documento
    FOR EACH ROW EXECUTE FUNCTION gestion_patin.u22_proteger_fechas_wada();

REVOKE ALL ON FUNCTION gestion_patin.u22_proteger_fechas_wada() FROM PUBLIC;
