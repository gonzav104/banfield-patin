-- Como banfield_schema_owner después de V31 y de los grants vigentes (autorizar-runtime-c1.sql incluido).
-- U22-1: el runtime abre y transiciona trámites de empadronamiento; el historial lo escribe un trigger SECURITY DEFINER,
-- así que el runtime solo lo lee. Sin DELETE ni TRUNCATE en ninguna de las dos tablas.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.empadronamiento, gestion_patin.empadronamiento_historial FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.empadronamiento, gestion_patin.empadronamiento_historial TO banfield_runtime;
GRANT INSERT (escuela_id, deportista_id, temporada_id, actualizado_por) ON gestion_patin.empadronamiento
    TO banfield_runtime;
-- PostgreSQL exige UPDATE en alguna columna para tomar el bloqueo de fila; estas son las que cambia una transición
-- (las fechas las fija el trigger).
GRANT UPDATE (estado, observaciones, version, actualizado_por) ON gestion_patin.empadronamiento TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.empadronamiento_historial',
                              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.empadronamiento', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.empadronamiento'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'deportista_id', 'temporada_id', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'observaciones', 'version', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR (SELECT relowner FROM pg_class WHERE oid = 'gestion_patin.empadronamiento_historial'::regclass)
          <> 'banfield_schema_owner'::regrole
       OR (SELECT proowner FROM pg_proc
           WHERE oid = 'gestion_patin.u22_registrar_historial_empadronamiento()'::regprocedure)
          <> 'banfield_schema_owner'::regrole THEN
        RAISE EXCEPTION 'U22-1: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
