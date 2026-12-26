-- Como banfield_schema_owner después de V46 y de autorizar-runtime-f7.sql.
-- U10-BIS: el runtime carga plantillas y registra pruebas, activaciones y retiros. Nunca los modifica ni los borra, y la fecha la pone la base.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.lista_plantilla, gestion_patin.lista_plantilla_evento FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.lista_plantilla, gestion_patin.lista_plantilla_evento TO banfield_runtime;
GRANT INSERT (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id, tamanio_bytes, sha256, mapa, avisos, creado_por)
    ON gestion_patin.lista_plantilla TO banfield_runtime;
GRANT INSERT (escuela_id, temporada_id, tipo, plantilla_id, evento, vigencia, creado_por)
    ON gestion_patin.lista_plantilla_evento TO banfield_runtime;

DO $$
DECLARE
    tabla regclass;
BEGIN
    IF current_user <> 'banfield_schema_owner' THEN
        RAISE EXCEPTION 'U10-BIS: ejecutar como banfield_schema_owner';
    END IF;
    FOREACH tabla IN ARRAY ARRAY['gestion_patin.lista_plantilla', 'gestion_patin.lista_plantilla_evento']::regclass[] LOOP
        IF has_table_privilege('banfield_runtime', tabla, 'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
           OR has_any_column_privilege('banfield_runtime', tabla, 'UPDATE, REFERENCES')
           OR has_column_privilege('banfield_runtime', tabla, 'creado_en', 'INSERT') THEN
            RAISE EXCEPTION 'U10-BIS: privilegios efectivos del runtime fuera de lo previsto';
        END IF;
    END LOOP;
END;
$$;
COMMIT;
