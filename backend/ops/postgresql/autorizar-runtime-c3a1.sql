-- Ejecutar como banfield_schema_owner después de V23.2 y de las concesiones C3-A.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;
GRANT INSERT (creada_en, vence_en) ON gestion_patin.solicitud_idempotencia TO banfield_runtime;
REVOKE ALL ON FUNCTION gestion_patin.preparar_alta_solicitud(uuid, uuid, uuid, uuid)
    FROM PUBLIC, banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.preparar_alta_solicitud(uuid, uuid, uuid, uuid)
    TO banfield_runtime;
COMMIT;
