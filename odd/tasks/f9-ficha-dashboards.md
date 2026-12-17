# Fase 9 · Ficha integral, dashboards y auditoría

Estrategia: stacked-to-main, una PR por unidad. Runner: Maven (`-Pdb-tests` para base), Vitest, Playwright. Sin banderas, sin despliegue, sin Fase 10.

## Specs

- S1 (ficha): «reutilizar las funcionalidades existentes e incorporar empadronamiento, participaciones y estados resumidos de cada bloque. Temporada actual por defecto, con acceso a las anteriores.» RF-08: el estado de cada bloque sin navegar a más de una pantalla adicional para el detalle.
- S2 (ADMIN): «mostrar deportistas activos, documentos por revisar, aptos pendientes de la temporada activa, empadronamientos sin terminar y próxima competencia con sus respuestas pendientes.» «Los indicadores deben servir como acceso directo a los listados y tareas correspondientes.»
- S3 (FAMILIA): «mostrar tareas accionables agrupadas por deportista, con acceso directo al circuito correspondiente. Indicar claramente cuando todo está al día.»
- S4 (auditoría): «consulta paginada y filtrable exclusivamente para ADMIN de su escuela. Registrar las consultas sin exponer datos sensibles innecesarios.» Sin IP ni navegador en la tabla.
- S5 (conservación): «mantener los eventos sin borrado automático por ahora, respetando el mínimo de 12 meses. La política definitiva de retención y depuración se resolverá en Fase 10.»
- S6 (módulos): «No mostrar módulos deshabilitados ni generar pendientes derivados de ellos.»
- S7 (interfaz): «Priorizar una interfaz sencilla, coherente con el diseño existente, accesible y adaptada a celulares.»
- S8 (mediciones): mediciones locales de rendimiento y pruebas de accesibilidad previstas (axe, 360 px, p95 local).

Supuestos (no pedidos): módulo de competencias = `banfield.competencias.habilitado`; empadronamiento = `banfield.empadronamiento.habilitado`; tareas documentales de FAMILIA = `documentos.carga.habilitada`; bloques documentales ADMIN = `documentos.storage.habilitado`. «Apto pendiente» = apto de la temporada activa en estado distinto de cumplido. «Sin terminar» = sin trámite o en un estado distinto de `EMPADRONADO`.

## Tasks

- F9-1 · S1 S6 S7 · inline · implementada: pruebas focalizadas en verde; verificación y publicación pendientes.
- F9-2 · S2 S6 S7 · inline · implementada: pruebas en verde; verificación y publicación pendientes.
- F9-3 · S3 S6 S7 · inline · implementada: pruebas en verde; verificación y publicación pendientes.
- F9-4 · S4 S7 · inline · implementada: pruebas en verde; verificación y publicación pendientes.
- F9-5 · S5 · inline · documentada en `docs/SEGURIDAD.md`: sin borrado automático; publicación pendiente.
- F9-6 · S7 S8 · inline · implementada: E2E `f9.real.spec.ts` (axe, 360 px y tiempos locales) en verde; verificación y publicación pendientes.

## Log

- L1 (2026-12-17): «Apruebo las cinco recomendaciones y autorizo la implementación completa de Fase 9, desde F9-1 hasta F9-6.» «Ejecutá las seis unidades ODD propuestas, utilizando stacked-to-main.» Autorizados commits, push, PR, merge y verificación de main cuando pasen los controles obligatorios. «No solicites nuevas autorizaciones para decisiones ya aprobadas. No actives banderas, no despliegues y no inicies Fase 10.»
- L2 (2026-12-17): recomendaciones aprobadas: indicadores separados; tareas de familia = documentos faltantes u observados, apto pendiente y competencias sin responder; participaciones de la temporada actual con acceso a anteriores; auditoría ADMIN sin IP ni navegador, registrando la consulta; conservación sin borrado automático.
- 2026-12-17 · Evidencia F9-6 (local, rol runtime restringido, 500 deportistas sintéticos y 50.000 eventos de auditoría, 100 pedidos secuenciales por ruta): p95 inicio ADMIN 47 ms, aptos pendientes 10 ms, resumen 17 ms, auditoría 31 ms, filtros 17 ms, pendientes FAMILIA 15 ms; carga de /admin 432 ms y de /familia 446 ms. La medición en producción queda para la Fase 10.
- 2026-12-17 · Supuestos F9-2: «apto pendiente» cuenta todos los deportistas activos; «empadronamiento sin terminar» usa la población del panel (deportistas con datos en la temporada activa).
- 2026-12-17 · Verificación independiente (sonnet, alta): sin fallas de aislamiento, autorización ni columnas sensibles; 3 bloqueantes corregidos en una tanda (apto sin fila deportiva, apto vencido no renovable, acciones de base fuera del filtro) más paginación, filtro de recurso en la autoauditoría y fechas extremas. Seguimientos abiertos: «Ver apto» no conserva la temporada elegida; «Está todo al día» también aparece sin deportistas activos.
- 2026-12-17 · RDD (consentida por corte): F9-1+F9-2 aprobada (`review-87c0f26c195f8324`); F9-3+F9-4 aprobada (`review-ae5643867cd1612f`). F9-5 (solo documentación) y F9-6 (riesgo medio, bajo presupuesto) sin revisión. Observaciones no bloqueantes para trabajo posterior: la ficha muestra la temporada anterior mientras carga la nueva y sus tarjetas no se refrescan con acciones de la misma pantalla; faltan pruebas de próxima competencia, de exclusiones de pendientes, de competencias sin responder, de aislamiento entre escuelas en auditoría y de la página de aptos pendientes; la paginación anclada por id puede desfasarse si el orden de id y fecha difiere, y «Siguiente» queda activo mientras carga un filtro nuevo; una página posterior vacía queda en blanco; no se avisa si fallan las opciones de filtro.
