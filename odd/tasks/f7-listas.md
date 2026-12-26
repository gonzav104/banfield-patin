# Fase 7 · Listas de buena fe
Base origin/main 2d898df · feat/f7-1-plantillas y worktrees por unidad · ask-on-risk (estimación inicial: 3000 líneas, 477 confirmadas).
Pruebas: Maven clean verify y verify -Pdb-tests, Vitest, lint, build, Playwright, comparación OOXML y tiempo de 30 participantes.

## Specs
S1. **Formatos de exportación**

- APM: utilizar su plantilla correspondiente.
- Nacional: utilizar siempre la hoja Intermedia.
- No separar Federados e Intermedia ni incorporar un selector de divisional.
- Todos los deportistas confirmados deben aparecer juntos en una única lista por competencia.
- Generar archivos Excel editables, preservando los estilos, logos, fórmulas, formatos y configuración de impresión de las plantillas oficiales.

S2. **Categorías deportivas**

El orden obligatorio es:
- Mayor.
- Juvenil.
- Cuarta.
- Quinta.
- Sexta.
- Promocional.

El instructivo establece las siguientes edades al 31 de diciembre de la temporada:

- Mayor: 18 años en adelante.
- Juvenil: 15 a 17 años.
- Cuarta: 13 y 14 años.
- Quinta: 11 y 12 años.
- Sexta: 9 y 10 años.
- Promocional: 7 y 8 años.

Calcular automáticamente la categoría según el nacimiento y la temporada correspondiente, sin fijar los años de nacimiento de 2026 en el código.

Permitir que ADMIN ajuste la categoría cuando corresponda una excepción deportiva. La categoría definitiva debe ser la utilizada en la exportación.

Las excepciones federadas de Cuarta y Juvenil y las categorías no contempladas, como Transición, no deben resolverse con reglas inventadas.

Dentro de una misma categoría, utilizar el apellido y nombre como criterio secundario de ordenamiento.

S3. **Instructivo y plantillas**

Analizá los tres archivos de `~/banfield-insumos/fase7/`:

- LBF-APM-Noviembre-Banfield.xlsx
- LBF-Banfield-Noviembre-Rosario.xlsx
- Modelo LBF - carrera(1).xlsx

Respetá especialmente:

- Apellido primero y nombres después.
- Formatos de fecha, texto y números.
- La fórmula de licencia de la plantilla Nacional. No sobrescribirla con un valor manual.
- Ampliación automática de filas, conservando fórmulas, numeración, estilos y configuración de impresión.

No publiques los archivos originales si contienen datos personales. Generá plantillas sanitizadas y fixtures sintéticos.

S4. **Responsables deportivos**

El entrenador y el delegado son habitualmente los mismos.

Configuralos como valores predeterminados del club, permitiendo que ADMIN los modifique para una competencia cuando sea necesario. Respetá los campos y funciones exigidos por cada plantilla.

S5. **Flujo administrativo**

- Generar la Lista de Buena Fe a partir de los deportistas confirmados en la competencia.
- Mostrar una vista previa y los datos faltantes antes de exportar.
- No inventar datos ni completar campos desconocidos con valores ficticios.
- Permitir regenerar la lista durante su preparación.
- Permitir que ADMIN confirme una versión definitiva.
- Conservar el historial de las versiones definitivas sin sobrescribirlas.
- Mantener las advertencias de licencia y apto según las reglas aprobadas en Fase 6, sin introducir nuevos bloqueos deportivos no autorizados.

S6. **Implementación y controles**

Ejecutá las seis unidades aprobadas:

- F7-1: Plantillas sanitizadas y contrato anual.
- F7-2: Datos faltantes y responsables deportivos.
- F7-3: Selección y validación de confirmados.
- F7-4: Exportación APM mediante Apache POI.
- F7-5: Exportación Nacional unificada.
- F7-6: Interfaz ADMIN, seguridad, concurrencia y pruebas integrales.

Verificá el requisito de generar una lista de 30 participantes en un máximo de cinco segundos.

Trabajá desde origin/main en worktrees separados, sin modificar los cambios existentes del checkout principal.

Cumplí ODD, verificación independiente, RDD y CI según corresponda. Probá los archivos Excel generados, incluyendo fórmulas, categorías, ampliación de filas y ausencia de datos residuales.

Autorizo commits, push, apertura de PR, merge y verificación posterior de main cuando todos los controles obligatorios pasen.

Avanzá de manera autónoma entre unidades. No solicites autorización para cada tarea ya contemplada. Detenete únicamente ante una decisión de negocio que no pueda resolverse con el diseño aprobado o ante un bloqueo real.

No actives banderas, no despliegues y no inicies Fase 8.

## Tasks
- F7-1 · S1 S3 S6 · inline, contrato previo a adaptadores · integrada · 533cc4c y a0eedeb, PR #136, main f924b81.
- F7-2 · S4 S5 S6 (S2 pasa a F7-3) · inline, depende del contrato · integrada · 8e83cd7 y 9a4a569, PR #137.
- F7-3 · S2 S4 S5 S6 · inline, depende de fuentes y roles · integrada · f9cb5ac y 0d0cf6a, PR #138.
- F7-4 · S1 S3 S5 S6 · delegada si se habilita paralelismo con F7-5, adaptador APM · integrada, verificada y RDD aprobada · PR #139.
- F7-5 · S1 S3 S5 S6 · delegada si se habilita paralelismo con F7-4, adaptador Nacional · integrada, verificada y RDD aprobada · PR #140.
- F7-6 · S1–S6 · inline, integración dependiente de adaptadores · integrada, verificada y RDD aprobada · 7093542 y 3389db3, PR #141, main 3c62b04.

## Log
- L1 (2026-12-16):
```text
Apruebo el diseño de Fase 7 y autorizo la implementación completa de F7-1 a F7-6.

Incorporá las siguientes decisiones definitivas al diseño y al ODD antes de implementar.

**1. Formatos de exportación**

- APM: utilizar su plantilla correspondiente.
- Nacional: utilizar siempre la hoja Intermedia.
- No separar Federados e Intermedia ni incorporar un selector de divisional.
- Todos los deportistas confirmados deben aparecer juntos en una única lista por competencia.
- Generar archivos Excel editables, preservando los estilos, logos, fórmulas, formatos y configuración de impresión de las plantillas oficiales.

**2. Categorías deportivas**

El orden obligatorio es:
- Mayor.
- Juvenil.
- Cuarta.
- Quinta.
- Sexta.
- Promocional.

El instructivo establece las siguientes edades al 31 de diciembre de la temporada:

- Mayor: 18 años en adelante.
- Juvenil: 15 a 17 años.
- Cuarta: 13 y 14 años.
- Quinta: 11 y 12 años.
- Sexta: 9 y 10 años.
- Promocional: 7 y 8 años.

Calcular automáticamente la categoría según el nacimiento y la temporada correspondiente, sin fijar los años de nacimiento de 2026 en el código.

Permitir que ADMIN ajuste la categoría cuando corresponda una excepción deportiva. La categoría definitiva debe ser la utilizada en la exportación.

Las excepciones federadas de Cuarta y Juvenil y las categorías no contempladas, como Transición, no deben resolverse con reglas inventadas.

Dentro de una misma categoría, utilizar el apellido y nombre como criterio secundario de ordenamiento.

**3. Instructivo y plantillas**

Analizá los tres archivos de `~/banfield-insumos/fase7/`:

- LBF-APM-Noviembre-Banfield.xlsx
- LBF-Banfield-Noviembre-Rosario.xlsx
- Modelo LBF - carrera(1).xlsx

Respetá especialmente:

- Apellido primero y nombres después.
- Formatos de fecha, texto y números.
- La fórmula de licencia de la plantilla Nacional. No sobrescribirla con un valor manual.
- Ampliación automática de filas, conservando fórmulas, numeración, estilos y configuración de impresión.

No publiques los archivos originales si contienen datos personales. Generá plantillas sanitizadas y fixtures sintéticos.

**4. Responsables deportivos**

El entrenador y el delegado son habitualmente los mismos.

Configuralos como valores predeterminados del club, permitiendo que ADMIN los modifique para una competencia cuando sea necesario. Respetá los campos y funciones exigidos por cada plantilla.

**5. Flujo administrativo**

- Generar la Lista de Buena Fe a partir de los deportistas confirmados en la competencia.
- Mostrar una vista previa y los datos faltantes antes de exportar.
- No inventar datos ni completar campos desconocidos con valores ficticios.
- Permitir regenerar la lista durante su preparación.
- Permitir que ADMIN confirme una versión definitiva.
- Conservar el historial de las versiones definitivas sin sobrescribirlas.
- Mantener las advertencias de licencia y apto según las reglas aprobadas en Fase 6, sin introducir nuevos bloqueos deportivos no autorizados.

**6. Implementación y controles**

Ejecutá las seis unidades aprobadas:

- F7-1: Plantillas sanitizadas y contrato anual.
- F7-2: Datos faltantes y responsables deportivos.
- F7-3: Selección y validación de confirmados.
- F7-4: Exportación APM mediante Apache POI.
- F7-5: Exportación Nacional unificada.
- F7-6: Interfaz ADMIN, seguridad, concurrencia y pruebas integrales.

Verificá el requisito de generar una lista de 30 participantes en un máximo de cinco segundos.

Trabajá desde origin/main en worktrees separados, sin modificar los cambios existentes del checkout principal.

Cumplí ODD, verificación independiente, RDD y CI según corresponda. Probá los archivos Excel generados, incluyendo fórmulas, categorías, ampliación de filas y ausencia de datos residuales.

Autorizo commits, push, apertura de PR, merge y verificación posterior de main cuando todos los controles obligatorios pasen.

Avanzá de manera autónoma entre unidades. No solicites autorización para cada tarea ya contemplada. Detenete únicamente ante una decisión de negocio que no pueda resolverse con el diseño aprobado o ante un bloqueo real.

No actives banderas, no despliegues y no inicies Fase 8.
```
- L2: Base verificada con ambos workflows verdes. Dos ejemplares de noviembre presentes; falta el tercer archivo solicitado. No sustituir el modelo con el ejemplo de Rosario. Decisiones en docs/F7-LISTAS-DE-BUENA-FE.md.
- L3: «listo». Tres ZIP válidos. Modelo Nacional: Intermedia 13:20, técnico y delegado 21:22. B13 y B20 están vacías; restaurar el patrón relativo +G de B14:B19 y Rosario sin usar valores manuales. Instructivo remite las excepciones al reglamento nacional, no inferirlas. Diseño base 533cc4c: RDD pasivo.
- L4: «granted». a0eedeb (+163/-4): RED ausencias y JPEG con cola; GREEN contrato 3/3, clean verify 1660/1660. Revisión independiente: retiro de 3952 bytes tras EOI confirmado sin alterar imagen. Riesgo 2 (privacidad). RDD review-4024142548229b5b aprobado y reconocido, R3-001 y R3-002 informativas en PlantillaAnualTest. Sin publicación aún. Pendientes pruebas de exportación con POI en las unidades siguientes.
- L5 (2026-12-17): «Confirmo la estrategia stacked-to-main para toda la Fase 7, igual que en Fase 6.» y «Autorizo la excepción de tamaño de F7-1 debidamente documentada.» F7-1 supera las 400 líneas (diff contra main cercano a 480): 204 son esta bitácora y 107 el diseño; código y pruebas suman 152. No se divide porque plantillas, contrato y decisiones forman una sola unidad revisable. Candidato verificado antes de publicar: árbol 0d17be325ed905831d7dba4d6380627e2d311665, assess desde 533cc4c `already_reviewed`; no se repiten verificaciones.
- L6 (2026-12-17): F7-2 · verificación independiente con un defecto medio (tras restablecer, una versión vieja pisaba el reemplazo nuevo), corregido con secuencia; también autocontrol de concesiones por columna y nacimiento desde 1900. clean verify 1665/1665; db: 1402 con errores intermitentes de conexión en V5OperacionDbTest, reproducidos en la base 6ba8bc1; DatosListaRuntimeDbTest pasa. Riesgo 1 y 2 (migración y permisos). Pendiente decisión de negocio para F7-4: códigos de categoría APM (solo observados CDT, CVT, SDT).
- L7 (2026-12-17): F7-1 integrada por PR #136 con 18 checks en verde; backend de main en verde. F7-2 8e83cd7: RDD otorgada, review-ecf80c11f38bbcbc aprobada y reconocida; R3-001 y R3-002 informativas (afirmar el código de error en los conflictos y cubrir las escrituras válidas a nivel HTTP).
- L8 (2026-12-17): consulta sobre el tamaño de las unidades. Respuesta: «Excepción para toda F7». Un PR por unidad, stacked-to-main, con la excepción documentada en cada uno.
- L9 (2026-12-17, reemplazada el 2026-12-26 por la abreviatura interna: ver L17 de `u10bis-plantillas-maestras.md`): columna de categoría APM. Respuesta: «Texto completo»: se completa como Nacional, por ejemplo «Cuarta Damas Transicion», sin siglas. Supuesto de F7-3: el número de corredor vacío no impide exportar.
- L10 (2026-12-17): F7-3 · verificación independiente aprobada con hallazgos menores corregidos (categoría numérica, ajuste de no confirmados, datos personales en toString). Se corrige además: el número de corredor es obligatorio en APM por RF-18 (reemplaza el supuesto de L9) y la vista previa enmascara el DNI según docs/SEGURIDAD.md.
- L11 (2026-12-17): F7-3 RDD otorgada, review-6c9f749a57075aa6 aprobada y reconocida. Informativas: R3-001 y R3-002 piden pruebas del número obligatorio por formato y del JSON de la vista previa (se agregan en F7-4); R3-003 anota que el PUT responde con una lectura posterior.
- L12 (2026-12-17): F7-6 · verificación independiente falló (las descargas devolvían 500 por el encabezado Accept); corregido con la barrera de escritura, el foco, los mensajes de descarga, la inmutabilidad en la base y la documentación. Recheck: E2E de competencias 5/5 con descarga real, sonda de barrera y suites en verde. Sin Excel en el entorno, la apertura e impresión quedan sin verificar.
- L13 (2026-12-17): Fase 7 cerrada. RDD de F7-6 aprobada (review-859f338c1ccae5ea); PR #141 con 18/18 checks y CI de main verde en 3c62b04. Sin banderas, sin despliegue, Fase 8 sin iniciar. Seguimientos informativos: registrar aparte los fallos de integridad del almacén, conservar datos ante una recarga fallida y probar el recheck bajo bloqueo, el reemplazo de responsables y el rechazo de HEAD.
