-- U21-bis/C5-5: un cambio efectivo de identidad deja viejas las revisiones del DNI. Aditiva: no modifica datos ni
-- migraciones previas. Flyway ejecuta la migración en su propia transacción.
--
-- Avanza la versión de las copias vigentes del DNI de esa persona que no están APROBADO (las ya pendientes incluidas), para
-- cualquier camino que escriba la identidad. Las APROBADO las devuelve a CARGADO (version + 1 y auditoría) quien aplica el
-- cambio: los resolutores de V27/V29 y la edición ADMIN.
--
-- Primero bloquea TODAS las vigentes (orden persona -> documento, el de cargas y resolutores): una revisión en curso termina
-- antes y la sentencia siguiente de quien aplica el cambio ya ve su aprobación; una revisión posterior espera y recibe 409.
-- SECURITY INVOKER: la identidad solo la escriben el runtime (con UPDATE sobre documento) y los resolutores (propietario).
CREATE FUNCTION gestion_patin.versionar_dni_por_cambio_de_identidad() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF TG_TABLE_NAME = 'deportista' THEN
        PERFORM 1 FROM gestion_patin.documento d
        WHERE d.escuela_id = NEW.escuela_id AND d.deportista_id = NEW.id AND d.vigente
          AND d.tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO')
        ORDER BY d.id FOR UPDATE;
        UPDATE gestion_patin.documento d SET version = d.version + 1
        WHERE d.escuela_id = NEW.escuela_id AND d.deportista_id = NEW.id AND d.vigente
          AND d.tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO') AND d.estado <> 'APROBADO';
    ELSE
        PERFORM 1 FROM gestion_patin.documento d
        WHERE d.escuela_id = NEW.escuela_id AND d.tutor_id = NEW.id AND d.vigente
          AND d.tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO')
        ORDER BY d.id FOR UPDATE;
        UPDATE gestion_patin.documento d SET version = d.version + 1
        WHERE d.escuela_id = NEW.escuela_id AND d.tutor_id = NEW.id AND d.vigente
          AND d.tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO') AND d.estado <> 'APROBADO';
    END IF;
    RETURN NULL;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.versionar_dni_por_cambio_de_identidad() FROM PUBLIC;

CREATE TRIGGER trg_deportista_versionar_dni
    AFTER UPDATE OF nombre, apellido, dni, cuil, fecha_nacimiento ON gestion_patin.deportista
    FOR EACH ROW
    WHEN (ROW(OLD.nombre, OLD.apellido, OLD.dni, OLD.cuil, OLD.fecha_nacimiento)
        IS DISTINCT FROM ROW(NEW.nombre, NEW.apellido, NEW.dni, NEW.cuil, NEW.fecha_nacimiento))
    EXECUTE FUNCTION gestion_patin.versionar_dni_por_cambio_de_identidad();

CREATE TRIGGER trg_tutor_versionar_dni
    AFTER UPDATE OF nombre, apellido, dni ON gestion_patin.tutor
    FOR EACH ROW
    WHEN (ROW(OLD.nombre, OLD.apellido, OLD.dni) IS DISTINCT FROM ROW(NEW.nombre, NEW.apellido, NEW.dni))
    EXECUTE FUNCTION gestion_patin.versionar_dni_por_cambio_de_identidad();
