-- Ejecutar como banfield_schema_owner después de V23.1 y de los grants vigentes.
-- La proyección de estado la cambia PostgreSQL; runtime no puede escribirla directamente.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.solicitud_familiar, gestion_patin.solicitud_deportista, gestion_patin.solicitud_idempotencia
    FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.solicitud_familiar, gestion_patin.solicitud_deportista, gestion_patin.solicitud_idempotencia
    TO banfield_runtime;
GRANT INSERT (id, escuela_id, familia_id, solicitante_id)
    ON gestion_patin.solicitud_familiar TO banfield_runtime;
GRANT INSERT (solicitud_id, escuela_id, familia_id, dni, nombre, apellido, cuil, fecha_nacimiento, nacionalidad, domicilio,
    otros_datos_domicilio, localidad, partido, codigo_postal, telefono_contacto, email_federativo, relacion_declarada)
    ON gestion_patin.solicitud_deportista TO banfield_runtime;
GRANT INSERT (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http)
    ON gestion_patin.solicitud_idempotencia TO banfield_runtime;
REVOKE ALL ON FUNCTION gestion_patin.transicionar_solicitud_deportista(uuid, uuid, uuid, uuid, bigint, jsonb)
    FROM PUBLIC, banfield_runtime;
GRANT EXECUTE ON FUNCTION gestion_patin.transicionar_solicitud_deportista(uuid, uuid, uuid, uuid, bigint, jsonb)
    TO banfield_runtime;
COMMIT;
