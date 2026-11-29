-- Ejecutar como banfield_schema_owner, después de V23.3 y las concesiones C3-A y C3-A.1.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;
REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM PUBLIC, banfield_runtime;
REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
    FROM PUBLIC, banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
    TO banfield_runtime;
COMMIT;
