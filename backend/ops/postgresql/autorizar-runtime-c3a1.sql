-- Ejecutar como banfield_schema_owner después de V23.2 y de las concesiones C3-A.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;
GRANT INSERT (creada_en, vence_en) ON gestion_patin.solicitud_idempotencia TO banfield_runtime;
REVOKE ALL ON FUNCTION gestion_patin.depurar_claves_solicitud(uuid, uuid, uuid, timestamptz)
    FROM PUBLIC, banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.depurar_claves_solicitud(uuid, uuid, uuid, timestamptz)
    TO banfield_runtime;
COMMIT;
