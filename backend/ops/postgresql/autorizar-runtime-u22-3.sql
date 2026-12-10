-- Como banfield_schema_owner después de V32 y de los grants vigentes (autorizar-runtime-c1.sql y u22-1 incluidos).
-- U22-3: el runtime registra licencias, las transiciona y hace efectivo el cambio Federativa -> Nacional; el historial lo
-- escribe un trigger SECURITY DEFINER, así que el runtime solo lo lee. Sin DELETE ni TRUNCATE en ninguna de las dos tablas.
-- Sin este script falla también la apertura del trámite (V32 la condiciona a una licencia vigente que el runtime debe leer).
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.licencia, gestion_patin.licencia_historial FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.licencia, gestion_patin.licencia_historial TO banfield_runtime;
GRANT INSERT (escuela_id, deportista_id, temporada_id, tipo, situacion, reemplaza_a, actualizado_por)
    ON gestion_patin.licencia TO banfield_runtime;
-- PostgreSQL exige UPDATE en alguna columna para tomar el bloqueo de fila; estas son las que cambia una transición
-- (las fechas las fija el trigger).
GRANT UPDATE (estado, situacion, observaciones, version, actualizado_por) ON gestion_patin.licencia TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.licencia_historial',
                              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.licencia', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.licencia'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'deportista_id', 'temporada_id', 'tipo', 'situacion', 'reemplaza_a',
                                     'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'situacion', 'observaciones', 'version', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR (SELECT relowner FROM pg_class WHERE oid = 'gestion_patin.licencia_historial'::regclass)
          <> 'banfield_schema_owner'::regrole
       OR (SELECT proowner FROM pg_proc
           WHERE oid = 'gestion_patin.u22_registrar_historial_licencia()'::regprocedure)
          <> 'banfield_schema_owner'::regrole THEN
        RAISE EXCEPTION 'U22-3: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
