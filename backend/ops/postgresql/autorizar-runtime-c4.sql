-- Como banfield_schema_owner después de V24 y de los grants vigentes. No amplía permisos de C3 ni de ADMIN.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.solicitud_responsabilidad, gestion_patin.solicitud_responsabilidad_clave
    FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.solicitud_responsabilidad TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c4_referencias_elegibles(uuid, uuid, uuid, uuid) TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c4_crear_solicitud(uuid, uuid, uuid, uuid, uuid, text, uuid, text, integer, integer, integer) TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c4_transicionar_solicitud(uuid, uuid, uuid, uuid, bigint, text) TO banfield_runtime;
COMMIT;
