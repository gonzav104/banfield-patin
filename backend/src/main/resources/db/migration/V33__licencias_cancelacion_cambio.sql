-- U22-3b: cancelación administrativa de una solicitud de cambio Federativa -> Nacional todavía pendiente. La solicitud
-- cancelada se conserva (situación CANCELADA, terminal) con su motivo e historial; la Federativa sigue vigente y el cambio
-- puede volver a pedirse. Sin cambios de concesiones: el runtime ya actualiza situacion y observaciones (u22-3).

ALTER TABLE gestion_patin.licencia
    DROP CONSTRAINT ck_licencia_situacion,
    ADD CONSTRAINT ck_licencia_situacion
        CHECK (situacion IN ('VIGENTE', 'PENDIENTE_REEMPLAZO', 'REEMPLAZADA', 'CANCELADA')),
    ADD CONSTRAINT ck_licencia_cancelada_con_motivo
        CHECK (situacion <> 'CANCELADA' OR coalesce(btrim(observaciones), '') <> '');

-- Una licencia se reemplaza a lo sumo una vez, pero una solicitud cancelada no cuenta: el cambio se puede volver a pedir.
DROP INDEX gestion_patin.uq_licencia_reemplaza_a;
CREATE UNIQUE INDEX uq_licencia_reemplaza_a
    ON gestion_patin.licencia (reemplaza_a) WHERE reemplaza_a IS NOT NULL AND situacion <> 'CANCELADA';

COMMENT ON COLUMN gestion_patin.licencia.situacion IS
    'VIGENTE (una por deportista y temporada), PENDIENTE_REEMPLAZO (cambio Federativa -> Nacional en curso), REEMPLAZADA o CANCELADA (solicitud de cambio cancelada por ADMIN).';

-- Mismo cuerpo que V32 más la transición PENDIENTE_REEMPLAZO -> CANCELADA y CANCELADA como terminal.
CREATE OR REPLACE FUNCTION gestion_patin.u22_validar_licencia() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    IF NEW.actualizado_por IS NULL OR NOT EXISTS (
            SELECT 1 FROM gestion_patin.usuario u
            WHERE u.id = NEW.actualizado_por AND u.escuela_id = NEW.escuela_id AND u.rol = 'ADMIN' AND u.activo) THEN
        RAISE EXCEPTION 'U22_ACTOR_NO_ADMIN' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'PENDIENTE' OR NEW.version <> 0 OR NEW.tipo IS NULL OR NEW.tipo NOT IN ('FEDERATIVA', 'NACIONAL')
           OR NEW.numero IS NOT NULL OR NEW.documento_solicitud_id IS NOT NULL
           OR NEW.fecha_solicitud IS NOT NULL OR NEW.fecha_aprobacion IS NOT NULL
           OR NEW.situacion NOT IN ('VIGENTE', 'PENDIENTE_REEMPLAZO') THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        -- Una segunda vigente la rechaza el índice único uq_licencia_vigente (no este trigger, que en una carrera no ve la fila
        -- sin confirmar de la otra transacción): así ON CONFLICT DO NOTHING resuelve la carrera sin error. Toda temporada con
        -- alguna licencia tiene siempre exactamente una vigente (trigger diferido), así que el índice basta.
        IF NEW.situacion = 'VIGENTE' AND NEW.reemplaza_a IS NOT NULL THEN
            RAISE EXCEPTION 'U22_ALTA_INVALIDA' USING ERRCODE = '23514';
        END IF;
        IF NEW.situacion = 'PENDIENTE_REEMPLAZO' AND (NEW.tipo <> 'NACIONAL' OR NOT EXISTS (
                SELECT 1 FROM gestion_patin.licencia l
                WHERE l.id = NEW.reemplaza_a AND l.escuela_id = NEW.escuela_id AND l.deportista_id = NEW.deportista_id
                  AND l.temporada_id = NEW.temporada_id AND l.situacion = 'VIGENTE' AND l.tipo = 'FEDERATIVA')) THEN
            RAISE EXCEPTION 'U22_CAMBIO_NO_PERMITIDO' USING ERRCODE = '23514';
        END IF;
        NEW.creado_en := now();
        NEW.actualizado_en := now();
        RETURN NEW;
    END IF;
    IF NEW.id <> OLD.id OR NEW.escuela_id <> OLD.escuela_id OR NEW.deportista_id <> OLD.deportista_id
       OR NEW.temporada_id <> OLD.temporada_id OR NEW.tipo IS DISTINCT FROM OLD.tipo
       OR NEW.reemplaza_a IS DISTINCT FROM OLD.reemplaza_a OR NEW.creado_en <> OLD.creado_en
       OR NEW.numero IS DISTINCT FROM OLD.numero OR NEW.documento_solicitud_id IS DISTINCT FROM OLD.documento_solicitud_id THEN
        RAISE EXCEPTION 'U22_IDENTIDAD_INMUTABLE' USING ERRCODE = '23514';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN
        RAISE EXCEPTION 'U22_VERSION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF (NEW.estado <> OLD.estado) = (NEW.situacion <> OLD.situacion) THEN
        -- Cada escritura cambia el estado o la situación, nunca ambos ni ninguno.
        RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
    END IF;
    IF NEW.estado <> OLD.estado THEN
        IF OLD.situacion IN ('REEMPLAZADA', 'CANCELADA') OR NOT ((OLD.estado, NEW.estado) IN (
                ('PENDIENTE', 'SOLICITADA'),
                ('SOLICITADA', 'APROBADA'),
                ('SOLICITADA', 'OBSERVADA'),
                ('OBSERVADA', 'SOLICITADA'))) THEN
            RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
        NEW.fecha_solicitud := CASE WHEN NEW.estado = 'SOLICITADA' THEN current_date ELSE OLD.fecha_solicitud END;
        NEW.fecha_aprobacion := CASE WHEN NEW.estado = 'APROBADA' THEN current_date ELSE OLD.fecha_aprobacion END;
    ELSE
        IF OLD.situacion = 'VIGENTE' AND NEW.situacion = 'REEMPLAZADA' THEN
            IF NOT EXISTS (
                    SELECT 1 FROM gestion_patin.licencia l
                    WHERE l.reemplaza_a = OLD.id AND l.situacion = 'PENDIENTE_REEMPLAZO' AND l.estado = 'APROBADA') THEN
                RAISE EXCEPTION 'U22_REEMPLAZO_PREMATURO' USING ERRCODE = '23514';
            END IF;
        ELSIF OLD.situacion = 'PENDIENTE_REEMPLAZO' AND NEW.situacion = 'VIGENTE' THEN
            IF OLD.estado <> 'APROBADA' OR NOT EXISTS (
                    SELECT 1 FROM gestion_patin.licencia l
                    WHERE l.id = OLD.reemplaza_a AND l.situacion = 'REEMPLAZADA') THEN
                RAISE EXCEPTION 'U22_REEMPLAZO_PREMATURO' USING ERRCODE = '23514';
            END IF;
        ELSIF OLD.situacion = 'PENDIENTE_REEMPLAZO' AND NEW.situacion = 'CANCELADA' THEN
            -- Solo una solicitud de cambio todavía no presentada a la federación (PENDIENTE). El motivo lo exige
            -- ck_licencia_cancelada_con_motivo; el pago lo controla el servicio y U22-7a lo lleva a la base.
            IF OLD.estado <> 'PENDIENTE' THEN
                RAISE EXCEPTION 'U22_CANCELACION_NO_PERMITIDA' USING ERRCODE = '23514';
            END IF;
        ELSE
            RAISE EXCEPTION 'U22_TRANSICION_INVALIDA' USING ERRCODE = '23514';
        END IF;
    END IF;
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;


-- Mismo cuerpo que V32, salvo que la cancelación conserva su motivo en el historial.
CREATE OR REPLACE FUNCTION gestion_patin.u22_registrar_historial_licencia() RETURNS trigger
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS $$
BEGIN
    INSERT INTO gestion_patin.licencia_historial
        (escuela_id, licencia_id, estado_anterior, estado_nuevo, situacion_anterior, situacion_nueva, actor_id, observacion,
         ocurrido_en)
    -- Un reemplazo no lleva observación (la que conserva la licencia es la de su último cambio de estado); una cancelación
    -- lleva su motivo.
    VALUES (NEW.escuela_id, NEW.id, CASE WHEN TG_OP = 'UPDATE' THEN OLD.estado END, NEW.estado,
            CASE WHEN TG_OP = 'UPDATE' THEN OLD.situacion END, NEW.situacion, NEW.actualizado_por,
            CASE WHEN TG_OP = 'UPDATE' AND NEW.situacion <> OLD.situacion AND NEW.situacion <> 'CANCELADA' THEN NULL
                 ELSE NEW.observaciones END,
            NEW.actualizado_en);
    RETURN NULL;
END;
$$;

