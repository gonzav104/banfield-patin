# Inicios de administración y familias

Dos lecturas, sin escrituras. La escuela y la familia salen siempre de la sesión.

## `GET /api/admin/inicio`

Solo ADMIN. `null` significa «no disponible» (módulo apagado o sin temporada activa); `0` significa que no hay nada.

| Campo | Contenido | `null` cuando |
|---|---|---|
| `familias` | familias activas de la escuela | nunca |
| `empadronamientosPorEstado` | deportistas activos de la temporada activa por estado del trámite (`sinTramite`, `pendiente`, `listoParaPresentar`, `presentado`, `empadronado`, `observado`) | empadronamiento apagado o sin temporada |
| `competencias.proxima.fechaLimiteConfirmacion` | instante límite de la próxima competencia | no hay próxima competencia |

`empadronamientosSinTerminar` es la suma de todos los estados salvo `empadronado`.

## `GET /api/familia/pendientes`

Solo FAMILIA. `estados` tiene una entrada por deportista activo con vínculo activo, tenga o no tareas.

| Campo | Valores | `null` cuando |
|---|---|---|
| `estadoDni` | `CUMPLIDO`, `EN_REVISION`, `OBSERVADO`, `FALTA` (el peor de frente y dorso) | documentos apagados |
| `apto` | `CUMPLIDO`, `EN_REVISION`, `OBSERVADO`, `FALTA`, `VENCIDO` | documentos apagados, sin temporada o sin datos del deportista en ella |
| `empadronamiento` | `SIN_INICIAR` y los estados del trámite | empadronamiento apagado, sin temporada o sin datos del deportista en ella |

- Documentos está disponible con `banfield.documentos.storage.habilitado` o `banfield.documentos.carga.habilitada`.
- `habilitado` sigue refiriéndose solo a las tareas (carga o competencias). Con `false` no se informan tareas, pero sí los estados disponibles.
- No se informa ningún motivo escrito por ADMIN.
- Una tarea `COMPETENCIA_SIN_RESPONDER` lleva `competenciaId`, el identificador público de `GET /api/familia/competencias/{id}`, que vuelve a autorizar a la familia en cada lectura. Las demás tareas no traen el campo. Un portal que no lo conozca lo ignora; uno nuevo contra un backend anterior enlaza al listado.
- Las convocatorias sin responder usan las mismas reglas que Competencias ([F6-COMPETENCIAS.md](F6-COMPETENCIAS.md) §8), por lo que la suma de estas tareas es `resumen.respuestasPendientes` del listado. Por eso `deportistas` puede incluir a uno inactivo con una convocatoria que todavía se puede responder. Esa excepción no alcanza a documentos, apto ni empadronamiento: un inactivo no tiene entrada en `estados` ni tareas de esos módulos.
- La cantidad de sentencias SQL no depende de la cantidad de deportistas (hay una prueba que lo exige).

## Despliegue

1. Backend. Los campos son aditivos: un frontend anterior los ignora. No hay migración ni permisos nuevos.
2. Frontend. Los trata como opcionales: con un backend anterior no muestra lo que falta.

Para volver atrás, el orden es indistinto.
