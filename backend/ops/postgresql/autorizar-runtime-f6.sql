-- Como banfield_schema_owner después de V41 y de los grants vigentes (autorizar-runtime-c1.sql incluido).
-- F6: el runtime crea y edita competencias, convoca, desconvoca y registra respuestas; los historiales los escriben triggers
-- SECURITY DEFINER, así que el runtime solo los lee. Sin DELETE ni TRUNCATE. Las fechas de publicación, convocatoria y
-- respuesta, el autor de la respuesta y las transiciones válidas los fija la base.
BEGIN;
SET LOCAL search_path = pg_catalog, pg_temp;

REVOKE ALL ON gestion_patin.competencia, gestion_patin.inscripcion_competencia, gestion_patin.competencia_historial,
    gestion_patin.inscripcion_competencia_historial FROM PUBLIC, banfield_runtime;
GRANT SELECT ON gestion_patin.competencia, gestion_patin.inscripcion_competencia, gestion_patin.competencia_historial,
    gestion_patin.inscripcion_competencia_historial TO banfield_runtime;
-- Las advertencias de F6-4 (candidatos y consolidado) leen la licencia de la temporada. u22-3 ya concede esta lectura; se
-- repite para que F6 no dependa de que ese corte esté aplicado. documento, deportista y temporada vienen de c1.
GRANT SELECT ON gestion_patin.licencia TO banfield_runtime;
GRANT INSERT (escuela_id, temporada_id, nombre, tipo, lugar, fecha, fecha_limite_confirmacion, descripcion, creado_por,
    actualizado_por) ON gestion_patin.competencia TO banfield_runtime;
-- Además, el trigger de inscripciones toma la competencia FOR SHARE, que exige UPDATE en alguna columna.
GRANT UPDATE (temporada_id, nombre, tipo, lugar, fecha, fecha_limite_confirmacion, descripcion, estado,
    motivo_cancelacion, motivo_cambio, version, actualizado_por) ON gestion_patin.competencia TO banfield_runtime;
GRANT INSERT (escuela_id, competencia_id, deportista_id, actualizado_por) ON gestion_patin.inscripcion_competencia
    TO banfield_runtime;
GRANT UPDATE (estado, observaciones, desconvocado_en, motivo_desconvocatoria, version, actualizado_por)
    ON gestion_patin.inscripcion_competencia TO banfield_runtime;

DO $$
BEGIN
    IF current_user <> 'banfield_schema_owner'
       OR has_table_privilege('banfield_runtime', 'gestion_patin.competencia_historial',
                              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.inscripcion_competencia_historial',
                              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.competencia', 'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR has_table_privilege('banfield_runtime', 'gestion_patin.inscripcion_competencia',
                              'DELETE, TRUNCATE, REFERENCES, TRIGGER')
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.competencia'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'temporada_id', 'nombre', 'tipo', 'lugar', 'fecha',
                                     'fecha_limite_confirmacion', 'descripcion', 'creado_por', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('temporada_id', 'nombre', 'tipo', 'lugar', 'fecha', 'fecha_limite_confirmacion',
                                     'descripcion', 'estado', 'motivo_cancelacion', 'motivo_cambio', 'version',
                                     'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR EXISTS (
           SELECT FROM pg_attribute a
           WHERE a.attrelid = 'gestion_patin.inscripcion_competencia'::regclass AND a.attnum > 0 AND NOT a.attisdropped
             AND ((a.attname NOT IN ('escuela_id', 'competencia_id', 'deportista_id', 'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'INSERT'))
               OR (a.attname NOT IN ('estado', 'observaciones', 'desconvocado_en', 'motivo_desconvocatoria', 'version',
                                     'actualizado_por')
                   AND has_column_privilege('banfield_runtime', a.attrelid, a.attnum, 'UPDATE'))))
       OR (SELECT count(*) FROM pg_class
           WHERE oid IN ('gestion_patin.competencia_historial'::regclass,
                         'gestion_patin.inscripcion_competencia_historial'::regclass)
             AND relowner = 'banfield_schema_owner'::regrole) <> 2
       OR (SELECT count(*) FROM pg_proc
           WHERE oid IN ('gestion_patin.f6_registrar_historial_competencia()'::regprocedure,
                         'gestion_patin.f6_registrar_historial_inscripcion()'::regprocedure)
             AND proowner = 'banfield_schema_owner'::regrole) <> 2 THEN
        RAISE EXCEPTION 'F6: privilegios efectivos del runtime fuera de lo previsto';
    END IF;
END;
$$;
COMMIT;
