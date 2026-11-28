# Solicitudes familiares de deportistas (C3-A)

La solicitud es una declaración de la familia. No crea un deportista, no verifica su identidad y no concede acceso ni permisos documentales. La resolución de ADMIN y sus efectos quedan para C3-B.

## Persistencia y operación de V23

- `solicitud_familiar` conserva el alcance, actor, estado, versión y resultado; `solicitud_deportista` separa los datos declarados. El estado proyectado por la FK compuesta permite una sola solicitud abierta por DNI normalizado, escuela y familia, tanto en `PENDIENTE` como en `OBSERVADA`. Al pasar a terminal, la solicitud deja de impedir nuevas solicitudes para ese DNI.
- `solicitud_idempotencia` conserva la huella y el resultado mínimo original (ID, estado y código HTTP) por clave y cuenta. Puede referenciar una solicitud previa de la misma familia sin convertir el reenvío en una edición. Corregir el DNI o pasar a terminal no reasigna claves ya aceptadas. Eliminar el detalle personal no cambia el resultado de un reintento.
- En una futura aprobación de ADMIN, trasladar los datos necesarios y retirar el detalle redundante en la misma transacción. No se programan purgas en C3-A. Antes de producción deben definirse los plazos, los respaldos, el tratamiento de rechazadas y canceladas y la duración de la protección idempotente. No incluir los valores declarados ni las huellas en auditorías o logs.
- Aplicar V23 y V23.1 mediante Flyway (V23 conserva su contenido original; V23.1 instala la función de transición), aplicar las concesiones vigentes de C1, C2-A y C2-B, y finalmente ejecutar `backend/ops/postgresql/autorizar-runtime-c3a.sql` como propietario del esquema. El rol de runtime no puede escribir directamente el estado ni la resolución, purgar registros o truncar tablas. No cambiar migraciones históricas.

## Contrato familiar

- La bandera `AUTOSERVICIO_SOLICITUDES_HABILITADO` queda deshabilitada por defecto. No modifica las banderas ni los permisos de C0–C2.
- Cuota independiente: `AUTOSERVICIO_TOPE_SOLICITUDES_ABIERTAS` (5 inicialmente; confirmar con el club antes de producción). Cuenta `PENDIENTE` y `OBSERVADA`, no las terminales. Se serializa con un bloqueo de la fila de la familia; se usa el `lock_timeout` transaccional vigente de vínculos.
- Crear recibe `{datos, relacionDeclarada}` y una clave UUID. Un alta nueva devuelve `201` con `Location`; otra clave para el DNI propio abierto, `200` con su ID y estado actual, sin editar ni consumir plaza. Repetir una clave con la misma huella devuelve su código, ID y estado originales, aun tras corregir el DNI, cancelar o retirar el detalle. Otra huella para la misma clave devuelve `409`.
- `PUT` reemplaza los datos declarados de una abierta con `versionEsperada` decimal como cadena y pasa a `PENDIENTE`; `DELETE` usa `versionEsperada` en la consulta y cancela sin borrar. El listado no devuelve datos declarados; el detalle propio enmascara el DNI y no devuelve el CUIL. Ninguna respuesta usa caché.
- No se consulta `deportista` ni se buscan solicitudes de otras familias durante el envío. Toda consulta de la API familiar filtra escuela y familia de la sesión; los permisos de lectura de la cuenta de servicio no son una frontera entre familias. La función de transición solo permite actuar sobre una abierta del alcance y de la revisión indicados.
