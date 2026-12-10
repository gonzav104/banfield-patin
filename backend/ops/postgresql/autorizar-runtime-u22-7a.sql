-- Como banfield_schema_owner después de V34 y de los grants vigentes (u22-3 incluido).
-- U22-7a: el runtime configura aranceles (alta y cambio de importe) y registra el único pago de cada licencia. Sin DELETE ni
-- TRUNCATE; los pagos no se modifican. El importe de la licencia y el del pago los fija la base, no el runtime.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.arancel_licencia, gestion_patin.pago_licencia FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.arancel_licencia, gestion_patin.pago_licencia TO banfield_runtime;
GRANT INSERT (escuela_id, temporada_id, tipo, importe, actualizado_por) ON gestion_patin.arancel_licencia TO banfield_runtime;
GRANT UPDATE (importe, version, actualizado_por) ON gestion_patin.arancel_licencia TO banfield_runtime;
GRANT INSERT (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
    ON gestion_patin.pago_licencia TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.arancel_licencia', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.pago_licencia', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.arancel_licencia'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'temporada_id', 'tipo', 'importe', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('importe', 'version', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.pago_licencia'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'licencia_id', 'fecha_pago', 'comprobante_id', 'registrado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE')))
       OR has_column_privilege('banfield_runtime', 'gestion_patin.licencia', 'importe', 'INSERT, UPDATE') THEN
        RAISE EXCEPTION 'U22-7a: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
