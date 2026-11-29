# Solicitudes familiares de deportistas (C3)

La solicitud es una declaración de la familia. No crea un deportista, no verifica su identidad y no concede acceso ni permisos documentales. Solo una resolución ADMIN que deje un vínculo activo permite acceso, sujeto a los permisos vigentes.

## Persistencia y operación de V23

- `solicitud_familiar` conserva el alcance, actor, estado, versión y resultado; `solicitud_deportista` separa los datos declarados. El estado proyectado por la FK compuesta permite una sola solicitud abierta por DNI normalizado, escuela y familia, tanto en `PENDIENTE` como en `OBSERVADA`. Al pasar a terminal, la solicitud deja de impedir nuevas solicitudes para ese DNI.
- `solicitud_idempotencia` conserva la huella y el resultado mínimo original (ID, estado y código HTTP) por clave y cuenta. Puede referenciar una solicitud previa de la misma familia sin convertir el reenvío en una edición. Corregir el DNI o pasar a terminal no reasigna claves ya aceptadas. Eliminar el detalle personal no cambia el resultado de un reintento.
- Al aprobar, se trasladan los datos necesarios y se retira el detalle redundante en la misma transacción. No se programa ninguna purga de datos personales de solicitudes. Antes de producción deben definirse los plazos, los respaldos, el tratamiento de rechazadas y canceladas y la duración de la protección idempotente. No incluir los valores declarados ni las huellas en auditorías o logs.
- Aplicar V23 y V23.1 mediante Flyway (V23 conserva su contenido original; V23.1 instala la función de transición), aplicar las concesiones vigentes de C1, C2-A y C2-B, y finalmente ejecutar `backend/ops/postgresql/autorizar-runtime-c3a.sql` como propietario del esquema. Para C3-A.1 aplicar V23.2 y después `backend/ops/postgresql/autorizar-runtime-c3a1.sql`. El rol de runtime no puede escribir directamente el estado ni la resolución, borrar filas directamente del registro idempotente o truncar tablas. No cambiar migraciones históricas. Mantener la bandera apagada durante el cambio: aplicar V23.2, conceder los permisos y reemplazar todos los escritores anteriores antes de habilitar. El valor por defecto de `vence_en` mantiene la compatibilidad del esquema con el escritor anterior. En una reversión a ese binario, mantener la bandera apagada: ese escritor no aplica D7.

## Contrato familiar

- La bandera `AUTOSERVICIO_SOLICITUDES_HABILITADO` queda deshabilitada por defecto. No modifica las banderas ni los permisos de C0–C2.
- Cuota independiente: `AUTOSERVICIO_TOPE_SOLICITUDES_ABIERTAS` (5 inicialmente; confirmar con el club antes de producción). Cuenta `PENDIENTE` y `OBSERVADA`, no las terminales. Se serializa con un bloqueo de la fila de la familia; se usa el `lock_timeout` transaccional vigente de vínculos.
- Crear recibe `{datos, relacionDeclarada}` y una clave UUID. Un alta nueva devuelve `201` con `Location`; otra clave para el DNI propio abierto, `200` con su ID y estado actual, sin editar ni consumir plaza. Repetir una clave vigente con la misma huella devuelve su código, ID y estado originales y su `Location` si correspondería a `201`, aun tras corregir el DNI, cancelar o retirar el detalle. Otra huella para una clave vigente devuelve `409`.
- `PUT` reemplaza los datos declarados de una abierta con `versionEsperada` decimal como cadena y pasa a `PENDIENTE`; `DELETE` usa `versionEsperada` en la consulta y cancela sin borrar. El listado no devuelve datos declarados; el detalle propio enmascara el DNI y no devuelve el CUIL. Ninguna respuesta usa caché.
- No se consulta `deportista` ni se buscan solicitudes de otras familias durante el envío. Toda consulta de la API familiar filtra escuela y familia de la sesión; los permisos de lectura de la cuenta de servicio no son una frontera entre familias. La función de transición solo permite actuar sobre una abierta del alcance y de la revisión indicados.


## Vencimiento y límite de claves (C3-A.1)

- `AUTOSERVICIO_TOPE_CLAVES_PROTEGIDAS` (100 por escuela y familia) y `AUTOSERVICIO_PROTECCION_IDEMPOTENTE_DIAS` (30 días). Confirmar ambos antes de producción. Los reenvíos vigentes preceden ambos cupos y no renuevan su plazo. Cada nueva clave guarda una fecha límite estable; las claves preexistentes se migran contando 30 días desde su creación.
- Una clave deja de estar protegida al alcanzar su vencimiento. PostgreSQL captura un único instante bajo el bloqueo familiar para comprobar la vigencia y depurar. Después se trata como nueva: puede devolver `200` por una abierta propia de ese DNI o `201` si ya no existe una abierta propia y los cupos lo permiten, incluso tras una corrección de DNI o un cierre. No se conserva una marca del UUID vencido. C3-C no debe reintentar automáticamente después del horizonte.
- Una admisión nueva, bajo el mismo bloqueo familiar, elimina únicamente claves vencidas de la propia escuela y familia y verifica el cupo físico antes de insertar. Si no hay capacidad, devuelve `429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO`. Una reducción del límite no borra claves protegidas; si hay exceso previo no se admite crecimiento. Las operaciones fallidas revierten sus cambios, incluida la limpieza.
- No hay purga periódica. Una familia sin nuevos envíos puede conservar claves ya vencidas, pero no aumenta el conteo físico. La limpieza no toca solicitudes, datos declarados ni auditorías y no define su política de retención. La huella y la clave no se registran en logs.

## Lecturas administrativas (C3-B)

Con la bandera activa, un ADMIN con sesión completa consulta su escuela, sin caché:

- `GET /api/admin/solicitudes-familiares` lista resúmenes sin datos declarados. Filtros: `tipo=ALTA_DEPORTISTA`, `estado` y `familiaId`; paginación `page` y `size` (20 por defecto, máximo 100). La más antigua aparece primero; `pendientes` cuenta las PENDIENTE del alcance por tipo y familia, independientemente del filtro de estado.
- `GET /api/admin/solicitudes-familiares/{id}` agrega el detalle declarado y la coincidencia exacta por DNI (incluye si el deportista está activo, estado del vínculo propio y otras familias vinculadas). También indica otras solicitudes abiertas con ese DNI de su escuela. Un ID ajeno y uno inexistente devuelven el mismo `404`. La consulta no otorga acceso.

## Resolución administrativa (C3-B)

- `POST /api/admin/solicitudes-familiares/{id}/resolucion` requiere MFA completo, CSRF y `versionEsperada` decimal como cadena. Resuelve solo `PENDIENTE`: una revisión obsoleta devuelve `409 EDICION_DESACTUALIZADA`. Repetir el envío no duplica efectos.
- `CREAR_Y_VINCULAR` usa los datos declarados y las validaciones del alta vigente. `VINCULAR_EXISTENTE` requiere `deportistaId`: bajo bloqueo se verifica que sea la coincidencia activa por DNI de la escuela. No modifica datos del atleta ni vínculos existentes; para un vínculo propio inactivo, usar primero la reactivación administrativa establecida. El servicio de vínculos conserva D6.
- `OBSERVAR`: requiere `motivoCodigo` y `motivoDetalle` no vacío de hasta 500 caracteres; `RECHAZAR`: solo `motivoCodigo`. Catálogo: `DATOS_INCOMPLETOS`, `NO_PUDIMOS_VERIFICAR`, `CONTACTE_AL_CLUB`. No se rellenan motivos con coincidencias ni errores. El detalle se entrega solo a la familia solicitante. C3-C debe advertir antes de escribir: referirse solo a la propia solicitud; no mencionar existencia de DNI, otras familias, vínculos ni datos reservados. La validación de forma y longitud no garantiza neutralidad semántica.
- Aplicar V23.3 y `backend/ops/postgresql/autorizar-runtime-c3b.sql` antes de habilitar el flujo. No se conceden escrituras directas sobre sobres o detalles. Orden de bloqueo: familia (sin bloquear las comprobaciones de FK del flujo ordinario), solicitud, deportista y vínculo. El resultado referencia el vínculo; retirar el detalle de una aprobación no borra el sobre ni modifica el reenvío idempotente protegido.
