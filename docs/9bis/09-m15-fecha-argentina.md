# M15 · Fecha de negocio en Argentina

## Causa
PgJDBC abre cada sesión con la zona horaria de la JVM. Con el servidor en UTC, entre las 21 y las 24 de Argentina
`current_date` ya devolvía el día siguiente. Las validaciones `@Past` y `@PastOrPresent` tenían el mismo problema.

## Cambio
- `spring.datasource.hikari.connection-init-sql` fija `America/Argentina/Buenos_Aires` en cada conexión. El pool
  exclusivo de resolución la hereda. Flyway usa el mismo pool cuando lo ejecuta la aplicación.
- Las validaciones de Bean Validation toman el día de Argentina a partir del reloj de la aplicación.
- Sin migraciones, dependencias ni cambios de API o de reglas de negocio.

## Operaciones revisadas
| Operación | Origen de la fecha | Efecto |
| --- | --- | --- |
| Pago de licencia | servicio, `@PastOrPresent` y trigger (V34, V36) | corregido |
| Transferencia a la federación | servicio y trigger (V39) | corregido |
| Revisión del certificado WADA | servicio y trigger (V37) | corregido |
| Fecha de solicitud y de aprobación de licencia | trigger (V32, V33) | corregido |
| Fecha de nacimiento (altas, ediciones, correcciones, responsables) | `@Past` | corregido |
| Apto, edad, pendientes, listados, lista de buena fe, competencias, auditoría | ya usaban Argentina de forma explícita | sin cambios |
| Sesiones, MFA, invitaciones, límites de intentos, cargas | instantes | sin cambios |

Las tablas de la aplicación no tienen columnas `timestamp` sin zona: los instantes (`timestamptz`) guardados no cambian. La única es `flyway_schema_history.installed_on`, propia de Flyway, que en una migración corrida por la aplicación queda en hora argentina. La fecha de temporada es un año
elegido por el ADMIN y no se deriva del reloj.

## Pruebas
- `RelojConfigTest`: día, mes, año, temporada y bisiesto, con la JVM en UTC.
- `ConexionesResolucionAdminTest`: el pool exclusivo hereda la zona.
- `FechaArgentinaHttpDbTest` (base real): zona de la sesión, límites de fecha, instantes, licencias, pago,
  transferencia y auditoría. Las operaciones solo detectan el error entre las 21 y las 24 de Argentina; en esa franja se
  ejecutó con el reloj adelantado. La comprobación de la zona de la sesión lo detecta a cualquier hora.

## Límites
- Los datos ya guardados no se corrigen: una fecha de licencia registrada de noche puede tener un día de más.
- Las sesiones que no abre la aplicación (psql, herramientas de Supabase, un Flyway externo) usan la zona del servidor.
  En ellas, `current_date` y la conversión de `timestamptz` a fecha siguen su propia zona.
- La conexión debe conservar el estado de sesión: conexión directa o *session pooler* (puerto 5432). El *transaction
  pooler* (6543) no lo garantiza y ya estaba descartado en `backend/.env.example`.
- Redefinir `spring.datasource.hikari.connection-init-sql` en un entorno anula este cambio.
- El texto de un instante dentro de un `jsonb` (por ejemplo, `revisadoEn` en la auditoría) se escribe ahora con
  desplazamiento `-03:00`; representa el mismo instante.
