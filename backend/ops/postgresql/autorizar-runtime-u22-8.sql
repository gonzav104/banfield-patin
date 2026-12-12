-- Como banfield_schema_owner después de V40 y de los grants vigentes.
-- U22-8: el runtime registra el envío asistido a la federación y su resolución. Sin DELETE ni TRUNCATE; las fechas y las
-- transiciones válidas las fija la base. Sin esta concesión fallan también las transiciones de empadronamiento y de apto, que
-- consultan si hay un envío abierto.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.envio_federativo FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.envio_federativo TO banfield_runtime;
GRANT INSERT (escuela_id, deportista_id, temporada_id, tramite, huella, observacion_inicio, iniciado_por, actualizado_por)
    ON gestion_patin.envio_federativo TO banfield_runtime;
GRANT UPDATE (estado, observacion_resolucion, version, actualizado_por) ON gestion_patin.envio_federativo TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.envio_federativo', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.envio_federativo'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'deportista_id', 'temporada_id', 'tramite', 'huella', 'observacion_inicio',
                                     'iniciado_por', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'observacion_resolucion', 'version', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE')))) THEN
        RAISE EXCEPTION 'U22-8: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
