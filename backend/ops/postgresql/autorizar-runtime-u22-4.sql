-- Como banfield_schema_owner después de V38 y de los grants vigentes (autorizar-runtime-c1.sql y -u22-1.sql incluidos).
-- U22-4: el runtime abre y transiciona la presentación federativa del apto; el historial lo escribe un trigger SECURITY DEFINER,
-- así que el runtime solo lo lee. Sin DELETE ni TRUNCATE en ninguna de las dos tablas. El trigger de validación corre como el
-- runtime y llama a u22_exigir_condiciones_apto, que solo lee.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.apto_fisico, gestion_patin.apto_fisico_historial FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.apto_fisico, gestion_patin.apto_fisico_historial TO banfield_runtime;
GRANT INSERT (escuela_id, deportista_id, temporada_id, actualizado_por) ON gestion_patin.apto_fisico TO banfield_runtime;
-- Las columnas que cambia una transición; la foto del apto y las fechas las fija el trigger.
GRANT UPDATE (estado, documento_id, observaciones, version, actualizado_por) ON gestion_patin.apto_fisico TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.u22_exigir_condiciones_apto(uuid, uuid, uuid, uuid) TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.apto_fisico_historial',
                              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.apto_fisico', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.apto_fisico'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'deportista_id', 'temporada_id', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'documento_id', 'observaciones', 'version', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR (SELECT relowner FROM pg_class WHERE oid = 'gestion_patin.apto_fisico_historial'::regclass)
          <> 'banfield_schema_owner'::regrole
       OR (SELECT proowner FROM pg_proc WHERE oid = 'gestion_patin.u22_registrar_historial_apto()'::regprocedure)
          <> 'banfield_schema_owner'::regrole THEN
        RAISE EXCEPTION 'U22-4: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
