-- Como banfield_schema_owner después de V44 y de autorizar-runtime-f6.sql.
-- F7: el runtime completa la cabecera y los responsables de la lista. Borra únicamente responsables (volver al
-- predeterminado del club); la cabecera no se borra.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.lista_cabecera, gestion_patin.lista_responsable FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.lista_cabecera, gestion_patin.lista_responsable TO banfield_runtime;
GRANT INSERT (competencia_id, escuela_id, organizador, categoria_encabezado, actualizado_por)
    ON gestion_patin.lista_cabecera TO banfield_runtime;
GRANT UPDATE (organizador, categoria_encabezado, version, actualizado_por, actualizado_en)
    ON gestion_patin.lista_cabecera TO banfield_runtime;
GRANT INSERT (escuela_id, competencia_id, funcion, apellido, nombre, dni, fecha_nacimiento, actualizado_por)
    ON gestion_patin.lista_responsable TO banfield_runtime;
GRANT UPDATE (apellido, nombre, dni, fecha_nacimiento, version, actualizado_por, actualizado_en)
    ON gestion_patin.lista_responsable TO banfield_runtime;
GRANT DELETE ON gestion_patin.lista_responsable TO banfield_runtime;
REVOKE ALL ON SEQUENCE gestion_patin.lista_responsable_version_seq FROM PUBLIC, banfield_runtime;
GRANT USAGE ON SEQUENCE gestion_patin.lista_responsable_version_seq TO banfield_runtime;

REVOKE ALL ON gestion_patin.lista_ajuste_categoria FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.lista_ajuste_categoria TO banfield_runtime;
GRANT INSERT (inscripcion_id, escuela_id, categoria, actualizado_por) ON gestion_patin.lista_ajuste_categoria
    TO banfield_runtime;
GRANT UPDATE (categoria, version, actualizado_por, actualizado_en) ON gestion_patin.lista_ajuste_categoria
    TO banfield_runtime;
-- La vista previa lee el nombre federativo de la escuela.
GRANT SELECT ON gestion_patin.escuela TO banfield_runtime;

-- F7-6: las versiones definitivas solo se agregan y se leen.
REVOKE ALL ON gestion_patin.lista_version FROM banfield_runtime;
GRANT SELECT ON gestion_patin.lista_version TO banfield_runtime;
GRANT INSERT (id, escuela_id, competencia_id, numero, revision, participantes, plantilla_sha256, storage_bucket,
              objeto_id, tamanio_bytes, sha256, confirmada_por) ON gestion_patin.lista_version TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.lista_ajuste_categoria',
                              'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.lista_ajuste_categoria'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND (has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'REFERENCES')
               OR (a.attname NOT IN ('inscripcion_id', 'escuela_id', 'categoria', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('categoria', 'version', 'actualizado_por', 'actualizado_en')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR has_table_privilege('banfield_runtime', 'gestion_patin.lista_cabecera', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.lista_responsable', 'TRUNCATE, REFERENCES, TRIGGER')
       OR has_sequence_privilege('banfield_runtime', 'gestion_patin.lista_responsable_version_seq', 'UPDATE')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.lista_version',
                              'UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_any_column_privilege('banfield_runtime', 'gestion_patin.lista_version', 'UPDATE')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.lista_cabecera'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND (has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'REFERENCES')
               OR (a.attname NOT IN ('competencia_id', 'escuela_id', 'organizador', 'categoria_encabezado', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('organizador', 'categoria_encabezado', 'version', 'actualizado_por', 'actualizado_en')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.lista_responsable'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND (has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'REFERENCES')
               OR (a.attname NOT IN ('escuela_id', 'competencia_id', 'funcion', 'apellido', 'nombre', 'dni',
                                     'fecha_nacimiento', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('apellido', 'nombre', 'dni', 'fecha_nacimiento', 'version', 'actualizado_por',
                                     'actualizado_en')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE')))) THEN
        RAISE EXCEPTION 'F7: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
