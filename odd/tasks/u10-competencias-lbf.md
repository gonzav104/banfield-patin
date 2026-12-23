# U10 · Rediseño de competencias y listas de buena fe
Ramas: `feat/9bis-u10-competencias-admin` (ADMIN, sin cambios de contrato) y las que siguen, apiladas · PR sobre `main` · estrategia `auto-chain` · pruebas: `npm test` (Vitest) y E2E reales en CI · ruta: inline.

## Specs
- S1 · Administración: «Listado de competencias con filtros y estados diferenciados.» «Creación y edición de competencias.» «Convocatoria y desconvocatoria de deportistas.» «Visualización de participantes, ausentes y respuestas pendientes.» «Advertencias de licencia y apto físico.» «Consolidado de inscripciones.» «Cierre, finalización y cancelación.» «Generación, validación, historial y descarga de listas de buena fe.»
- S2 · Portal familiar: «Visualización clara de próximas competencias.» «Fecha, lugar, tipo y límite de inscripción.» «Identificación del deportista convocado.» «Confirmación de participación.» «Diferenciación de competencias pendientes, respondidas y cerradas.» «Acceso al historial correspondiente.»
- S3 · Pendientes técnicos: «Resolver el límite de 50 competencias detectado en U6.» «Garantizar coherencia entre los pendientes del dashboard y el listado de competencias.» «Mantener filtros, paginación y contexto de navegación.» «Evitar consultas N+1.»
- S4 · Reglas existentes: «Preservar la matriz de licencias APM y Nacional.» «Mantener las advertencias exclusivamente administrativas y no bloqueantes.» «Mantener una única lista por competencia.» «Para Nacional, utilizar la hoja Intermedia para todos los deportistas.» «Respetar el orden de las categorías desde Mayor hasta Promocional.» «Preservar fórmulas, estilos y estructura de los Excel oficiales.» «No modificar reglas de negocio.»
- S5 · Diseño y calidad: «Mantener el sistema de diseño aprobado, responsive integral, accesibilidad, ambos temas y confirmaciones de acciones sensibles.» «Cumplí ODD, verificación independiente, RDD y CI según corresponda.» «Dejá disponible una demo navegable de ambos roles con datos sintéticos y comparativas visuales.»
- S6 · Límites: «Si necesitás ampliar contratos backend, presentame previamente la propuesta y su impacto.» «Autorizo implementación, commits y publicación de los PR de U10.» «No integres U10 sin mi aprobación.» «No avances con U11, no actives banderas, no despliegues ni inicies Fase 10.»
- S7 · Correo federativo: «Mantener el correo federativo como configuración del servidor y documentar su verificación antes de producción.»
- S8 · Ampliación aprobada (2026-12-23):
  1. Familia: «Incorporar el filtro opcional situacion.» «Incorporar el resumen de cantidades calculado en el servidor.» «Eliminar definitivamente la limitación de 50 competencias.» «Aplicar los filtros antes de paginar.» «Garantizar coherencia entre dashboard, contadores, pendientes y listado.» «Diferenciar correctamente pendientes, respondidas, cerradas e historial.» «Contemplar familias con varios deportistas convocados a una misma competencia y respuestas diferentes.»
  2. Dados de baja: «Una convocatoria existente podrá aparecer como pendiente aunque el deportista esté inactivo, exclusivamente cuando: El vínculo familiar siga activo. La familia esté activa. La convocatoria continúe vigente. La competencia esté abierta. El plazo de respuesta no haya vencido. El servidor permita efectivamente responder.» «No habilitar nuevas convocatorias para deportistas inactivos.» «No extender esta excepción a documentación, aptos físicos ni otros trámites.» «Utilizar las mismas reglas de elegibilidad para responder que utiliza actualmente Competencias.»
  3. ADMIN: «Incorporar el filtro opcional por tipo.» «Incorporar incluirConvocatoria=true.» «Mostrar totales de convocados, participantes, no participantes y pendientes.» «Garantizar coherencia con el consolidado.» «Evitar consultas N+1.» «Evitar consultas adicionales cuando no se soliciten los totales.»
  4. General: «Mantener compatibilidad con los contratos existentes.» «Respetar permisos, aislamiento por escuela y familia, y feature flags.» «Mantener las reglas actuales de licencias y aptos.» «No modificar las reglas de exportación LBF.» «Actualizar OpenAPI, documentación y ODD.» «Incorporar pruebas con más de 50 competencias, múltiples deportistas, convocatorias revocadas, vínculos inactivos, vencimientos y paginación.» «Verificá también el resultado definitivo de la CI posterior de main del #174 y del PR #175.» «Dejá disponibles ambos portales actualizados para mi revisión visual definitiva.»
- S9 · Excel de la lista de buena fe (2026-12-23):
  1. Problema: «Al descargar la lista de buena fe, Microsoft Excel indica que el archivo no es compatible y no permite abrirlo.» «Investigá la causa raíz.»
  2. Diagnóstico: «Determinar si el problema corresponde al backend simulado de la demo o al sistema real.» «Verificar la generación y descarga de archivos XLSX con backend real.» «Probar tanto APM como Nacional.» «Verificar borradores y versiones definitivas.» «Comprobar la integridad del contenido, estructura OOXML, extensión, MIME y transferencia binaria.» «Comparar los archivos generados con las plantillas oficiales.» «Verificar fórmulas, imágenes, estilos, celdas combinadas y configuración de impresión.»
  3. Cobertura: «Las pruebas E2E actuales comprueban únicamente la firma PK del archivo. Reforzá la cobertura para validar que el libro descargado pueda abrirse y procesarse correctamente.» «Utilizá Apache POI y, si está disponible, una herramienta independiente como LibreOffice.»
  4. Entrega: «Preparame dos archivos reales generados con datos sintéticos, uno APM y otro Nacional, para que pueda abrirlos personalmente en Microsoft Excel.» «Si el problema pertenece exclusivamente a la demo, corregí la simulación para que entregue archivos XLSX válidos.»
  5. Límites: «No modifiques las plantillas oficiales ni las reglas de negocio.» «No integres U10 hasta que pueda comprobar personalmente que los Excel funcionan.» «No avances con U11 ni inicies Fase 10.»
- S10 · Planificación de Fase 10: «Registrá en el roadmap y en la planificación pendiente una auditoría integral de:» los once puntos textuales de L10. «Por ahora, solamente documentá estos puntos para Fase 10.»

## Tasks
- [x] T1 · S7 · verificación del correo federativo antes de producción · inline · `6eb8e8b`
- [x] T2 · S1 S3 S4 S5 · listado, alta, edición y detalle ADMIN: secciones, estados, contexto en la URL y confirmaciones · inline · `1f8e8d2`
- [x] T3 · S1 S4 S5 · lista de buena fe: validación, categorías, historial y descarga · inline · `1f8e8d2`
- [x] T4 · S2 S3 S8 · ampliación del contrato (L3, aprobada en L5) · inline · `0232fa1`, `51d9b30`, `0a28536` (#176)
- [x] T5 · S2 S3 S5 S8 · portal familiar y totales del listado ADMIN sobre el contrato ampliado · inline · `160ab8c`, `c003ca4`; correcciones `c5eaa6a`; interfaz compartida `2ac8e73`, `11105e2` (#177)
- [x] T6 · S5 S6 S8 · demo de ambos roles, comparativas, verificación independiente, RDD y CI · inline
- [x] T7 · S9 · fechas legibles en Nacional y pruebas del libro (POI, paquete OOXML, borrador y versión, transferencia) · inline
- [x] T8 · S9 · E2E real de APM y Nacional, demo con el generador real y dos archivos para el usuario · inline
- [x] T9 · S10 · auditoría integral en el roadmap y la planificación · inline

## Log
### L1 — 2026-12-23 — Pedido
«Apruebo U9-BIS. Acepto el mecanismo actual de renovación documental mediante una nueva carga, conservando el historial. Mantener el correo federativo como configuración del servidor y documentar su verificación antes de producción. Antes de integrar, verificá que el diff definitivo del PR #173 contra main no incluya cambios duplicados o inesperados de U9. Autorizo integrar mediante merge commit los PR #173 → #174, verificando los controles obligatorios y la CI posterior de main entre cada integración. Después, comenzá U10.» El resto está textual en S1 a S7.

### L2 — 2026-12-23 — Auditoría
- **Diff de #173:** limpio; aporta solo `764022c`. GitHub muestra más archivos porque guarda una base anterior.
- **Límite de 50:** la tarjeta de inicio familiar pide `size=50`, ordenado por fecha descendente, y cuenta los pendientes solo ahí. El listado cuenta solo la página visible (10). «Tus pendientes» y el contador del menú leen `/familia/pendientes`, sin límite. Los tres números pueden diferir.
- **Otra diferencia:** `/familia/pendientes` solo mira deportistas activos; el listado muestra y permite responder por cualquier deportista vinculado. Un convocado dado de baja aparece como pendiente en un lugar y no en el otro.
- **Clasificar** pendientes, respondidas y cerradas con paginación necesita al servidor: hoy el portal solo tiene la página que pidió.
- **ADMIN:** el listado no informa respuestas; sumarlas desde la pantalla sería una consulta por fila (N+1). Todo lo demás se resuelve con los contratos actuales.
- **Historial de listas:** el servidor entrega las versiones en cualquier estado, pero la pantalla solo las muestra en `CERRADA`: al finalizar se perdía el acceso a lo confirmado.
- **Categoría de la lista:** el selector guardaba al cambiar, sin confirmación; con el teclado, cada flecha era una escritura.

### L3 — 2026-12-23 — Propuesta de contrato (pendiente de aprobación, no implementada)
Aditiva, sin migraciones, permisos ni reglas nuevas.
1. `GET /api/familia/competencias`: parámetro opcional `situacion` y campo `resumen`. Cada competencia visible cae en una sola:
   - `PENDIENTES`: falta al menos una respuesta que la familia todavía puede dar. Orden: vence antes, primero.
   - `RESPONDIDAS`: todo respondido y todavía se puede cambiar. Orden: fecha más próxima.
   - `CERRADAS`: ya no admite respuestas y la fecha no pasó (plazo vencido, cerrada, cancelada o ya no convocado). Orden: fecha más próxima.
   - `HISTORIAL`: finalizada o con la fecha pasada. Orden: más reciente primero.
   - `resumen`: cantidad por situación y `respuestasPendientes`. Sin el parámetro, la lista y su orden no cambian.
2. `GET /api/familia/pendientes`: las convocatorias sin responder usan el mismo alcance que el listado (todo deportista vinculado, activo o no). Misma forma de respuesta.
3. `GET /api/admin/competencias`: filtro opcional `tipo` e `incluirConvocatoria=true`, que suma por fila `convocados`, `participa`, `noParticipa` y `sinResponder` en una sola consulta para toda la página.

### L4 — 2026-12-23 — T2 y T3
- **RED:** las pruebas nuevas contra el código anterior dieron 10 fallas de 31; contra el nuevo, todas verdes.
- **Suite:** corre sola. En tres partes simultáneas satura la máquina y da fallas falsas por tiempo.
- **Visual:** 17 pantallas en 320, 390, 820 y 1280, en ambos temas (136 combinaciones): sin desbordes ni violaciones de axe. 60 comparativas antes/después de ADMIN.
- **Hallazgos corregidos al mirar:** una competencia cerrada decía «solo lectura» mientras la lista de buena fe se edita; una abierta con el límite vencido no se distinguía.
- **RDD:** `1f8e8d2` riesgo medio, `under_budget`: sin revisión nativa.
- **Riesgo:** ninguno de la lista; usa componentes y contratos existentes sin cambiarlos.

### L5 — 2026-12-23 — Aprobación de la ampliación
«Apruebo las tres ampliaciones del contrato backend propuestas para U10.» Detalle textual en S8. «Autorizo implementación, commits y publicación de los PR necesarios para completar U10.» «No integres ningún PR de U10 sin mi aprobación. No avances con U11. No actives banderas, no despliegues ni inicies Fase 10.»

### L6 — 2026-12-23 — T4
- **Una sola regla:** `ConvocatoriasFamilia` define el alcance y cuándo se puede responder; la usan listado, detalle, respuesta e inicio. Así los contadores no pueden divergir.
- **Inactivos:** `/familia/pendientes` lee también a los deportistas vinculados dados de baja, solo para convocatorias; no reciben `estados` ni tareas documentales.
- **Consultas:** el listado familiar hace 4 sentencias con una o con varias competencias. El de ADMIN hace 2 sin totales y 3 con totales.
- **Pruebas:** 1711 unitarias y 35 de base de datos sobre un PostgreSQL 17 descartable local, más `PendientesFamiliaDbTest` y `ConsolidadoRuntimeDbTest`.
- **Riesgo:** ítem 3 (contrato que otros consumen): verificación independiente al cierre.

### L7 — 2026-12-23 — T5 y verificación independiente de T4
- **CI:** `main` después del #174 (`514dda4`) terminó en verde en backend y frontend; #175 pasó 18 de 18 controles.
- **Verificación independiente de T4:** todos los puntos de backend de S8 aprobados, con 70 competencias aleatorias en 4 semillas y comparación contra el código anterior. Señaló una prueba faltante: la competencia de hoy todavía no es historial. Agregada en `51d9b30`; falla si se cambia el límite.
- **Una sola lectura:** el menú, la tarjeta del inicio y las secciones comparten `situacion=PENDIENTES&page=0&size=3`. El menú ya no pide `/familia/pendientes`.
- **RED:** las pruebas nuevas contra el código anterior dieron 32 fallas de 83.
- **Suite:** 2489 pruebas; una ajena superó sus 5 s con otra carga en la máquina y aprobó sola (25 de 25).
- **Visual:** 22 pantallas en 320, 390, 820 y 1280, en ambos temas (176 combinaciones): sin desbordes ni violaciones de axe. 72 comparativas de ambos roles.
- **Hallazgos corregidos al mirar:** en 320 px la pestaña elegida quedaba fuera de la vista; en tema oscuro el botón principal con el puntero encima tenía 4,0:1 de contraste (anterior a U10), ahora 6,3:1.
- **RDD:** los commits de pantalla son riesgo medio, `under_budget`: sin revisión nativa.

### L8 — 2026-12-23 — Revisión nativa, verificación de T5 y dependencia
- **RDD de T4:** revisión nativa autorizada (riesgo y confiabilidad), aprobada y con acuse. Dos sugerencias no bloqueantes: el orden de Respondidas y Cerradas no tenía prueba (agregada en `0a28536`); si un plazo vence durante la misma lectura, una fila puede figurar pendiente sin nadie que pueda responder, y la siguiente lectura lo corrige.
- **Verificación independiente de T5:** encontró cuatro defectos, corregidos con pruebas que fallan contra la versión anterior:
  1. Al responder desde el enlace del inicio, la competencia ya respondida quedaba fija en Pendientes.
  2. Al responder la última de la última página, por un instante se leía «No tenés respuestas pendientes».
  3. Si el club convocaba mientras tanto, el listado y las pestañas mostraban números distintos.
  4. Si fallaba la relectura después de responder, desaparecía la entrada «Competencias» del menú.
- **No corregido, por diseño:** con un servidor anterior sin `resumen`, las cuatro secciones mostrarían lo mismo. Pantallas y servidor se despliegan juntos.
- **Dependencia:** aviso GHSA-26pv-57r2-4g6r de `axios`, publicado hoy, hace fallar la auditoría en `main` y en todos los PR. La app no está expuesta (usa la base `/api`). Se actualiza a 1.22.0 en `90416ec`, en #175 por ser el primero.
- **Suite:** 2496 pruebas en verde, sola y con la dependencia nueva.

### L9 — 2026-12-23 — Cierre
- **Rechequeo independiente:** los cuatro defectos de T5 están corregidos y no hay bucles ni pedidos repetidos, aun con números que nunca coincidan. Queda un detalle menor: al responder una competencia abierta desde el inicio que no está en la primera página, el aviso «ya no está entre las pendientes» puede verse un instante antes del definitivo.
- **CI:** #176 y #177 (`c5eaa6a`), 18 de 18 controles con los E2E reales.
- **Prueba inestable de U9-BIS:** `documentos-federativos.real.spec.ts` falló una vez en #175 y pasó en la corrida gemela del mismo commit. Tocaba el botón antes de que cargaran los documentos; ahora espera esa carga. La pantalla se comporta como se diseñó.
- **Pendiente:** aprobación del usuario. Orden de integración: #175, #176, #177.

### L10 — 2026-12-23 — Excel que no abre y planificación de Fase 10
«Antes de aprobar U10, detecté un problema durante mi revisión manual.» Detalle textual en S9. Puntos de Fase 10: «SEO técnico y metadatos de páginas públicas. Exclusión de indexación de contenido privado. Alertas, mensajes de error y confirmaciones. Validación de todos los campos del sistema, frontend y backend. Restricciones de longitud, caracteres, formatos y fechas. Prevención de envíos duplicados. Integridad y seguridad de archivos. Rendimiento, consultas SQL, caché y pruebas de carga. Seguridad de autenticación, autorización y sesiones. Protección de datos personales de menores. Seguridad de infraestructura, backups y monitoreo.» «Autorizo investigar y corregir el problema del Excel, incorporar pruebas y actualizar los PR correspondientes, respetando ODD, verificación independiente, RDD y CI.»
- **Causa del aviso:** solo la demo. Su backend simulado entregaba un texto de 62 bytes con extensión y tipo de Excel. Excel 16 reproduce el mismo mensaje con ese archivo.
- **Sistema real:** Excel 16 abre sin reparar 12 libros (APM y Nacional, de 1 a 30 deportistas). Como control, rechaza dos libros dañados a propósito.
- **Defecto real encontrado:** en Nacional, las fechas de nacimiento se ven `########`. La plantilla usa año de dos cifras y el generador lo cambia a cuatro, que no entran en la columna. El valor es correcto, por eso POI no lo detectaba. Se corrige con «reducir hasta ajustar» en esas celdas; no cambian la plantilla ni los anchos.
- **Mismo defecto en el número de orden:** en Nacional, desde el deportista 10 se veía `#`. Misma corrección.
- **RED/GREEN:** `ListaExcelNacionalTest` falla en 4 de 6 casos sin cada corrección. El lector de los E2E rechaza texto con extensión de Excel, archivos truncados, leídos como texto y con un byte cambiado.
- **Recorrido real local:** navegador, backend y PostgreSQL descartable: 5 de 5 escenarios de `competencias.real.spec.ts`. La versión descargada tiene el mismo SHA-256 que registró el servidor.
- **Excel 16:** cuatro archivos del sistema real y cinco de la demo, en los dos formatos, borradores y versiones: abren sin reparar, sin celdas ilegibles ni fórmulas con error.
- **Demo:** la descarga pasa por el generador real del backend con los datos de la pantalla. Si no responde, muestra un error y no entrega un archivo.
- **LibreOffice:** no está instalado; la herramienta independiente fue Excel, junto con el lector propio de los E2E.

### L11 — 2026-12-23 — Verificación independiente de S9 y S10
- **Excel:** aprobado. Plantillas intactas; comparado celda por celda con el código anterior, solo cambia el estilo de las columnas A y F de Nacional. Los once puntos de Fase 10 están y ninguno figura iniciado.
- **Comprobadores:** dejaban pasar daños que Excel rechaza (cierre o directorio del ZIP, XML mal cerrado, filas fuera de orden, texto compartido inexistente, una fórmula reemplazada por su valor). Corregido; cada caso quedó como prueba.
- **Pendiente menor, anterior a U10:** un número de corredor de 7 cifras o más se ve en notación científica. Anotado para Fase 10 (A5).
- **RDD:** riesgo medio, `under_budget`: sin revisión nativa. Suite del backend: 1726 en verde antes de esta tanda.
