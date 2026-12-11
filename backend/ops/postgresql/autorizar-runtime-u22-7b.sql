-- Como banfield_schema_owner después de V39 y de los grants vigentes (u22-7a incluido).
-- U22-7b: el runtime registra la marca de transferencia a la federación de una licencia pagada y la anula con motivo. Sin DELETE
-- ni TRUNCATE. El importe, las fechas de registro y de anulación y la validación las fija la base, no el runtime.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.transferencia_federacion FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.transferencia_federacion TO banfield_runtime;
GRANT INSERT (escuela_id, licencia_id, fecha_transferencia, nota, registrado_por)
    ON gestion_patin.transferencia_federacion TO banfield_runtime;
GRANT UPDATE (estado, motivo_anulacion, version, anulado_por) ON gestion_patin.transferencia_federacion TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.transferencia_federacion', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR NOT has_table_privilege('banfield_runtime', 'gestion_patin.pago_licencia', 'SELECT')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.transferencia_federacion'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'licencia_id', 'fecha_transferencia', 'nota', 'registrado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'motivo_anulacion', 'version', 'anulado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE')))) THEN
        RAISE EXCEPTION 'U22-7b: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
