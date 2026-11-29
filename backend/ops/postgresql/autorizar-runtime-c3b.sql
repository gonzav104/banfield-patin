-- Aplicar como propietario tras V23.4. El login dedicado se provisiona por separado, sin secretos en Git.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles r
        WHERE r.rolname = 'banfield_resolucion_admin' AND r.rolcanlogin AND NOT r.rolinherit
          AND NOT (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls)
          AND NOT EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member = r.oid OR m.roleid = r.oid)
          AND NOT EXISTS (SELECT 1 FROM pg_catalog.pg_shdepend d
              WHERE d.refclassid = 'pg_catalog.pg_authid'::regclass AND d.refobjid = r.oid AND d.deptype = 'o')
    ) THEN
        RAISE EXCEPTION 'ROL_RESOLUCION_NO_AISLADO';
    END IF;
    IF to_regrole('banfield_runtime') IS NOT NULL THEN
        REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM banfield_runtime;
        REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
            FROM banfield_runtime;
    END IF;
END;
$$;

REVOKE ALL ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
    FROM PUBLIC;
GRANT USAGE ON SCHEMA gestion_patin TO banfield_resolucion_admin;
GRANT SELECT ON gestion_patin.familia, gestion_patin.deportista, gestion_patin.familia_deportista,
    gestion_patin.solicitud_familiar, gestion_patin.solicitud_deportista TO banfield_resolucion_admin;
GRANT INSERT (id, escuela_id, nombre, apellido, dni, cuil, fecha_nacimiento, nacionalidad, domicilio, otros_datos_domicilio,
    localidad, partido, codigo_postal, telefono_contacto, email_federativo, activo, version)
    ON gestion_patin.deportista TO banfield_resolucion_admin;
GRANT UPDATE (version_vinculos) ON gestion_patin.deportista TO banfield_resolucion_admin;
GRANT INSERT (id, escuela_id, familia_id, deportista_id, estado, es_principal, autorizado_por, autorizado_en)
    ON gestion_patin.familia_deportista TO banfield_resolucion_admin;
-- Solo para los eventos del alta de deportista y del vínculo que generan los servicios reutilizados.
GRANT INSERT (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle, ip, user_agent)
    ON gestion_patin.auditoria TO banfield_resolucion_admin;
GRANT USAGE ON SEQUENCE gestion_patin.auditoria_id_seq TO banfield_resolucion_admin;
GRANT EXECUTE ON FUNCTION gestion_patin.bloquear_solicitud_deportista_admin(uuid, uuid, uuid) TO banfield_resolucion_admin;
GRANT EXECUTE ON FUNCTION gestion_patin.resolver_solicitud_deportista_admin(uuid, uuid, uuid, bigint, text, text, text, uuid)
    TO banfield_resolucion_admin;
COMMIT;
