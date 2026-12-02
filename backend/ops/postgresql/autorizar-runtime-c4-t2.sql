-- Ejecutar como propietario de V25, después de los grants vigentes de C3 y T1.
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
GRANT EXECUTE ON FUNCTION gestion_patin.c4_consultar_solicitud_admin(uuid,uuid,uuid)
    TO banfield_resolucion_admin;
GRANT EXECUTE ON FUNCTION gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text)
    TO banfield_resolucion_admin;
COMMIT;
