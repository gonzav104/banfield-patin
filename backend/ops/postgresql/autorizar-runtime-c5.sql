-- Como banfield_schema_owner después de V26 y de los grants vigentes. No amplía permisos de C3, C4 ni de ADMIN.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.solicitud_correccion, gestion_patin.solicitud_correccion_clave
    FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.solicitud_correccion TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c5_crear_solicitud(uuid, uuid, uuid, uuid, text, jsonb, uuid, text, integer, integer, integer)
    TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c5_transicionar_solicitud(uuid, uuid, uuid, uuid, bigint, text, jsonb)
    TO banfield_runtime;
COMMIT;
