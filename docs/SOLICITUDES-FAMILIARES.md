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

### Bandeja de todas las solicitudes (`tipo=TODAS`)

- `GET /api/admin/solicitudes-familiares?tipo=TODAS` lista en una sola consulta paginada los tipos de los módulos habilitados, de la escuela de la sesión, de la más antigua a la más nueva (desempate por `id`). Admite `estado`, `familiaId`, `page` y `size`; `pendientes` usa los mismos tipos que el contador del inicio, por lo que coinciden cuando no se filtra por familia.
- Un módulo apagado no aparece en `TODAS`. Con todos apagados responde `503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO`. Pedir un tipo apagado sigue respondiendo su propio 503.
- Sin `tipo`, el endpoint conserva `ALTA_DEPORTISTA`.
- En la pantalla, el menú abre `?tipo=TODAS&estado=PENDIENTE`; un enlace con solo `tipo` muestra todos los estados y los filtros se conservan al volver del detalle.
- **Orden de despliegue:** primero el backend y después el frontend. Un backend anterior responde `400` a `tipo=TODAS`. En una reversión, revertir primero el frontend. No requiere migración, permisos nuevos ni cambios de banderas.

## Resolución administrativa (C3-B)

- `POST /api/admin/solicitudes-familiares/{id}/resolucion` requiere MFA completo, CSRF y `versionEsperada` decimal como cadena. Resuelve solo `PENDIENTE`: una revisión obsoleta devuelve `409 EDICION_DESACTUALIZADA`. Repetir el envío no duplica efectos.
- `CREAR_Y_VINCULAR` usa los datos declarados y las validaciones del alta vigente. `VINCULAR_EXISTENTE` requiere `deportistaId`: bajo bloqueo se verifica que sea la coincidencia activa por DNI de la escuela. No modifica datos del atleta ni vínculos existentes; para un vínculo propio inactivo, usar primero la reactivación administrativa establecida. El servicio de vínculos conserva D6.
- `OBSERVAR`: requiere `motivoCodigo` y `motivoDetalle` no vacío de hasta 500 caracteres; `RECHAZAR`: solo `motivoCodigo`. Catálogo: `DATOS_INCOMPLETOS`, `NO_PUDIMOS_VERIFICAR`, `CONTACTE_AL_CLUB`. No se rellenan motivos con coincidencias ni errores. El detalle se entrega solo a la familia solicitante. C3-C debe advertir antes de escribir: referirse solo a la propia solicitud; no mencionar existencia de DNI, otras familias, vínculos ni datos reservados. La validación de forma y longitud no garantiza neutralidad semántica.
- Aplicar V23.3 y V23.4 con la bandera apagada, y luego `backend/ops/postgresql/autorizar-runtime-c3b.sql` actualizado con la cuenta administrativa de esquema. No se conceden escrituras directas sobre sobres o detalles. Orden de bloqueo: familia (sin bloquear las comprobaciones de FK del flujo ordinario), solicitud, deportista y vínculo. El resultado referencia el vínculo; retirar el detalle de una aprobación no borra el sobre ni modifica el reenvío idempotente protegido.

### Credencial de resolución, despliegue y reversión

1. Mantener `AUTOSERVICIO_SOLICITUDES_HABILITADO` apagada. Aplicar V23.4 de forma aditiva: revoca las funciones ADMIN del rol común y de PUBLIC. No alterar las concesiones familiares de C3-A/A.1 ni volver a ejecutar la versión antigua de la concesión C3-B.
2. Provisionar el login PostgreSQL `banfield_resolucion_admin` únicamente para este flujo, sin membresías en ninguna dirección, herencia, permisos de administración, propiedad de objetos ni privilegios de migración. Asignar su clave por el mecanismo de secretos del entorno como `DB_RESOLUCION_ADMIN_PASSWORD`; no poner credenciales en Git ni en la URL JDBC. Ejecutar el script de concesiones actualizado como propietario del esquema, nunca con esa identidad desde el servidor web.
3. El backend autentica al actor (ADMIN con MFA, CSRF y alcance). Solo la operación de resolución elige el conjunto de conexiones dedicado, antes de abrir una única transacción de JPA y JDBC. La identidad de la conexión y las concesiones se validan antes de escribir. Una conexión ausente, inaccesible o sin identidad o concesiones de resolución válidas devuelve `503 CONEXION_RESOLUCION_NO_DISPONIBLE`; nunca se intenta con la conexión común. Otros errores de persistencia revierten la operación y no exponen datos ni credenciales. La aprobación, observación o rechazo exige un evento de auditoría en la misma transacción, sin datos declarados ni texto libre.
4. Habilitar solo tras retirar todas las instancias anteriores, verificar los permisos efectivos y acreditar la resolución con el login dedicado usando la URL y el gestor de conexiones del despliegue. Debe preservar `session_user` y no forzar el rol común. En una reversión, apagar primero la bandera y conservar V23.4 y la revocación; el binario anterior no sabe usar la conexión dedicada. Nunca restaurar el permiso del rol común para habilitarlo. Rotar la clave por el gestor de secretos y renovar el conjunto de conexiones.

## Solicitudes de corrección (U21-bis/C5-2 a C5-4)

La familia pide corregir un deportista (C5-2) o un adulto verificado (C5-4); la solicitud no los modifica. Solo la aprobación de ADMIN aplica el cambio.

### Persistencia y operación de V26

- V26 amplía los tipos del sobre `solicitud_familiar` con `CORRECCION_IDENTIDAD` y `CORRECCION_CONTACTO`, y agrega el detalle tipado `solicitud_correccion` y el registro de claves `solicitud_correccion_clave`. Las FK atan escuela, familia, tipo, estado y vínculo.
- Las escrituras pasan solo por `c5_crear_solicitud` y `c5_transicionar_solicitud` (`SECURITY DEFINER`, `search_path` fijo), serializadas sobre la fila de la familia (la misma de C3 y C4) con `lock_timeout`.
- Despliegue: mantener la bandera apagada, aplicar V26 por Flyway y ejecutar `backend/ops/postgresql/autorizar-runtime-c5.sql` como propietario del esquema. En una reversión, apagar la bandera y conservar V26: un binario anterior no debe consultar por id una solicitud de corrección desde la bandeja administrativa.
- No hay purga programada de los datos propuestos; los plazos se definen antes de producción junto con los de C3.

### Contrato familiar

- Bandera `AUTOSERVICIO_CORRECCIONES_HABILITADO` (apagada por defecto): apagada, las cinco rutas responden `503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO`.
- Cuerpos cerrados. Crear: `{deportistaId, tipo, identidad}` o `{deportistaId, tipo, contacto}`, solo el bloque del tipo, y `Idempotency-Key` UUID. `identidad` admite `nombre`, `apellido`, `dni`, `cuil` y `fechaNacimiento` (al menos uno; en blanco no se propone), con las validaciones y la normalización del alta, sin caracteres de control en nombres. `contacto` es el reemplazo propuesto de `domicilio`, `otrosDatosDomicilio`, `localidad`, `partido`, `codigoPostal` y `telefonoContacto` (en blanco = sin dato). Sin `nacionalidad` ni `emailFederativo`.
- Requiere un vínculo `ACTIVO` propio (deportista activo o inactivo, compartido o no); en otro caso `404 SOLICITUD_NO_ENCONTRADA`. No se compara con los datos del deportista ni se buscan DNI, CUIL u otras familias.
- Una sola abierta por familia, deportista y tipo: otra clave con los mismos datos devuelve la propia (`200`); con otros, `409 SOLICITUD_ABIERTA_DUPLICADA`. Repetir una clave vigente con la misma huella reproduce código, id y estado; otra huella, `409 OPERACION_NO_REPETIBLE`.
- Cuotas propias por familia, compartidas con las correcciones de adultos (C5-4): `AUTOSERVICIO_TOPE_CORRECCIONES_ABIERTAS` (5; `409 TOPE_SOLICITUDES_ALCANZADO`), `AUTOSERVICIO_CORRECCIONES_TOPE_CLAVES` (100; `429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO`) y `AUTOSERVICIO_CORRECCIONES_PROTECCION_IDEMPOTENTE_DIAS` (30).
- `PUT` reemplaza lo propuesto de una abierta con `versionEsperada` decimal como cadena, exige el vínculo activo, no cambia deportista ni tipo y vuelve a `PENDIENTE` sin motivo. `DELETE` la retira (`CANCELADA`) aun con el vínculo revocado. Revisión vieja: `409 EDICION_DESACTUALIZADA`; terminal: `409 ESTADO_INCOMPATIBLE`; bloqueo no obtenido: `409 CONFLICTO_CONCURRENCIA`.
- La lista es paginada y no trae valores propuestos. El detalle devuelve lo propuesto con el DNI enmascarado y solo `cuilPropuesto`, más el motivo si fue observada o rechazada. Sin vínculo activo conserva la solicitud y el código de motivo, pero omite deportista, propuesta y detalle del motivo.

### Identidad de adultos verificados (C5-4)

- Mismas rutas y bandera. Crear: `{tutorId, tipo: "CORRECCION_IDENTIDAD_ADULTO", identidad}` con `Idempotency-Key`; `identidad` admite `nombre`, `apellido` y `dni` (al menos uno; en blanco no se propone), con las validaciones y la normalización del alta de adultos, sin caracteres de control en nombres. `PUT`: `{identidad, versionEsperada}`.
- Solo adultos activos y `VERIFICADO` de la propia familia. Uno con cuenta propia, solo desde esa cuenta; sin cuenta, desde cualquiera de la familia. En otro caso `404 SOLICITUD_NO_ENCONTRADA`. No se compara ni se buscan duplicados.
- Ciclo, idempotencia, errores, auditoría y cuotas como en las correcciones de deportistas; una sola abierta por familia y adulto.
- Lectura: `adulto` (nombre y apellido de ficha), `tutorId` y lo propuesto con el DNI enmascarado. Si el adulto deja de ser elegible para la cuenta que lee (inactivo, no verificado o con cuenta ajena), la solicitud y el código de motivo siguen visibles sin datos del adulto, propuesta ni detalle del motivo; corregir responde `404`.
- `DELETE` sigue permitido aunque el adulto ya no sea elegible, salvo que tenga una cuenta ajena a quien retira y la solicitud no sea suya.
- Si el adulto pasa a tener cuenta («Soy yo») con una solicitud abierta que pidió otra cuenta, esa solicitud ya no se corrige: se ve sin datos para todas, `PUT` responde `404` y un alta de esa persona responde `409 SOLICITUD_ABIERTA_DUPLICADA` (el reenvío con una clave vigente reproduce su resultado). La retiran la cuenta del adulto o quien la pidió; después se puede pedir de nuevo.
- V28 agrega `solicitud_correccion_adulto` y `solicitud_correccion_adulto_clave`, las funciones `c5_crear_solicitud_adulto` y `c5_transicionar_solicitud_adulto`, y reemplaza `c5_crear_solicitud` para compartir el presupuesto. También permite aprobar este tipo sin deportista resultante.
- Despliegue: con la bandera apagada, aplicar V28 por Flyway y ejecutar `backend/ops/postgresql/autorizar-runtime-c5-adultos.sql` como propietario del esquema. En una reversión, apagar la bandera y conservar V28.

### Revisión administrativa (C5-3)

- Misma bandeja: `GET /api/admin/solicitudes-familiares?tipo=CORRECCION_IDENTIDAD` o `CORRECCION_CONTACTO`, `GET .../{id}` y `POST .../{id}/resolucion`. Escuela de la sesión (otra escuela: `404 SOLICITUD_NO_ENCONTRADA`), `no-store` y CSRF. El tipo por defecto y las respuestas de altas y responsabilidades no cambian.
- El detalle compara lo propuesto con la ficha (`identidad` o `contacto`), con `solicitud.version`, `versionDeportista`, `deportistaActivo` y `vinculoActivo`. En identidad, `coincidencias` lista otros deportistas de la escuela, activos o no, con el DNI o CUIL propuesto. Esas coincidencias existen solo para ADMIN.
- `APROBAR`: `{accion, versionEsperada, versionDeportistaEsperada, confirmado: true}`. `OBSERVAR`: `{accion, versionEsperada, motivoCodigo, motivoDetalle}`. `RECHAZAR`: `{accion, versionEsperada, motivoCodigo, confirmado: true}`. Cuerpos cerrados; solo sobre `PENDIENTE`.
- Aprobar aplica en una transacción: en identidad solo los campos propuestos; en contacto los seis (vacío = sin dato). La respuesta trae `camposAplicados` (nombres) y `documentosEnRevision`. Sin cambio efectivo aprueba sin tocar la ficha ni los documentos.
- Un cambio efectivo de identidad devuelve a `CARGADO` el frente y dorso vigentes del DNI del deportista que estaban `APROBADO`, sin revisor ni fecha, para volver a revisarlos. El archivo, los reemplazos y los demás documentos no cambian.
- Conflictos sin ninguna escritura: `409 DNI_DUPLICADO`, `DNI_RESERVADO_POR_INACTIVO`, `CUIL_DUPLICADO`, `VINCULO_NO_ACTIVO`, `FAMILIA_INACTIVA` (en ambos, observar y rechazar siguen disponibles), `EDICION_DESACTUALIZADA` (solicitud o ficha), `ESTADO_INCOMPATIBLE` y `CONFLICTO_CONCURRENCIA`.
- Aprobar exige el vínculo `ACTIVO` y la familia activa.
- Una fecha de nacimiento propuesta anterior a 1900 o no anterior a hoy, guardada antes de que el envío la rechazara, no se aprueba: `409 FECHA_NACIMIENTO_INVALIDA`, sin escrituras. Se resuelve observando la solicitud para que la familia la corrija. `CREAR_Y_VINCULAR` responde igual en un alta.

### Persistencia y operación de V27

- V27 agrega `solicitud_correccion.campos_aplicados` (nombres) y la función `c5_resolver_solicitud_admin` (`SECURITY DEFINER`, `search_path` fijo), ejecutable solo por `banfield_resolucion_admin`.
- Despliegue: con la bandera apagada, aplicar V27 por Flyway, ejecutar como propietario del esquema `autorizar-runtime-c3b.sql` (si no estaba) y `backend/ops/postgresql/autorizar-runtime-c5-resolucion.sql`, y configurar la conexión de resolución descrita arriba. Sin ella, resolver responde `503 CONEXION_RESOLUCION_NO_DISPONIBLE`.
- Los valores propuestos se conservan después de resolver.

### Revisión administrativa de adultos (C5-4)

- Misma bandeja, rutas y bandera, con `tipo=CORRECCION_IDENTIDAD_ADULTO`.
- El detalle trae `tutorId`, `nombreAdulto`, `apellidoAdulto`, `versionTutor`, `adultoActivo`, `verificacion`, `familiaActiva`, `solicitanteHabilitado`, `identidad` (`propuesta` y `actual`) y `coincidencias` (`alcance`, `tutorId`, `familiaId`, `familiaNombre`, `nombre`, `apellido`), solo para ADMIN y solo con adultos activos de la escuela. `FAMILIA`: la regla de duplicados vigente (mismo DNI, o mismo nombre y apellido si falta un DNI) sobre la identidad resultante. `OTRA_FAMILIA`: el DNI propuesto; solo informa.
- Cuerpos como en C5-3, con `versionTutorEsperada` al aprobar en lugar de `versionDeportistaEsperada`.
- Aprobar exige familia activa, adulto activo y `VERIFICADO`, y sin cuenta propia o con la de quien pidió. Aplica solo los campos propuestos. Ante un cambio efectivo avanza `tutor.version`, el adulto sigue `VERIFICADO` con quién y cuándo aprobó la corrección, y el DNI vigente `APROBADO` (frente y dorso) vuelve a `CARGADO`. Sin cambio efectivo aprueba sin tocar al adulto ni sus documentos. La respuesta trae `tutorId`, `versionTutor`, `camposAplicados` y `documentosEnRevision`.
- No cambian la cuenta, el vínculo de cuenta, el parentesco, el contacto, las vigencias ni los vínculos con deportistas.
- Conflictos sin ninguna escritura: `409 ADULTO_NO_ELEGIBLE`, `TUTOR_DUPLICADO` (solo ante un cambio efectivo), `FAMILIA_INACTIVA`, `EDICION_DESACTUALIZADA` (solicitud o adulto), `ESTADO_INCOMPATIBLE` y `CONFLICTO_CONCURRENCIA`. Observar y rechazar siguen disponibles.
- V29 agrega `solicitud_correccion_adulto.campos_aplicados`, la función `c5_resolver_solicitud_adulto_admin` (ejecutable solo por `banfield_resolucion_admin`) y la rama de auditoría del tipo. Despliegue: con la bandera apagada, aplicar V29 por Flyway y ejecutar como propietario del esquema `backend/ops/postgresql/autorizar-runtime-c5-adultos-resolucion.sql`. Sin la concesión, resolver este tipo responde `503 CONEXION_RESOLUCION_NO_DISPONIBLE`. En una reversión, apagar la bandera y conservar V29.
