# Solicitudes familiares de deportistas (C3-A)

La solicitud es una declaración de la familia. No crea un deportista, no verifica su identidad y no concede acceso ni permisos documentales. La resolución de ADMIN y sus efectos quedan para C3-B.

## Persistencia y operación de V23

- `solicitud_familiar` conserva el alcance, actor, estado, versión y resultado; `solicitud_deportista` separa los datos declarados. El estado proyectado por la FK compuesta permite una sola solicitud abierta por DNI normalizado, escuela y familia, tanto en `PENDIENTE` como en `OBSERVADA`. Al pasar a terminal, la solicitud deja de impedir nuevas solicitudes para ese DNI.
- `solicitud_idempotencia` conserva la huella y el resultado mínimo original (ID, estado y código HTTP) por clave y cuenta. Puede referenciar una solicitud previa de la misma familia sin convertir el reenvío en una edición. Corregir el DNI o pasar a terminal no reasigna claves ya aceptadas. Eliminar el detalle personal no cambia el resultado de un reintento.
- En una futura aprobación de ADMIN, trasladar los datos necesarios y retirar el detalle redundante en la misma transacción. No se programan purgas en C3-A. Antes de producción deben definirse los plazos, los respaldos, el tratamiento de rechazadas y canceladas y la duración de la protección idempotente. No incluir los valores declarados ni las huellas en auditorías o logs.
- Aplicar V23 mediante Flyway y luego `backend/ops/postgresql/autorizar-runtime-c3a.sql` como propietario del esquema. El rol de runtime no puede escribir directamente el estado ni la resolución, purgar registros o truncar tablas. No cambiar migraciones históricas.
