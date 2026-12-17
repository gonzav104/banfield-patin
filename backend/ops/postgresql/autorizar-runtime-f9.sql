-- Run as banfield_schema_owner after autorizar-runtime-f7.sql.
-- F9: ADMIN reads the audit trail. Column grant on purpose: the runtime can never read ip, user_agent or detalle.
-- No UPDATE or DELETE: events are kept until the retention policy is defined (Phase 10).
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

GRANT SELECT (id, escuela_id, usuario_id, accion, recurso_tipo, recurso_id, creado_en)
    ON gestion_patin.auditoria TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.auditoria', 'SELECT, UPDATE, DELETE, TRUNCATE')
       OR has_column_privilege('banfield_runtime', 'gestion_patin.auditoria', 'ip', 'SELECT')
       OR has_column_privilege('banfield_runtime', 'gestion_patin.auditoria', 'user_agent', 'SELECT')
       OR has_column_privilege('banfield_runtime', 'gestion_patin.auditoria', 'detalle', 'SELECT')
       OR has_any_column_privilege('banfield_runtime', 'gestion_patin.auditoria', 'UPDATE') THEN
        RAISE EXCEPTION 'F9: unexpected effective privileges for the runtime role';
    END IF;
END;
$$;
COMMIT;
