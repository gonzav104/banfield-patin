-- U22-7a (2/2): ADMIN carga el comprobante de pago de licencia por el circuito documental existente. La operación de carga
-- admite el tipo, siempre con dueño deportista; sigue sin predecesor (ck_operacion_predecesor_tipo no lo incluye: un
-- comprobante no se reemplaza). Quién puede cargarlo (solo ADMIN) lo decide la aplicación, igual que el resto de los tipos.

ALTER TABLE gestion_patin.operacion_carga_documental
    DROP CONSTRAINT ck_operacion_tipo,
    ADD CONSTRAINT ck_operacion_tipo CHECK (
        (tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA', 'CERTIFICADO_WADA', 'APTO_FISICO',
                  'COMPROBANTE_PAGO_LICENCIA') AND deportista_id IS NOT NULL)
        OR (tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO') AND tutor_id IS NOT NULL)
        OR tipo = 'OTRO');
