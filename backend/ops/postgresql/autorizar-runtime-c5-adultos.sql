-- Como banfield_schema_owner después de V28 y de los grants vigentes (autorizar-runtime-c5.sql incluido).
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.solicitud_correccion_adulto, gestion_patin.solicitud_correccion_adulto_clave
    FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.solicitud_correccion_adulto TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c5_crear_solicitud_adulto(uuid, uuid, uuid, uuid, jsonb, uuid, text, integer, integer, integer)
    TO banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.c5_transicionar_solicitud_adulto(uuid, uuid, uuid, uuid, bigint, text, jsonb)
    TO banfield_runtime;
COMMIT;
