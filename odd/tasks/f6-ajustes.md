# Ajustes de Fase 6 y descubrimiento condicionado de Fase 7
Base afb4e10 · fix/f6-ajustes y fix/f6-estabilidad-extension · stacked-to-main (255 líneas de código, pruebas y documentación más esta bitácora).
Pruebas: Maven verify y -Pdb-tests, Vitest, lint, build y npm test de extensión.

## Specs
S1. Advertencias por licencia

- APM: licencia Federativa o Nacional aprobada y vigente.
- NACIONAL: exclusivamente licencia Nacional aprobada y vigente.
- Una solicitud de cambio a Nacional pendiente de aprobación no satisface el requisito de una competencia Nacional.
- Una licencia Federativa anterior conserva su validez para APM mientras siga vigente.
- Las licencias vencidas, inexistentes o incompatibles generan advertencias.
- Evaluar la licencia de la temporada correspondiente.
- Mantener las advertencias exclusivamente visibles para ADMIN, sin bloquear convocatorias ni confirmaciones.
- Documentar la matriz como regla interna, sujeta a confirmación de los requisitos federativos de 2027.

S2. Concurrencia

- Corregí la carrera entre desconvocatoria en borrador y publicación.
- Garantizá consistencia transaccional y preservación del historial.
- Incorporá pruebas de regresión que reproduzcan la concurrencia.

S3. Navegación familiar

- Incorporá Competencias al menú de navegación familiar.
- Respetá las banderas, permisos, diseño responsive y accesibilidad existentes.

S4. Estabilidad de CI

- Investigá y corregí las pruebas intermitentes de la extensión de Google Forms en un PR independiente.
- Identificá la causa de las fallas.
- No ocultes errores mediante reintentos indiscriminados.
- No debilites la cobertura ni elimines comprobaciones necesarias.

S5. Reglas de negocio confirmadas

- Existen únicamente dos formatos de exportación: APM y Nacional.
- Se genera una única lista de buena fe por competencia.
- Federados, Intermedia y las demás divisionales correspondientes se incluyen conjuntamente en la misma planilla.
- No generar archivos separados por divisional.
- No solicitar al ADMIN que seleccione entre Federados e Intermedia.
- Incluir los deportistas confirmados de una competencia cerrada.
- Conservar las categorías y divisionales individuales según el formato real utilizado.
- Analizar cuál es la estructura efectivamente utilizada para la lista unificada, sin asumir que las hojas disponibles implican exportaciones separadas.

S6. Relevamiento técnico y funcional

- Estructura exacta de ambas planillas.
- Mapeo de columnas, celdas y fórmulas.
- Estilos, logos, validaciones, hojas auxiliares y celdas combinadas.
- Categorías, números de corredor y ordenamiento.
- Entrenadores, delegados y demás funciones.
- Correspondencia entre los datos requeridos y el modelo existente.
- Datos faltantes y posibles decisiones de negocio.
- Capacidad de las plantillas y tratamiento de filas adicionales.
- Generación mediante Apache POI.
- Versionado de plantillas por temporada.
- Validaciones previas a la exportación.
- Privacidad, autorización, auditoría y concurrencia.
- Estrategia de pruebas automatizadas y preservación del formato Excel.

Los archivos originales contienen datos personales. No incorporarlos al repositorio, Engram, logs, fixtures, PRs ni evidencias públicas. Utilizar plantillas sanitizadas y datos sintéticos.

No asumir que los formatos 2026 serán válidos para 2027.

## ETAPA 4 — Informe final

Presentá:

- Estado de los ajustes de Fase 6.
- PRs integrados y resultados de CI.
- Correcciones de estabilidad.
- Diseño funcional y técnico propuesto para Fase 7.
- División en unidades ODD.
- Decisiones de negocio que requieran mi aprobación.

Autorizo implementar e integrar los ajustes de Fase 6, pero NO implementar código funcional de Fase 7 hasta aprobar su diseño.

Avanzá sin confirmaciones intermedias innecesarias, salvo bloqueantes reales, decisiones funcionales imprescindibles o consentimiento obligatorio.

No iniciar Fase 8, no activar banderas y no desplegar.

S5. Cumplí ODD, verificación independiente, RDD y CI según corresponda.

Autorizo commits, publicación, merge y verificación posterior de main cuando todos los controles obligatorios pasen.

Actualizá la documentación y Engram.

No actives banderas ni despliegues.


S6. Una vez integrados los ajustes anteriores y comprobada la CI de main, comenzá exclusivamente el descubrimiento y diseño de Fase 7.

Las planillas reales estarán disponibles fuera del repositorio:

- ~/banfield-insumos/fase7/LBF-APM-Noviembre-Banfield.xlsx
- ~/banfield-insumos/fase7/LBF-Banfield-Noviembre-Rosario.xlsx

### Reglas de negocio confirmadas

- Existen únicamente dos formatos de exportación: APM y Nacional.
- Se genera una única lista de buena fe por competencia.
- Federados, Intermedia y las demás divisionales correspondientes se incluyen conjuntamente en la misma planilla.
- No generar archivos separados por divisional.
- No solicitar al ADMIN que seleccione entre Federados e Intermedia.
- Incluir los deportistas confirmados de una competencia cerrada.
- Conservar las categorías y divisionales individuales según el formato real utilizado.
- Analizar cuál es la estructura efectivamente utilizada para la lista unificada, sin asumir que las hojas disponibles implican exportaciones separadas.

### Relevamiento técnico y funcional

- Estructura exacta de ambas planillas.
- Mapeo de columnas, celdas y fórmulas.
- Estilos, logos, validaciones, hojas auxiliares y celdas combinadas.
- Categorías, números de corredor y ordenamiento.
- Entrenadores, delegados y demás funciones.
- Correspondencia entre los datos requeridos y el modelo existente.
- Datos faltantes y posibles decisiones de negocio.
- Capacidad de las plantillas y tratamiento de filas adicionales.
- Generación mediante Apache POI.
- Versionado de plantillas por temporada.
- Validaciones previas a la exportación.
- Privacidad, autorización, auditoría y concurrencia.
- Estrategia de pruebas automatizadas y preservación del formato Excel.

Los archivos originales contienen datos personales. No incorporarlos al repositorio, Engram, logs, fixtures, PRs ni evidencias públicas. Utilizar plantillas sanitizadas y datos sintéticos.

No asumir que los formatos 2026 serán válidos para 2027.

## ETAPA 4 — Informe final

Presentá:

- Estado de los ajustes de Fase 6.
- PRs integrados y resultados de CI.
- Correcciones de estabilidad.
- Diseño funcional y técnico propuesto para Fase 7.
- División en unidades ODD.
- Decisiones de negocio que requieran mi aprobación.

Autorizo implementar e integrar los ajustes de Fase 6, pero NO implementar código funcional de Fase 7 hasta aprobar su diseño.

Avanzá sin confirmaciones intermedias innecesarias, salvo bloqueantes reales, decisiones funcionales imprescindibles o consentimiento obligatorio.

No iniciar Fase 8, no activar banderas y no desplegar.

## Tasks
- T1 S2 delegada (paralela, BD) integrada 3b520c0 (#134), RDD aprobado.
- T2 S4 delegada (paralela, extensión aislada) ce6b12f, PR #131 integrado con CI verde; no se determinó la causa interna del crash.
- T3 S1 inline (consulta ADMIN) integrada c19f2bf (#133).
- T4 S3 inline (menú) integrada c70fb7f (#132).
- T5 S5 inline (integración y CI) ajustes integrados, cierre documental separado.
- T6 S6 inline (diseño e informe, solo tras T5) en descubrimiento.

## Log
- L1 (2026-12-15):
```text
Continuamos el desarrollo del proyecto Patín Carrera Banfield San Pedro desde Codex porque Claude Code agotó su límite semanal.

Recuperá el contexto mediante Engram, AGENTS.md, ODD, ROADMAP.md, documentos de diseño y estado del repositorio.

Respetá las asignaciones de modelos y reasoning effort configuradas por Gentle AI. No sustituyas arbitrariamente los modelos de los agentes delegados.

## ETAPA 1 — Recuperación del estado

Último estado conocido:

- U22 cerrada e integrada.
- Fase 6 cerrada en código mediante PRs #124 a #130.
- Último commit informado de main: afb4e10.
- CI de backend y frontend en verde.
- COMPETENCIAS_HABILITADAS=false.
- Ninguna fase desplegada.
- Fases 7 y 8 sin implementar.

IMPORTANTE: Claude nunca recibió las instrucciones de los ajustes posteriores de Fase 6 que se detallan a continuación. No los consideres implementados.

Verificá origin/main, CI, PRs, ramas y worktrees existentes. No descartes cambios locales, no sobrescribas trabajo previo y no utilices operaciones destructivas.

Creá un worktree independiente basado en main actualizado.

## ETAPA 2 — Ajustes finales de Fase 6

Apruebo el cierre original de Fase 6 y autorizo implementar los siguientes ajustes focalizados.

### Advertencias por licencia

- APM: licencia Federativa o Nacional aprobada y vigente.
- NACIONAL: exclusivamente licencia Nacional aprobada y vigente.
- Una solicitud de cambio a Nacional pendiente de aprobación no satisface el requisito de una competencia Nacional.
- Una licencia Federativa anterior conserva su validez para APM mientras siga vigente.
- Las licencias vencidas, inexistentes o incompatibles generan advertencias.
- Evaluar la licencia de la temporada correspondiente.
- Mantener las advertencias exclusivamente visibles para ADMIN, sin bloquear convocatorias ni confirmaciones.
- Documentar la matriz como regla interna, sujeta a confirmación de los requisitos federativos de 2027.

### Concurrencia

- Corregí la carrera entre desconvocatoria en borrador y publicación.
- Garantizá consistencia transaccional y preservación del historial.
- Incorporá pruebas de regresión que reproduzcan la concurrencia.

### Navegación familiar

- Incorporá Competencias al menú de navegación familiar.
- Respetá las banderas, permisos, diseño responsive y accesibilidad existentes.

### Estabilidad de CI

- Investigá y corregí las pruebas intermitentes de la extensión de Google Forms en un PR independiente.
- Identificá la causa de las fallas.
- No ocultes errores mediante reintentos indiscriminados.
- No debilites la cobertura ni elimines comprobaciones necesarias.

Cumplí ODD, verificación independiente, RDD y CI según corresponda.

Autorizo commits, publicación, merge y verificación posterior de main cuando todos los controles obligatorios pasen.

Actualizá la documentación y Engram.

No actives banderas ni despliegues.

## ETAPA 3 — Descubrimiento de Fase 7: listas de buena fe

Una vez integrados los ajustes anteriores y comprobada la CI de main, comenzá exclusivamente el descubrimiento y diseño de Fase 7.

Las planillas reales estarán disponibles fuera del repositorio:

- ~/banfield-insumos/fase7/LBF-APM-Noviembre-Banfield.xlsx
- ~/banfield-insumos/fase7/LBF-Banfield-Noviembre-Rosario.xlsx

### Reglas de negocio confirmadas

- Existen únicamente dos formatos de exportación: APM y Nacional.
- Se genera una única lista de buena fe por competencia.
- Federados, Intermedia y las demás divisionales correspondientes se incluyen conjuntamente en la misma planilla.
- No generar archivos separados por divisional.
- No solicitar al ADMIN que seleccione entre Federados e Intermedia.
- Incluir los deportistas confirmados de una competencia cerrada.
- Conservar las categorías y divisionales individuales según el formato real utilizado.
- Analizar cuál es la estructura efectivamente utilizada para la lista unificada, sin asumir que las hojas disponibles implican exportaciones separadas.

### Relevamiento técnico y funcional

- Estructura exacta de ambas planillas.
- Mapeo de columnas, celdas y fórmulas.
- Estilos, logos, validaciones, hojas auxiliares y celdas combinadas.
- Categorías, números de corredor y ordenamiento.
- Entrenadores, delegados y demás funciones.
- Correspondencia entre los datos requeridos y el modelo existente.
- Datos faltantes y posibles decisiones de negocio.
- Capacidad de las plantillas y tratamiento de filas adicionales.
- Generación mediante Apache POI.
- Versionado de plantillas por temporada.
- Validaciones previas a la exportación.
- Privacidad, autorización, auditoría y concurrencia.
- Estrategia de pruebas automatizadas y preservación del formato Excel.

Los archivos originales contienen datos personales. No incorporarlos al repositorio, Engram, logs, fixtures, PRs ni evidencias públicas. Utilizar plantillas sanitizadas y datos sintéticos.

No asumir que los formatos 2026 serán válidos para 2027.

## ETAPA 4 — Informe final

Presentá:

- Estado de los ajustes de Fase 6.
- PRs integrados y resultados de CI.
- Correcciones de estabilidad.
- Diseño funcional y técnico propuesto para Fase 7.
- División en unidades ODD.
- Decisiones de negocio que requieran mi aprobación.

Autorizo implementar e integrar los ajustes de Fase 6, pero NO implementar código funcional de Fase 7 hasta aprobar su diseño.

Avanzá sin confirmaciones intermedias innecesarias, salvo bloqueantes reales, decisiones funcionales imprescindibles o consentimiento obligatorio.

No iniciar Fase 8, no activar banderas y no desplegar.
```
- L2: «autorizo» (Git y gh para este repositorio). #122–130 integrados, CI de main verde. Worktrees nuevos independientes. CI 49434835382 intentos 1 y 2, 49421573440 y 49410645943 intento 1: fallos en abrir().
- L3: Regresión concurrente compilada; falta socket Docker incluso fuera del sandbox. Extensión: 5 caídas de página en Chromium, 3 escenarios; 3/3 y 29/29 locales sin reproducir. Sin reintentos.
- L4: T4 RED enlace ausente; GREEN 76 pruebas focalizadas. Suite inicial 2 fallos por nueva URL. Se limita el menú a la página mínima fuera de Inicio y Competencias, y se comprueba el conjunto exacto de peticiones. Vitest 2266/2266, lint y build OK (avisos Zod y chunk). c70fb7f RDD medium under_budget, 47 líneas. Reversión: unidad de navegación completa.
- L5: T3 y T1: pruebas de matriz y carrera sin commit, compilan. Maven -Pdb-tests: 12 errores de infraestructura (Testcontainers sin Docker), sin RED funcional. Reanudar con Docker local. No se ha publicado ni iniciado F7.
- L6: «ya esta». Testcontainers local operativo. RED 2 fallos funcionales de 12: falta SIN_LICENCIA_VIGENTE en Nacional y se expone una baja de borrador en el portal.
- L7: T3 c19f2bf (+48/-7): ConsolidadoRuntimeDbTest 4/4 con PostgreSQL. Matriz interna documentada; reversión por unidad. RDD tramo afb4e10..c19f2bf medium under_budget. T2 nuevo ensayo: aislar el perfil y el worker persistente entre casos.
- L8: T1 GREEN dos órdenes, historial y permisos, 22/22 y suite DB 1401/1401. Inventario de migraciones actualizado tras único fallo; Mockito requiere salir del sandbox. Clean verify 1657/1657. T2 ce6b12f (+35/-15) RDD medium under_budget, RED perfil heredado y acuse obsoleto, GREEN 31/31 y focalizadas 3/3. No se demostró causalidad del crash del renderer. Reversión independiente de pruebas.
- L9: Verificación independiente S1–S3 sin bloqueantes (21 DB, 50 Vitest); S4 parcial (3 Chromium). T1 3b520c0 (+100/-3), riesgo 1 y 4. Reversión: lector previo compatible con esquema ampliado; no revertir datos ni editar V41. S5 pendiente de consentimiento RDD y CI.
- L10: «granted». RDD review-839e366f9e746a62 aprobado y reconocido (authority burned) para afb4e10..3b520c0, 205 líneas/11 archivos. Advertencia no bloqueante R3-001 en V41CompetenciaDbTest.java:308. Con extensión (50) y bitácora (más de 287), supera 400 líneas acumuladas; elegir estrategia antes de publicar. Sin cambios de banderas ni despliegue.
- L11: «autorizo» (stacked-to-main). Orden: ce6b12f extensión, c70fb7f navegación, c19f2bf licencias, 3b520c0 concurrencia, bitácora. Cada PR se verifica y se integra por separado.
- L12: «segui». Recuperación sin tocar el checkout original: los worktrees de /tmp faltan, pero Git conserva los commits y Engram la bitácora. Continuación en docs/f6-ajustes. #131 integrado bd6cf3c, CI de main 49612298881 y 49612298798 en verde. Pasaron ambas ejecuciones de extensión del PR. Un fallo de foco de ADMIN en Vitest pasó en la otra ejecución, aislado localmente y en una repetición dirigida del job.
- L13: #132 menú familiar integrado 02afcd5, 18 controles verdes y main 49706014203/49706014222 aprobados.
- L14: #133 matriz de licencias integrada 03b7a4b, 18 controles verdes y main 49713268782/49713268778 aprobados.
- L15: #134 concurrencia integrada aba6114, 18 controles verdes y main 49720364205/49720364129 aprobados. Los cuatro cambios funcionales están integrados. Solo se habilita el descubrimiento de F7. Sin despliegue.
