-- Como banfield_schema_owner después de V29 y de los grants vigentes de C3 (c3b da el USAGE del esquema).
-- Solo el login de resolución ejecuta la resolución de correcciones de adultos; no recibe permisos de tabla.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles r
        WHERE r.rolname = 'banfield_resolucion_admin' AND r.rolcanlogin AND NOT r.rolinherit
          AND NOT (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls)
          AND NOT EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid OR m.roleid=r.oid)
          AND NOT EXISTS (SELECT 1 FROM pg_shdepend d
              WHERE d.refclassid='pg_catalog.pg_authid'::regclass AND d.refobjid=r.oid AND d.deptype='o')
    ) THEN
        RAISE EXCEPTION 'ROL_RESOLUCION_NO_AISLADO';
    END IF;
END;
$$;
GRANT EXECUTE ON FUNCTION gestion_patin.c5_resolver_solicitud_adulto_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)
    TO banfield_resolucion_admin;
COMMIT;
