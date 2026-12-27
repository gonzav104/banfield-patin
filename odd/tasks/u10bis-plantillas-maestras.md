# U10-BIS · Plantillas maestras de la lista de buena fe
Objetivo: completar las plantillas oficiales originales conservando todo lo que no es dato variable · diseño: `docs/9bis/05-plantillas-maestras-lbf.md`.
Rama del diseño: `docs/9bis-u10bis-plantillas-maestras` · entrega: un PR por unidad sobre `main`, después de integrar U10 · pruebas: JUnit, Vitest, E2E reales y Excel 16 · ruta: inline.

## Specs
- S1 · Fidelidad: «Quiero que el sistema complete las plantillas oficiales originales, conservando su estructura, diseño, imágenes, fórmulas y configuración de impresión.» «Edición selectiva del XML y validación independiente mediante Apache POI.»
- S2 · Nacional: «Excepciones mínimas propuestas para Nacional.» (nacimiento `dd/mm/aaaa`, orden legible desde el 10 y las dos fórmulas de licencia que faltan). «Nacional seguirá utilizando exclusivamente la hoja Intermedia, con todos los participantes juntos.» «Mantener el orden de Mayor a Promocional.»
  «Debe abrir directamente en la hoja Intermedia.» «Conservar las demás hojas intactas.» «Considerar el cambio de hoja activa una excepción explícitamente autorizada.»
- S3 · Filas: «Las filas adicionales deben copiar una fila interior del bloque.»
- S4 · Gestión: «Gestión de plantillas desde ADMIN, por temporada y tipo de competencia, con validación, prueba sintética, versionado y activación explícita.» «Las plantillas deberán quedar aisladas por escuela, temporada y tipo de competencia, contemplando una futura incorporación de otros clubes, sin implementar todavía funcionalidades multiclub adicionales.»
- S5 · Historial: «Mantener intactas las versiones históricas confirmadas.»
- S6 · APM (reescrita en L17): «Ya conseguí la plantilla oficial FORMATO LBF 2026 (1).xls.» «APM acepta XLSX.» «Las abreviaturas son una convención interna de Banfield. No necesitamos un instructivo oficial para ellas.» «Se forman mediante las iniciales de categoría, rama y divisional.» «Ejemplos: CDT, CVT y SDT.» «No implementes C1 todavía.» «Mantener el funcionamiento actual» hasta C1.
- S7 · Privacidad: «No utilices archivos con datos personales como plantillas.» «Incorporá una regla permanente para evitar que datos personales reales aparezcan en logs, conversaciones, pruebas, evidencias o repositorios.» «Utilizá exclusivamente datos sintéticos durante el desarrollo.»
- S8 · Límites: «Separá la adaptación del generador de la gestión administrativa de plantillas.» «Presentame el plan antes de escribir código.» «No integres U10 hasta mi aprobación visual definitiva.» «No inicies U11 ni Fase 10, no actives banderas ni despliegues.» «Primero resolvamos la privacidad y cerremos U10. Después avanzaremos con A1 y A2 de U10-BIS.»
- S9 · Restauración (solo documentada): «documentá una unidad independiente para resolverla antes de producción, considerando: Restauración únicamente de archivos cuyo contenido coincida con el SHA-256 registrado. Conservación del historial y las revisiones originales. Operación exclusiva de ADMIN, con autorización y auditoría. Protección ante concurrencia y aislamiento por escuela. No implementes todavía esa recuperación.»
- S10 · Generador (B3): «Generación mediante la plantilla activa correspondiente.» «Respeto del aislamiento por escuela, temporada y tipo de competencia.» «Conservación de todas las versiones históricas confirmadas.» «Compatibilidad con el funcionamiento actual cuando la bandera esté apagada.» «Manejo explícito de plantillas inexistentes, incompatibles, dañadas o inaccesibles.» «Verificación de integridad y pruebas de regresión.»
- S11 · Interfaz (B4): «Primero corregí el validador para rechazar plantillas cuya área de impresión excluya participantes o contenido obligatorio. Incorporá pruebas de regresión.» «Después implementá la interfaz ADMIN de gestión de plantillas:» «Carga y validación de archivos.» «Selección de temporada y tipo de competencia.» «Visualización de los campos detectados.» «Descarga de prueba con datos sintéticos.» «Activación mediante confirmación explícita.» «Historial de revisiones y estados.» «Retirada con advertencia clara sobre sus consecuencias.» «Posibilidad de activar un reemplazo sin dejar la temporada sin plantilla.» «Mensajes comprensibles ante errores.» «Diseño coherente con Fase 9-BIS, responsive, accesible y compatible con ambos temas.» «Prepará una demo navegable y comparativas visuales para mi revisión.»
- S12 · Retiro y Fase 10: «retirar una plantilla sin reemplazo debe impedir nuevas exportaciones para esa escuela, temporada y tipo de competencia, incluso en 2026. Las versiones históricas confirmadas deben permanecer disponibles.» «Documentá para Fase 10 los límites de procesamiento concurrente y los casos menores pendientes del PR #185. Mantené R1 como requisito previo a producción.»
- S13 · Revisión visual de B4 (L25): «Renombrar la pantalla a «Plantillas de listas de buena fe».» «Reemplazar «Con qué salen las listas» por «Plantilla vigente».» «Mostrar claramente revisión, temporada, tipo, estado y fecha de activación.» «Diferenciar claramente los estados mediante texto, iconos y colores.» «Dejar las referencias técnicas de celdas dentro de un desplegable.» «Si se excluye contenido obligatorio, impedir la activación y explicar cómo solucionarlo.» «Mejorar «Activaciones y retiros» mediante una línea temporal compacta con iconos, revisión y fecha.» «Asegurar que el módulo y grupo correspondiente estén visibles y destacados en el menú lateral al ingresar.» «Resolver todas las observaciones anteriores de RDD.» El pedido completo está en L25.
- S14 · Cierre de B4 y preparación de C1 (L26): «Mantener el criterio conservador para certificaciones y firmas, con mensajes claros que expliquen cómo corregir la plantilla.» «Resolver en un PR independiente las advertencias duplicadas, la prueba faltante de las tres filas en blanco y las mejoras de legibilidad.» «Presentame la matriz completa de abreviaturas y sus posibles ambigüedades.» «Analizá la conservación de las 90 fórmulas, la hoja oculta, los responsables, las imágenes y la impresión.» «Antes de implementar C1, presentame el diseño definitivo y las decisiones pendientes.»
- S15 · C1a (L28). «De Cuarta se pasa directamente a Juvenil. No existe Prejuvenil para nuestro circuito.» «Respetá las excepciones reglamentarias ya contempladas por el sistema.» «No utilizar las edades desactualizadas de la hoja oculta de APM.»
- S16 · «Apruebo las 48 combinaciones propuestas.» «Aceptar equivalencias inequívocas, como Femenino/Damas y Masculino/Varones.» «Ante valores desconocidos, impedir la exportación e indicar qué corregir.»
- S17 · «Repetir encabezados.» «Mantener juntos responsables, firmas y certificación.» «Evitar nombres cortados.» «Conservar el diseño oficial y priorizar la legibilidad.» Fechas: «Utilizar dd/mm/aaaa.»
- S18 · «Únicamente entrenador y delegado.» «Conservar el rótulo SUB DELEG y dejar sus datos vacíos.»
- S19 · «Autorizo leer exclusivamente el XLSX oficial convertido y generar una copia sanitizada.» «Preservar la hoja oculta, las 90 fórmulas y el logo.» «No modificar los originales.»
- S20 · «Prepará muestras con 3, 10, 12 y 30 deportistas sintéticos, incluyendo nombres largos.»
- S21 · C1b (L30). «Validación y carga de plantillas APM desde ADMIN.» «Compatibilidad con el sistema de plantillas vigente.»
- S22 · «Preservación de la hoja oculta, fórmulas, imágenes y formatos oficiales.»
- S23 · «Prueba, activación, retirada y versionado.» «Aislamiento por escuela, temporada y tipo de competencia.»
- S24 · «Mensajes claros ante incompatibilidades.»
- S25 · «Interfaz responsive y consistente con el diseño aprobado.»
- S26 · «Pruebas integrales y E2E con datos sintéticos.» «Prepará una demo navegable y evidencias visuales para mi revisión.»
- S27 · «Registrá las observaciones menores de legibilidad como deuda técnica, sin generar otro PR exclusivamente por ellas.»
- S28 · Cierre (L31): «corregí el mensaje que identifica incorrectamente una plantilla APM incompleta como Nacional. Incorporá una prueba de regresión.» «Registrá las cuatro observaciones de legibilidad como deuda técnica.» «Actualizá ODD, ROADMAP y Engram con el cierre de U10-BIS.»

## Tasks
- [x] T0 · Diseño funcional, técnico, riesgos y unidades (S8) · inline
- [x] Aprobación del plan por el responsable (L3)
- [x] P1 · S7 · Regla permanente de datos personales en `AGENTS.md`, `CLAUDE.md` y `docs/SEGURIDAD.md`, y bloqueo de planillas en `.gitignore`
- [ ] P2 · S7 · Remediación local. Hecho: permisos, bloqueo del asistente, copia cifrada y transcripción local limpia. Falta, a cargo del responsable: borrar la copia del proveedor y guardar una segunda copia cifrada.
- [x] P3 · S8 · Cierre de U10 con aprobación visual del responsable · PR #175, #176 y #177

**Etapa A · Generador** (sin base de datos, API ni pantallas)
- [x] A1 · S1, S3 · inline · Motor de edición selectiva: lectura segura del ZIP, escritura de celdas, inserción y desplazamiento de filas, fórmulas, combinaciones y anclajes. Probado con libros sintéticos, sin conectarlo todavía. Evidencia en L6.
- [x] A2 · S1, S2 · inline · Verificador independiente con POI y Nacional generado con el motor, sobre la copia sanitizada actual. Excel 16 y archivo de muestra para el responsable. Verificación independiente. Autorizada en L7, evidencia en L8. Plantilla nueva validada en L9. Impresión ajustada y nombres largos en L10. Márgenes, encabezados repetidos y cortes de página en L11. Aprobada e integrada (L12, #181, `4fbc364`).

**Etapa B · Gestión de plantillas**
- [x] B1 · S4, S7 · inline · Validación estructural, de seguridad y de privacidad; detección del mapa por rótulos. Verificación independiente (seguridad). Evidencia en L13 a L16. Integrada (L17, #183, `93b5d15`).
- [x] B2 · S4, S5, S7 · inline · V46, almacenamiento, API ADMIN, permisos, auditoría y bandera apagada. Verificación independiente (datos, permisos y concurrencia). Implementada, verificada y revisada; evidencia en L18. Integrada (L19, #184, `9df3857`).
- [x] B3 · S1, S4, S5, S10, S12 · inline · El generador usa la plantilla vigente; se quita la restricción fija a 2026; prueba de que las versiones confirmadas no cambian. Evidencia en L20. Integrada (L21, #185, `d7cf68a`).
- [x] B4a · S11, S12 · inline · Validador del área de impresión, `enUso` e `historial` en la API y documentación para Fase 10. PR sobre `main`. Integrada (L26, #186, `680e619`).
- [x] B4b · S4, S11 · inline · Pantalla ADMIN: cargar, revisar, probar, activar, reemplazar y retirar. Responsive, accesible, ambos temas, E2E, demo y comparativas. PR apilado sobre B4a. Integrada (L26, #187, `8426530`).
- [x] B4c · S13 · inline · Mejoras de la revisión visual y observaciones de RDD, sobre los dos PR: el validador en B4a y la pantalla en B4b. Evidencia en L25. Aprobada por el responsable (L26).
- [x] B4d · S11, S14 · inline · Observaciones de RDD que no bloqueaban: mensajes, advertencias duplicadas, límite del pie y legibilidad. Evidencia en L26. Integrada (#188, `a95e86e`).

**Antes de producción** (sin empezar; requiere autorización)
- [ ] R1 · S9 · Restaurar archivos perdidos del almacenamiento. Diseño en `docs/9bis/05-plantillas-maestras-lbf.md`, «Unidad pendiente». Riesgo alto previsto: datos, permisos y concurrencia.

**Etapa C · APM** (diseño aprobado)
- [x] C0 · S6, S14 · inline · Diseño definitivo de APM: `docs/9bis/06-apm-c1-diseno.md`. Aprobado (L28).
- [x] C1a · S1, S3, S6, S15 a S20 · inline · Copia limpia, mapa, abreviaturas, generación con el motor y retiro del generador anterior. Evidencia en L29. Aprobada e integrada (L30, #190, `8cb2e56`).
- [x] C1b · S4, S7, S21 a S28 · inline · Validación y carga de plantillas APM desde ADMIN. Evidencia en L30 y L31. Aprobada por el responsable (L31); se integra con #191.

Orden: A1 → A2 → B1 → B2 → B3 → B4a → B4b → B4d. Después C1a y C1b.
Cada unidad: RED antes de GREEN, suite completa, evaluación RDD con consentimiento si corresponde y CI en verde. Riesgo alto previsto: B1 (seguridad), B2 (migración y permisos) y B3 (contrato del archivo).

## Log
### L1 — 2026-12-23 — Aprobación de la alternativa C
Textual: «Apruebo la alternativa C para U10-BIS.» con las siete decisiones, los tres puntos de APM y los límites citados en S1 a S8. «Antes de implementar: […] Documentá el diseño funcional, técnico, los riesgos y las unidades ODD de U10-BIS.» «Mantené ODD, verificación independiente, RDD y CI según corresponda.»

### L2 — 2026-12-23 — Evidencia de viabilidad
- Prototipo descartable: APM y Nacional con 3, 12 y 30 deportistas sintéticos abren en Excel 16 sin reparar; cambia una sola parte del paquete.
- El único APM original disponible es una lista usada: no sirve como plantilla. El modelo Nacional requiere revisar una celda.
- El repositorio es público: los originales solo pueden vivir en el almacenamiento privado.

### L3 — 2026-12-23 — Plan aprobado con condiciones
- Textual: «Apruebo el plan de U10-BIS y la remediación del incidente, con las siguientes condiciones.» Las condiciones de producto están en S2, S4, S6, S7 y S8.
- «Priorizá la remediación antes de continuar.» «Proponé el mecanismo de cifrado y bloqueo de acceso del asistente antes de aplicarlo.» «No elimines ni modifiques mis archivos originales.»
- «No autoricé todavía integrar U10, comenzar U11, iniciar Fase 10, activar banderas ni desplegar.»
- «Queda pendiente que yo revise la celda E13.»

### L4 — 2026-12-23 — Cifrado y bloqueo
- Textual: «Apruebo el cifrado GPG con AES-256 y la regla de bloqueo de acceso.» «El cifrado y la contraseña los manejaré personalmente.» «No integres U10 ni avances con U10-BIS todavía.»
- La regla de bloqueo está aplicada y comprobada. El cifrado lo ejecuta el responsable, con verificación de integridad y recuperación.

### L5 — 2026-12-23 — U10 aprobada y orden de trabajo
- Textual: «Apruebo visualmente U10.» «Autorizo integrar #175 → #176 → #177 mediante merge commit, verificando la CI completa de main después de cada integración.»
- «Publicá los cuatro commits locales de privacidad y diseño de U10-BIS mediante un PR independiente.» (#178) «Unificá el formato horario de toda la aplicación a 24 horas, respetando la zona horaria argentina, en otro PR independiente.» (#179)
- «Una vez integrados y verificados los cambios anteriores, avanzá con A1 de U10-BIS.» «No avances con A2 hasta mi confirmación sobre E13.» «No actives banderas, no despliegues ni inicies U11 o Fase 10.»

### L6 — 2026-12-24 — A1: motor de edición selectiva
- `PaqueteXlsx` (ZIP y XML), `FormulaXlsx` (referencias) y `HojaXlsx` (celdas y filas). Ninguna clase existente los usa.
- RED: 92 pruebas fallaron contra clases vacías. GREEN: 94 pruebas, leídas con Apache POI, que no participa en la escritura.
- Excel 16 abrió sin reparar el libro sintético y las dos copias sanitizadas, todos con 30 deportistas sintéticos. Un libro roto a propósito fue rechazado.
- Decisión: ante un elemento que depende de las filas y el motor no sabe correr, la ampliación se niega. Lista en el diseño, «Límites del motor».
- Queda para A2: estilos de las excepciones, hoja activa y resultados de las fórmulas de Nacional.
- Risk: none. Código nuevo sin conectar; la verificación independiente del motor corresponde a A2, cuando genera Nacional.

### L7 — 2026-12-24 — A2 autorizada
- Textual: «Confirmo que tengo una nueva plantilla Nacional limpia, Modelo LBF - carrera(2).xlsx. E13 está vacía y no contiene participantes cargados.» «Autorizo avanzar con A2 después de integrar A1 y verificar la CI de main.»
- «Indicame dónde colocar ambas plantillas fuera del repositorio y de la carpeta protegida.» «Validá y sanitizá los metadatos.» «Mantener Intermedia como hoja inicial y única hoja de carga.» «Preservar Federados y el instructivo.» «Verificar con 3, 8, 12 y 30 deportistas sintéticos.» «Comparar estructura, fórmulas, imágenes, estilos e impresión.»
- «Publicá el PR de A2 y prepará los Excel para mi revisión visual.» «No integres A2 ni avances con B1 sin mi aprobación.»
- A1 integrada (#180, `cff3a11`) con la CI completa de `main` en verde.

### L8 — 2026-12-24 — A2: Nacional con motor y verificador
- `ListaNacional` declara los cambios, `HojaXlsx` los escribe y `VerificadorLista` compara el resultado con la plantilla en cada generación. APM no cambia.
- RED: 50 pruebas fallaron contra métodos vacíos. GREEN: suite completa del backend, 1885 pruebas sin fallas.
- Con 3 y con 30 deportistas cambian solo tres partes: la hoja Intermedia, la hoja activa en `workbook.xml` y los estilos agregados. Federados, instructivo, textos e imágenes conservan sus bytes.
- 33 alteraciones deliberadas se rechazan, cada una por su motivo. Además: una parte de más, una imagen distinta y elementos que no acompañan a las filas.
- Excel 16 abrió sin reparar las muestras de 3, 8, 12 y 30; rechazó un archivo roto a propósito. Imprimen en dos páginas, igual que la plantilla vacía.
- La licencia se completa en la primera y la última fila aunque el modelo no la traiga: probado quitándola de la copia sanitizada.
- Pendiente: la plantilla nueva no está todavía en la carpeta privada. Su validación y sanitización se hacen cuando llegue.
- Verificación independiente: sin bloqueantes. Con 1 a 600 deportistas y textos especiales la salida es correcta, y APM conserva sus bytes respecto del código anterior (62 archivos). Encontró alteraciones que el verificador aceptaba (celdas o filas repetidas, formatos redefinidos, fórmula de matriz, texto con otro formato, hoja sin marcar): se corrigieron con 12 pruebas que antes fallaban y se repitieron sus sondas.
- RDD: `medium`, `review_due: false` (`under_budget`).
- Queda a decisión del responsable: un deportista puede registrarse con un nacimiento anterior a 1900, por ejemplo por un error de tipeo. Excel no admite esa fecha y la exportación se detiene con un error general. Antes salía una fecha rota. Los responsables ya tienen ese control.
- Risk: item 6. Una diferencia con la plantilla oficial es difícil de notar a simple vista; la cubren el verificador en cada generación y la verificación independiente.

### L9 — 2026-12-24 — Validación con la plantilla del responsable
- Textual: «Verificá la plantilla y eliminá los metadatos personales en una copia.» «Conservá intacto el original.» «Repetí las pruebas con 3, 8, 12 y 30 deportistas sintéticos.» «Verificá la fidelidad del formato, fórmulas e imágenes.» «Prepará dos alternativas de impresión: original y ajustada a una página de ancho con altura automática.» «Generá los Excel y PDF comparativos para mi revisión.»
- «Autorizo también corregir la validación de fechas de nacimiento en un PR independiente, tanto en frontend como backend.» «No integres A2 ni avances con B1 hasta mi aprobación visual.» «No actives banderas ni despliegues.»
- Plantilla: sin participantes, E13 vacía, sin textos huérfanos, comentarios, vínculos ni filas, columnas u hojas ocultas. La inspección informó solo cantidades, tipos y ubicaciones.
- Metadatos quitados en la copia: propiedades del documento (autor con un correo y fecha), `xl/metadata` con su referencia, y 3952 bytes después del final del JPG, con restos de otra imagen. El original conserva su huella. Ninguno de los dos se versiona.
- Equivalencia con la copia sanitizada del repositorio, comparada con POI: mismas celdas, estilos, altos, anchos, combinaciones, impresión e imágenes por píxel. Solo faltan las fórmulas de licencia en B13 y B20, excepción ya aprobada. No hace falta reemplazar la copia versionada, así que las vistas previas conservan su revisión.
- Las 211 pruebas de listas pasan con la plantilla nueva en una copia descartable del código. Se adaptaron ocho expectativas atadas al archivo anterior: índices de estilo, nombre de una imagen y las fórmulas de B13 y B20.
- Excel 16 abrió sin reparar las ocho muestras y rechazó el archivo roto. Impresión original: dos páginas. Ajustada: una, con 3, 8, 12 y 30.
- La alternativa ajustada cambia solo la configuración de página de Intermedia y todavía no está en el código: si se elige, se suma a las excepciones aprobadas y al verificador.

### L10 — 2026-12-24 — Impresión ajustada y nombres largos
- Textual: «Elijo la impresión ajustada a una página de ancho y altura automática.» «Evitar que los nombres largos aparezcan cortados.» «Priorizar el ajuste de texto y la altura de fila, preservando la legibilidad y el diseño oficial.» «Evitar reducciones excesivas del tamaño de letra.» «Permitir varias páginas verticales cuando sea necesario.» «Verificar nuevamente las muestras de 3, 8, 12 y 30 deportistas.» «Incorporar pruebas con nombres y apellidos compuestos excepcionalmente largos.» «Preparar las comparativas definitivas en Excel y PDF.»
- «No integres ninguno de los dos PR hasta mi revisión visual definitiva.» «No avances con B1, no actives banderas ni despliegues.»
- Decisión: solo las filas que lo necesitan se parten y crecen. La letra queda en 12 y las filas de una línea conservan la plantilla.
- El alto se calcula al generar, porque Excel no lo ajusta al abrir. Medido con Excel 16: 15 puntos por línea y 293 píxeles útiles. En 2400 nombres sintéticos nunca faltó una línea.
- El verificador exige esas dos excepciones tal como se declaran: rechaza otro alto, letra reducida, otra cantidad de páginas de ancho, escala fija o márgenes distintos.
- Para B1: al cargar una plantilla hay que comprobar el ancho y la letra de la columna de nombres, y los bytes que siguen al final de cada imagen.
- RED: 32 pruebas de listas fallaron antes de implementar.
- Verificación independiente sin bloqueantes. Corregido: los espacios y saltos de línea de un nombre se unifican antes de medir y escribir, y una sílaba coreana cuenta como una letra. El peor nombre posible queda lejos del máximo de Excel.
- Observaciones que no cambian la plantilla: la letra impresa ronda los 7 puntos por el ajuste al ancho, y la segunda página no repite los encabezados de columna.

### L11 — 2026-12-24 — Últimos ajustes de impresión
- Textual: «Evaluar márgenes laterales más angostos para alcanzar aproximadamente 8,5 puntos de letra impresa.» «Repetir los encabezados de las columnas cuando la lista de participantes continúe en otra página.» «Evitar que la certificación médica quede aislada en una página, cuando sea posible sin perjudicar la legibilidad.» «Centrar verticalmente los números de orden en las filas altas.» «Mantener una página de ancho y altura automática.» «Preservar el contenido, las imágenes, las fórmulas y la estructura de la plantilla oficial.» «Prepará comparativas visuales entre la versión actual y la propuesta, especialmente con 30 y 90 deportistas.»
- «No integres #181 hasta mi aprobación visual definitiva.» «No avances con B1, no actives banderas ni despliegues.»
- «Autorizo integrar el PR #182 mediante merge commit, siempre que sea independiente del #181 y mantenga todos los controles en verde.» Integrado en `6283139`.
- Medido con Excel 16 en A4. Margen lateral, escala y letra nominal: 0,79" 59 % 7,1; 0,5" 64 % 7,7; 0,25" 69 % 8,3; 0,2" 70 % 8,4; 0,15" 71 % 8,5; 0,1" 72 % 8,6. El PDF redondea la letra a 7 puntos hasta 0,5" y a 8 desde 0,25".
- Decisión: 0,25" (6,4 mm). Menos margen no agranda la letra del PDF y muchas impresoras no llegan a 4 mm del borde.
- Excel respeta los cortes manuales junto con el ajuste a una página de ancho.
- RED: 24 pruebas de la lista fallaron antes de implementar. GREEN: 296 del paquete de listas; suite completa, 1984 sin fallas.
- Excel 16 abre sin reparar 13 muestras: un corte manual por página, ninguno automático, y los encabezados en cada página del PDF.
- Al verificar: si un programa abre el libro con una llamada en español, Excel ignora títulos y área de impresión de cualquier `.xlsx`, también de los propios. Con doble clic o con la llamada en inglés los lee. El archivo es correcto.
- Costo: con letra más grande entran menos filas. Una lista de 90 con muchos nombres larguísimos pasa de dos a tres páginas; con nombres comunes sigue en dos.
- Risk: none. Solo cambia la impresión de Nacional; APM no usa este código.
- Verificación independiente sin bloqueantes: 500.000 casos al azar del cálculo de cortes y listas de 0 a 250. Corregido con pruebas: el verificador aceptaba títulos de otra hoja y cortes fuera de lugar, y los renglones vacíos contaban como deportistas al acompañar la certificación.
- Para B1: una plantilla con títulos o cortes propios se rechaza; decidir si se respetan o se reemplazan.

### L12 — 2026-12-25 — A2 aprobada y B1 autorizada
- Textual: «Apruebo la propuesta definitiva de A2, con márgenes laterales de 0,25", letra impresa de aproximadamente 8,3 puntos y altura automática.» «Autorizo integrar el PR #181 mediante merge commit, siempre que continúen en verde todos los controles. Verificá la CI posterior de main y actualizá ODD, ROADMAP y Engram.»
- «Después, avanzá con B1 de U10-BIS: Validación estructural de plantillas. Detección de celdas mediante rótulos. Seguridad y privacidad de los archivos. Detección de datos personales residuales y contenido oculto. Rechazo de estructuras incompatibles con mensajes claros. Pruebas con archivos válidos, dañados e incompatibles, utilizando datos sintéticos.»
- «Autorizo commits, publicación y apertura del PR de B1.» «No integres B1 ni avances con B2 sin mi aprobación.» «No actives banderas, no despliegues ni inicies U11 o Fase 10.»
- A2 integrada en `4fbc364` con 18/18 controles en verde.

### L13 — 2026-12-25 — B1: validación de plantillas
- `ValidadorPlantilla` coordina `InspectorPaquete`, `InspectorCeldas`, `DetectorMapa` y un ensayo con el motor y el verificador. Nadie lo llama todavía: B2 lo conecta a la carga.
- RED: 97 de 100 pruebas fallaron contra un validador vacío. GREEN: suite completa del backend, 2106 sin fallas.
- Decisión: dos niveles. Rechazo cuando hay una regla cierta; aviso cuando solo una persona puede decidir, como un nombre suelto o una imagen nueva.
- Decisión sobre lo pendiente de L11: una plantilla con títulos o saltos de página propios se rechaza y el mensaje dice cómo quitarlos.
- Medido con Excel 16 y 15 archivos sintéticos: admite la plantilla inspeccionada y una con la tabla corrida y otra capacidad; rechaza con su motivo las usadas, con clave, `.xls`, macros, comentarios, cuadro de texto, columna oculta, columna nueva y títulos propios. La copia sanitizada de la carpeta privada se admite sin avisos.
- «Inspeccionar documento» quita autor, carpeta y comentarios, pero no los datos de impresora.
- APM: se rechaza con su motivo hasta contar con el modelo en blanco (S6). La copia sanitizada pasa el resto de los controles.
- Para B2: antivirus antes de validar, límite de tamaño en la recepción y guardar los avisos. Para B3: los altos de encabezado, firmas y filas salen hoy de constantes de la plantilla 2026; tienen que salir de la vigente.
- Risk: item 2. Un control débil deja entrar datos personales o un archivo hostil.

### L14 — 2026-12-25 — B1: verificación independiente
- Primera pasada: siete bloqueos reproducidos. Datos en atributos, elementos y espacios de nombres que nadie miraba; celdas y textos que POI ignora; resultados guardados de fórmulas; propiedades y encabezados; una pila agotada; archivos chicos que tardaban más de 20 segundos; y un mapa que escribía encima del rótulo.
- Causa común: los elementos se comparaban por nombre, sin mirar dónde estaban ni qué atributos traían. Se reemplazó por una gramática cerrada (`GramaticaXlsx`). El esquema que trae POI está recortado y no valida los estilos; el completo sería una dependencia nueva.
- También: límites antes de interpretar el XML, remedios con nombre para cada contenido, y una impresora de red pasa a ser aviso.
- Recomprobación: cuatro cerrados y tres con variantes. Las propiedades del documento estaban fuera de la gramática, y valores de miles de caracteres agotaban la pila o el tiempo en tres expresiones regulares.
- Segunda corrección: las propiedades entran en la gramática, los textos y nombres tienen un largo máximo, las expresiones no vuelven atrás y cualquier error inesperado termina en un rechazo. También se acotan los números de formato, las claves y los tipos de contenido.
- Último repaso: propiedades y pila cerradas. Quedaba el tiempo ante textos larguísimos repetidos en muchas celdas: se acotó el total que se lee y se quitaron dos costos cuadráticos con signos combinados. Este último ajuste se comprobó con las sondas del verificador, sin otra pasada suya.
- Restos aceptados: un archivo armado a mano puede esconder unos pocos caracteres donde va una clave de protección, una fecha del ZIP, un prefijo o la posición de un dibujo. Ningún programa los escribe ahí por error.
- Cada bloqueo quedó como prueba. Las sondas del verificador, repetidas sobre la corrección, dan rechazo o aviso; los archivos de Excel 16 mantienen su resultado esperado. Suite completa del backend: 2159 sin fallas.
- RDD: `high`, `review_due: true`. El cambio entero supera el contexto de una revisión, así que los commits se reagruparon, antes de publicar, en tres cortes que compilan por separado: `9a7537f` (qué puede contener el archivo), `beb6719` (sus partes) y `fdb472d` (mapa y celdas). Resultado en L15.

### L15 — 2026-12-25 — B1: revisión RDD
- El responsable dio su consentimiento («granted») y se revisaron los tres cortes con las lentes de riesgo, resiliencia y confiabilidad. Los tres quedaron aprobados, sin nada bloqueante, y su autoridad se cerró con el acuse exacto.
- Las observaciones no bloqueantes que dejaban un hueco se corrigieron en un commit aparte, con pruebas que fallaban antes:
  - datos escondidos en la copia de los campos que lleva el directorio del ZIP, en tramos de un JPG o en una cantidad de las propiedades;
  - un documento escrito justo después de un punto;
  - nombres en las filas de Federados cuando faltan los rótulos de los responsables: ahora se rechazan, antes solo se avisaban;
  - un PNG con un largo imposible, que terminaba en error;
  - dos mensajes que nombraban mal el problema: datos agregados al comprimir e imágenes sueltas.
- El verificador independiente revisó esa corrección y también el último ajuste de tiempos. Encontró una regresión propia (una numeración de miles de filas) y tres variantes: fórmulas compartidas largas, otros signos combinados y texto escondido en campos conocidos del ZIP.
- En lugar de cerrar variantes de a una, los límites pasaron a la escala de las plantillas reales (23.000 etiquetas, 2.200 caracteres leídos, textos de 105 y fórmulas de 5): 150.000 etiquetas, 100.000 caracteres, textos de 4.000 y fórmulas de 200. El ZIP se recorre byte por byte, sin huecos entre partes.
- Su último repaso dio por cerrados los cuatro puntos y mostró uno nuevo, texto escondido en la cola comprimida de una parte, más dos restos de tiempo. Se corrigieron con pruebas y con el archivo que él armó, sin otra pasada suya.
- Restos aceptados: hasta 13 y 28 bytes en los campos de fecha y tamaño del ZIP. Suite completa del backend: 2176 sin fallas.
- Revisión RDD de la corrección (`dc017d0`), con un nuevo «granted»: aprobada, sin nada bloqueante. Señaló que un nombre de parte de 65.490 bytes podía dejar el recorrido del ZIP sin avanzar. Se reprodujo y se corrigió en otro commit, junto con los campos repetidos y el registro del error de origen.
- Un rechazo por error inesperado registra la clase del error y la línea del código, nunca su mensaje.
- La firma del relleno que agrega Excel al ZIP se comprobó con archivos guardados por Excel 16.
- Los límites que la revisión señaló sin prueba ya la tenían en otro corte, salvo los valores inválidos de una celda, que se agregaron.

### L16 — 2026-12-26 — B1: última verificación independiente antes de integrar
- Pedido: «Autorizo integrar el PR #183 mediante merge commit, previa verificación independiente focalizada en las últimas correcciones. Verificá posteriormente la CI de main.»
- La verificación de `f4a2543` encontró tres bloqueantes. Se reprodujeron con pruebas que fallaban y se corrigieron:
  - **Nombres cambiados en el directorio del ZIP:** se revisaba una hoja y otro programa abría otra. Ahora coinciden todos los datos repetidos, no solo el largo del nombre.
  - **Numeración en la última columna:** un archivo de 141 KB tardaba 30 segundos. Se recorren solo las celdas que existen.
  - **Nombre de una hoja en el registro:** lo escribía Apache POI. El tipo de cada relación tiene que ser exactamente el de la norma y los avisos de POI quedan apagados.
- También se corrigieron sus tres observaciones: datos sin revisar en los encabezados del ZIP, un directorio repetido que tardaba 4,6 segundos y una carpeta pegada a una palabra.
- La segunda pasada confirmó los tres arreglos y encontró otra variante del primero: un segundo directorio, de 64 bits, disimulado al final del ZIP. También se reprodujo y se rechaza.
- Comprobado con una copia guardada por Excel 16, la plantilla del repositorio, la sanitizada y dos recomprimidas con Python: todas admitidas.
- Risk: item 2 (seguridad y privacidad de los archivos).
- RDD de `2f0b4a1` con consentimiento: aprobada, con una sugerencia (probar cada campo del descriptor del ZIP), que se toma en B2. Las de `dc017d0` y `f4a2543` ya estaban aprobadas; la de `dc017d0` encontró el recorrido sin fin que corrige `f4a2543`.
- CI: PR #183 18/18.

### L17 — 2026-12-26 — B1 integrada, B2 autorizada y APM redefinida
- B1 integrada por merge commit (#183, `93b5d15`). CI de `main` 9/9.
- Cierre documental: «Acepto incorporar el cierre documental de B1 en el primer commit de B2.»
- APM, textual: «Ya conseguí la plantilla oficial FORMATO LBF 2026 (1).xls. APM acepta XLSX. Las abreviaturas son una convención interna de Banfield. No necesitamos un instructivo oficial para ellas. Se forman mediante las iniciales de categoría, rama y divisional. Ejemplos: CDT, CVT y SDT. […] No implementes C1 todavía.» Reemplaza la espera del instructivo (S6 original) y el «Texto completo» de F7 (L9 de `f7-listas.md`). S6 reescrita; ninguna tarea terminada se reabre.
- Pendiente para C1: rama y divisional son texto libre, así que falta la regla para valores vacíos, de varias palabras o con la misma inicial.
- B2, textual: «Una vez verificada la CI de main, autorizo avanzar con B2 según el diseño aprobado: Migración V46, verificando previamente su disponibilidad. Almacenamiento privado de plantillas. API exclusiva para ADMIN. Aislamiento por escuela, temporada y tipo de competencia. Versionado inmutable y trazabilidad. Integración con el validador de B1. Auditoría sin exposición de datos personales. Protección ante operaciones concurrentes. Bandera desactivada por defecto. Actualización de OpenAPI y documentación operativa. Cumplí ODD, pruebas, verificación independiente, RDD y CI. Autorizo commits, publicación y apertura del PR de B2. No integres B2 ni avances con B3 sin mi aprobación. No actives banderas, no despliegues ni inicies U11 o Fase 10.»
- V46 libre en todas las ramas remotas y sin otros PR abiertos.

### L18 — 2026-12-26 — B2: implementación y verificación
- Entregas: `7b15dd2` (V46 y permisos), `f5074c5` (piezas compartidas), `afe3f6c` (servicio, API, bandera y pruebas), `e573e19` (documentación) y la corrección de OpenAPI.
- RED → GREEN: las pruebas de V46 fallaron por falta de la migración; la del contrato de carga, porque OpenAPI declaraba `temporadaId` y `tipo` en la URL.
- Decisiones: apagada, la bandera cierra también las lecturas, porque sin V46 no hay qué leer. Los avisos de B1 se guardan con la revisión para que B4 los muestre. La carga usa el cupo y el antivirus de la carga documental. Volver a activar una revisión ya probada no exige otra prueba.
- Verificación independiente sobre `e573e19`: sin bloqueos de datos, permisos ni concurrencia; 151 pruebas de base existentes en verde, 122 de la carga documental compartida. Encontró el contrato de OpenAPI, ya corregido, y que faltaba documentar `413`.
- Quedan como regresión sus sondas de activación simultánea directa en la base y de operaciones sin auditoría, y la sugerencia RDD de B1 sobre el descriptor del ZIP.
- Observación para más adelante: si se pierde un objeto guardado, volver a cargar el mismo archivo devuelve la revisión existente y no lo repone. Responde `503`; hoy el remedio es restaurar el objeto.
- La carga documental existente tiene el mismo defecto de OpenAPI (`tipo` figura en la URL). No se tocó: es un contrato en uso, fuera de B2.
- RDD con consentimiento («granted»): `7b15dd2` aprobado sin observaciones; `f5074c5` a `68bac79`, aprobado sin nada bloqueante. Se corrigieron sus observaciones: la prueba descargable usa también el cupo de procesamiento, una plantilla que ya no se puede completar deja constancia en el registro sin citar su contenido y tiene su prueba, y se aclararon nombres y comentarios. No se tomó la reposición de un objeto perdido: el historial no admite cambios y requiere una decisión aparte.

### L19 — 2026-12-26 — B2 integrada, R1 documentada y B3 autorizada
- Verificación independiente previa, focalizada en `514e5c8` y en la corrección de OpenAPI: completa y sin bloqueantes. Con un solo cupo, cargar y probar funcionan y el permiso siempre se libera; ocupado, no quedan eventos ni auditoría. OpenAPI solo agrega lo nuevo.
- Observaciones menores que no se tomaron: la prueba lee el archivo guardado antes de pedir el cupo, y sin la carga documental encendida responde `ALMACEN_NO_DISPONIBLE`.
- #184 integrado con merge commit `9df3857`.
- Autorización, textual: «Autorizo integrar el PR #184 mediante merge commit, previa confirmación de que la verificación independiente de B2 está completa y sin bloqueantes. Incluí una comprobación focalizada del último commit 514e5c8. Verificá posteriormente la CI completa de main.» «Una vez verificada la CI de main, autorizo avanzar con B3» (S10). «Cumplí ODD, verificación independiente, RDD y CI según corresponda. Autorizo commits, publicación y apertura del PR de B3. No integres B3 ni avances con B4 sin mi aprobación. No actives banderas, no despliegues ni inicies U11 o Fase 10.»
- La recuperación de archivos perdidos queda como R1 (S9), sin implementar.

### L20 — 2026-12-26 — B3 implementada
- CI de `main` sobre `9df3857`: 9 controles, todos aprobados.
- **Motor** (`cf69ebc`). `ListaNacional` usa el mapa de cada plantilla y `MedidasHoja` mide sus altos y su papel; antes ambos eran constantes de 2026. 420 listas de 1 a 140 deportistas, con nombres cortos y largos, son byte por byte iguales a las que daba `9df3857`.
- **Dos casos que las constantes habrían escrito mal**, ya cubiertos: el delegado antes que el técnico, y plantillas con otros altos, papel u orientación.
- **Validador.** Rechaza además otra letra de base: cambia el ancho real de las columnas y los nombres largos saldrían cortados.
- **Selección** (`73d9772`). `SelectorPlantilla` elige la vigente; `ListaBuenaFeService.preparar` la lee en la misma foto que la vista previa y su revisión.
- **Interpretación a confirmar:** «2026 conserva la copia actual hasta activar una» se aplica en forma literal. Si después se retira la vigente sin reemplazo, 2026 tampoco exporta. Confirmada en L21.
- **Errores.** `PLANTILLA_DANIADA` es nuevo y también lo usan la descarga del original y la prueba, que antes respondían `ALMACEN_NO_DISPONIBLE` con un archivo alterado. La descarga de una versión confirmada no cambia. La pantalla de la lista explica cada caso.
- Pruebas: suite de backend, 2208 sin fallas; frontend, 2522 sin fallas. Con PostgreSQL 17 local: `ListaConPlantillaDbTest` 5, `PlantillasListaRuntimeDbTest` 6, `PlantillasListaHttpDbTest` 4 y `ListaBuenaFeRuntimeDbTest` 1.
- Risk: item 3 (archivo oficial y códigos de la API) e item 4 (activación simultánea).
- **Verificación independiente** de `73d9772`: completa y sin bloqueantes. 966 listas iguales a las anteriores con la bandera apagada; 200 confirmaciones contra 375 activaciones simultáneas, ninguna con otra plantilla; `preparar` corre en su propia transacción `REPEATABLE READ` con la aplicación entera.
- Cinco casos de borde que encontró, todos con la bandera encendida, corregidos con su prueba:
  - Un papel desconocido, o un encabezado o pie que no entran en una página, se aceptaban y las páginas salían mal cortadas. Se rechazan al cargar.
  - Un responsable con número de orden repetía el de un deportista. Se rechaza al cargar.
  - Un archivo guardado que creció se informaba como almacenamiento caído. Ahora es `PLANTILLA_DANIADA`.
  - Al confirmar sin poder leer la plantilla, la pantalla ofrecía descargar el borrador, que tampoco se podía generar. Ese arreglo se deshizo tras la revisión RDD, ver abajo.
  - Medir una hoja con cientos de combinaciones demoraba segundos.
- La prueba con datos inventados usa documentos de ocho cifras: una columna angosta se ve antes de activar.
- **RDD** de `2333ab2..9a995b8`, con consentimiento del responsable: cuatro lentes, aprobada sin bloqueantes y con acuse. Observaciones tomadas después, cada una con su prueba:
  - El arreglo anterior quitó la oferta del borrador también con la bandera apagada, donde sí funciona. Era una regresión de B3: se restauró, con un mensaje propio cuando falla el borrador.
  - Una plantilla dañada no dejaba registro en el servidor. Ahora queda su id.
  - Lo que está fuera del área de impresión contaba como pie de página.
- Sin tomar: un cupo para generar listas con plantillas grandes, porque agregaría un rechazo nuevo a la confirmación, y mejoras de nombres sin efecto en el comportamiento.

### L21 — 2026-12-26 — B3 integrada y B4 autorizada
- Último commit de B3, `723d950`: verificación independiente focalizada sin bloqueantes; RDD `medium`, sin revisión debida. CI 18/18.
- #185 integrado con merge commit `d7cf68a`. CI de `main`: 9 controles, todos aprobados.
- Textual: «Apruebo B3 y autorizo integrar el PR #185 mediante merge commit, siempre que los controles continúen en verde. Verificá posteriormente la CI de main.» «Una vez verificada la CI de main, avanzá con B4.» El detalle está en S11 y S12. «Cumplí ODD, verificación independiente, RDD y CI según corresponda.» «Autorizo commits, publicación y apertura de los PR necesarios para B4.» «No integres B4 ni avances con C1 sin mi aprobación.» «No actives banderas, no despliegues ni inicies U11 o Fase 10.»
- Confirmada la interpretación de L20 sobre retirar la vigente de 2026.

### L22 — 2026-12-26 — B4a: área de impresión y datos para la pantalla
- RED: 12 casos del área de impresión se aceptaban; `enUso` e `historial` fallaron contra una respuesta vacía. GREEN: pruebas del paquete de listas y, con PostgreSQL 17 local, `PlantillasListaRuntimeDbTest` 7, `ListaConPlantillaDbTest` 5 y `PlantillasListaHttpDbTest` 4.
- Decisión: lo obligatorio que queda afuera se rechaza; el resto, como la firma, se avisa, porque el sistema no sabe si hace falta.
- Decisión: la API dice con qué plantilla salen las listas, con la misma regla que usa el generador. La pantalla no necesita saber que 2026 es especial.
- Los dos campos se agregan; nada existente cambia.
- Risk: item 3 (archivo oficial y contrato de la API). Una plantilla mal admitida imprime listas incompletas sin que nadie lo note.

### L23 — 2026-12-26 — B4b: pantalla de plantillas
- RED: 28 pruebas de la pantalla fallaron sin la ruta. GREEN: suite del frontend, 2552 pruebas; tipos y lint sin observaciones.
- E2E real nuevo (`plantillas.real.spec.ts`, shard 2) en local, con PostgreSQL 17 y roles reales: temporada sin plantilla, rechazo por área de impresión, carga, prueba, activación, lista confirmada, reemplazo y retiro. 4 de 4. También `competencias.real.spec.ts`, 5 de 5, con la bandera encendida.
- La bandera se enciende solo en el backend descartable de los E2E. El shard 3 la prueba apagada, como en producción.
- Capturas de 11 estados en 320, 390, 820 y 1280 px y en ambos temas: sin desborde ni observaciones de axe. Demo y comparativas en la carpeta de evidencias.
- Decisión: activar un reemplazo es una sola operación; el diálogo de retiro la ofrece cuando hay otra revisión probada.
- Decisión: en APM se informa que todavía no se puede cargar (C1), en lugar de dejar que el servidor rechace el archivo.
- Risk: none en la pantalla; el contrato que usa es el de B4a.

### L24 — 2026-12-26 — Verificación independiente de B4 y correcciones
- PR #186 (B4a) y #187 (B4b, apilado). Verificación independiente de `f73cb53`: sin bloqueantes, nueve observaciones. Se corrigieron en una sola tanda, cada una con su prueba en RED antes.
- B4a (`fc5f354`): un área que señala otra hoja o corta una columna combinada se rechaza; una que llega a la última fila de la hoja se admite y no se corre. `docs/FASE-10-AUDITORIA.md` decía que una plantilla guardada antes de una regla nueva se detecta al generar: no es así, y se corrigió.
- B4b: el foco ya no vuelve al aviso de rechazo; mientras se escribe o se descarga no se cambia de temporada ni de tipo; un diálogo confirma el estado que mostró al abrirse, y si cambió, el servidor lo rechaza; en APM no se ofrece cargar ni el enlace desde la lista.
- GREEN: paquete de listas, 553 pruebas; suite del frontend, 2556.
- Verificación focalizada de `fc5f354` y `1ab183c`: sin bloqueantes ni regresiones. Queda un caso menor: «Atrás» del navegador durante una escritura saltea el bloqueo, y un error de esa escritura no se ve. El estado que se muestra al volver es el real.

### L25 — 2026-12-26 — Revisión visual de B4 y observaciones de RDD
RDD aprobó #186 (`fc5f354`) y #187 (`49c27d1`), sin bloqueantes y con observaciones menores. Pedido textual del responsable:

> Revisé visualmente B4. Autorizo realizar las siguientes mejoras junto con todas las observaciones pendientes de RDD.
>
> 1. Encabezado y distribución
> - Renombrar la pantalla a «Plantillas de listas de buena fe».
> - Reducir espacios verticales innecesarios.
> - Optimizar la distribución de temporada y tipo de competencia.
> - Aprovechar mejor el espacio disponible en escritorio.
>
> 2. Plantilla vigente
> - Reemplazar «Con qué salen las listas» por «Plantilla vigente».
> - Mostrar claramente revisión, temporada, tipo, estado y fecha de activación.
> - Evitar mensajes redundantes o contradictorios.
>
> 3. Revisiones
> - Mejorar la jerarquía visual y compactar las revisiones.
> - Mantener desplegables los detalles técnicos.
> - Diferenciar claramente los estados mediante texto, iconos y colores.
> - Destacar la acción principal y agregar iconos a las descargas.
>
> 4. Advertencias
> - Utilizar alertas visuales diferenciadas.
> - Mostrar primero una explicación comprensible para el administrador.
> - Dejar las referencias técnicas de celdas dentro de un desplegable.
> - Investigar la advertencia de la revisión 2 sobre las celdas fuera del área de impresión.
> - Verificar especialmente firmas, responsables y certificaciones.
> - Si se excluye contenido obligatorio, impedir la activación y explicar cómo solucionarlo.
>
> 5. Historial
> - Mejorar «Activaciones y retiros» mediante una línea temporal compacta con iconos, revisión y fecha.
>
> 6. Navegación
> - Asegurar que el módulo y grupo correspondiente estén visibles y destacados en el menú lateral al ingresar.
> - Evitar que la barra flotante de la demo tape controles.
>
> 7. Calidad
> - Resolver todas las observaciones anteriores de RDD.
> - Mantener el sistema de diseño y componentes compartidos.
> - Verificar accesibilidad, ambos temas, celular, tablet y escritorio.
> - Preparar comparativas antes/después y actualizar la demo.
>
> No incorporar funcionalidades nuevas fuera del alcance aprobado.
>
> Repetir verificación independiente, evaluación RDD y CI sobre los cambios definitivos.
>
> No integrar #186 ni #187 hasta mi aprobación visual.
> No avanzar con C1, U11 o Fase 10.
> No activar banderas ni desplegar.

- **Hallazgo.** Las celdas de la advertencia de la revisión 2 eran las cuatro firmas y la certificación médica. Ese archivo se podía activar y las listas habrían salido sin ellas. Ahora se rechaza al cargarlo: no se guarda y no hay nada que activar.
- **B4a** (`94f7389`). También se rechaza dejar afuera otro texto oficial o cortar el pie. Un aviso separa la explicación (`mensaje`) del lugar (`detalle`). Una imagen que llega justo al borde ya no da un aviso falso. RED: 18 casos. GREEN: suite del backend, 2251; con PostgreSQL 17, 21 de 21.
- **Contrato.** `avisos` pasa de textos a objetos. Nadie lo usa todavía: la pantalla está en el PR siguiente y la bandera nunca se encendió, así que no hay revisiones guardadas con la forma anterior.
- **B4b.** Resultado de la última acción en un solo lugar, que se limpia al empezar otra: así desaparece «Todavía no se usa» después de activar. Nombre y ruta de la pantalla en un solo archivo.
- **Observaciones de RDD.** Resueltas: aviso de carga que quedaba, imagen al borde, pruebas de lecturas fallidas, límite de 5 MB en un solo lugar, identificadores validados al leer, nombres, ruta duplicada, partes del ZIP con nombre y área `#REF!`. Se documentó que salir por cualquier enlace durante una escritura también oculta su resultado.
- Los diálogos de confirmación no dejaban llegar con el teclado a un desplegable: corregido.
- GREEN: suite del frontend, 2567; E2E real de plantillas y competencias, 9 de 9. Capturas de 12 estados en 320, 390, 820 y 1280 px y en ambos temas: sin desborde, objetivos menores de 44 px ni observaciones de axe.
- Risk B4a: item 3 (cambia la forma de `avisos` y rechaza archivos que antes se admitían). Risk B4b: item 3 (menú, insignia, aviso y diálogo compartidos).
- **Verificación independiente** de `94f7389` y `62305bb`: tres casos límite, corregidos con pruebas que antes fallaban. (1) Firmas o certificación escritas con una fórmula no se reconocían y el archivo se admitía. (2) Un signo suelto al costado se tomaba por texto oficial y se rechazaba. (3) «Elegí A4» se leía como una celda y la solución quedaba dentro del desplegable.
- También se corrigió: un error del archivo elegido que seguía a la vista después de otra acción, el grupo sin destacar en el menú compacto y más de una acción principal a la vez. Se agregaron pruebas del menú que se desplaza al abrir un grupo o cambiar de forma.
- GREEN: backend 2257, frontend 2570, E2E real 9 de 9.
- **Segunda verificación**, focalizada en las correcciones: resueltas. Señaló que el fondo del grupo compacto casi no se distinguía del módulo actual, y que con un archivo elegido había dos acciones principales. Ahora el grupo lleva un contorno y la acción principal pasa a ser la carga.
- **Queda igual que antes:** después de una descarga el foco vuelve al documento; la tecla Tab sigue desde el mismo lugar.
- **RDD, con el consentimiento del responsable para los dos cambios.** #186 (`fc5f354`..`da7e829`): las dos lentes señalaron que una revisión guardada con los avisos como texto no se podría leer. La bandera nunca se encendió, así que no se esperan filas así, pero no hacía falta depender de ese supuesto. Corregido en `d2d9d15`: se leen los dos formatos. RED y GREEN por la API con PostgreSQL 17; suite del backend, 2257. La corrección se validó y la revisión quedó aprobada. #187 (`49c27d1`..`47e84f6`): aprobada sin correcciones.
- **Observaciones que no bloquean, pendientes de decisión:** una nota al costado que diga «certificado», «médico» o «secretaria» rechaza el archivo si queda fuera del área de impresión; falta probar el límite de tres filas en blanco del pie; dos advertencias idénticas repetirían el mismo lugar; seis sugerencias de legibilidad (`AreaDeImpresion`, `InspectorCeldas`, `TemplatePanel`, `RevisionList`).

### L26 — 2026-12-27 — B4 aprobada e integrada, observaciones y preparación de C1
Textual:

> Apruebo visualmente B4.
>
> Autorizo integrar #186 y después #187 mediante merge commit, verificando la CI completa de main después de cada integración.
>
> Respecto de las observaciones de RDD:
>
> - Mantener el criterio conservador para certificaciones y firmas, con mensajes claros que expliquen cómo corregir la plantilla.
> - Resolver en un PR independiente las advertencias duplicadas, la prueba faltante de las tres filas en blanco y las mejoras de legibilidad.
>
> Autorizo integrar ese PR adicional cuando todos los controles correspondientes estén aprobados.
>
> Después, avanzá con la preparación de C1 (APM):
>
> - Recuperá todas las decisiones funcionales registradas.
> - Indicame dónde colocar FORMATO LBF 2026 (1).xls.
> - Evaluá la conversión única a XLSX y la compatibilidad con el motor actual.
> - Presentame la matriz completa de abreviaturas y sus posibles ambigüedades.
> - Analizá la conservación de las 90 fórmulas, la hoja oculta, los responsables, las imágenes y la impresión.
>
> Antes de implementar C1, presentame el diseño definitivo y las decisiones pendientes.
>
> Actualizá ROADMAP, ODD y Engram.
>
> Mantené verificación independiente, RDD y CI según corresponda.
>
> No actives banderas, no despliegues ni inicies U11 o Fase 10.

- **Integraciones.** #186 en `680e619`, #187 en `8426530` y #188 en `a95e86e`. `main` quedó con sus nueve controles en verde después de #186 y de #187; #188 se integró con sus 18 controles aprobados.
- **B4d** (`aab9574`, `ed54980`, `0674e32`). Una anotación que nombra una firma o un certificado sigue rechazando el archivo; ahora el mensaje dice cómo resolverlo y otro motivo indica las celdas. Cada advertencia y cada lugar aparecen una vez.
- RED: tres pruebas fallaron antes de implementar. La de las tres filas en blanco pasó de entrada: la regla se cumplía y faltaba cubrirla. GREEN: backend 2263, frontend 2571.
- Verificación independiente: 2512 archivos sintéticos con la misma decisión antes y después, salvo los textos agregados. Sin bloqueantes. Sus cuatro notas menores se corrigieron y se volvieron a comprobar.
- Capturas en cuatro anchos y dos temas: la distribución no cambió.
- RDD: `medium`, `review_due: false` (`under_budget`).
- Risk: none. Cambian textos; qué se admite y qué se rechaza queda igual.

### L27 — 2026-12-27 — C1: preparación
- Diseño en `docs/9bis/06-apm-c1-diseno.md`. No se escribió código del producto.
- Todo se midió con la copia sanitizada del repositorio. La plantilla del responsable todavía no está en la carpeta privada, y no se leyó esa carpeta.
- Conversión con Excel 16, ida y vuelta por `.xls`: conserva contenido, estilos visibles, altos, combinaciones, 90 fórmulas con su resultado, hoja oculta e imagen. Cambia el formato de fecha `D/M/YYYY` por el regional.
- El motor actual completó 3, 4, 12 y 30 deportistas sin cambios de código. Excel los abre sin reparar.
- El validador rechaza un archivo convertido por dos elementos de imagen que no conoce, además del rechazo previsto de APM.
- «Inspeccionar documento» ofrece quitar las hojas ocultas: con todas sus opciones borraría las 90 fórmulas.
- La hoja oculta trae Prejuveniles de 15 y 16 años, que el sistema no tiene y que compartirían inicial con Promocional.
- Siguiente paso: las seis decisiones del diseño.

### L28 — 2026-12-27 — Diseño de C1 aprobado
Textual:

> Apruebo el diseño de C1 con las siguientes decisiones definitivas.
>
> 1. Categorías
> - Mayor, Juvenil, Cuarta, Quinta, Sexta y Promocional.
> - De Cuarta se pasa directamente a Juvenil.
> - No existe Prejuvenil para nuestro circuito.
> - Consultá el instructivo de la LBF Nacional como referencia.
> - Respetá las excepciones reglamentarias ya contempladas por el sistema.
> - No utilizar las edades desactualizadas de la hoja oculta de APM.
>
> 2. Abreviaturas
> - Apruebo las 48 combinaciones propuestas.
> - Ramas: Damas y Varones.
> - Divisionales: Escuela, Transición, Intermedia y Federados.
> - Aceptar equivalencias inequívocas, como Femenino/Damas y Masculino/Varones.
> - Ante valores desconocidos, impedir la exportación e indicar qué corregir.
>
> 3. Impresión
> - Repetir encabezados.
> - Mantener juntos responsables, firmas y certificación.
> - Evitar nombres cortados.
> - Conservar el diseño oficial y priorizar la legibilidad.
>
> 4. Fechas
> - Utilizar dd/mm/aaaa.
>
> 5. Responsables
> - Únicamente entrenador y delegado.
> - Conservar el rótulo SUB DELEG y dejar sus datos vacíos.
>
> 6. Plantilla
> - Autorizo leer exclusivamente el XLSX oficial convertido y generar una copia sanitizada.
> - Preservar la hoja oculta, las 90 fórmulas y el logo.
> - No modificar los originales.
>
> Autorizo actualizar e integrar el PR #189 cuando todos los controles estén en verde y verificar posteriormente la CI de main.
>
> Después avanzá con C1a, cuando esté disponible el archivo convertido.
>
> Prepará muestras con 3, 10, 12 y 30 deportistas sintéticos, incluyendo nombres largos.
>
> Cumplí ODD, verificación independiente, RDD y CI.
>
> Autorizo commits, publicación y apertura del PR de C1a.
>
> No integres C1a ni avances con C1b sin mi aprobación visual.
> No actives banderas, no despliegues ni inicies U11 o Fase 10.

- El archivo convertido llegó como `LBF_APM.xlsx`. Se inspeccionó informando cantidades y ubicaciones: sin personas, con sus 90 fórmulas y el mismo logo. No trae los rótulos de responsables y su tabla tiene 28 filas.
- El instructivo Nacional coincide con las edades del sistema.

### L29 — 2026-12-27 — C1a implementada
- **#189** integrado con sus 18 controles en verde (`298fd38`).
- **Unidades.** Abreviaturas y control de exportación (`4c42c37`); plantilla oficial sanitizada, `ListaApm` y retiro del generador anterior (`ee0da01`).
- **RED.** Abreviaturas: 18 de 31 casos, más una prueba contra PostgreSQL y una de la pantalla. Generación: 23 de 27 pruebas fallan con el generador anterior.
- **Hallazgo en Excel.** El DNI del entrenador salía como `########`: la plantilla trae formato de fecha en esa celda. Las pruebas miraban el valor, no lo visible. Se agregó la prueba, que falló, y se fija el formato de cada número.
- **Hallazgo al imprimir.** En los nombres de varios renglones la primera línea rozaba el borde: cada renglón reserva 14 puntos y la fila se centra.
- **Controles.** Backend 2329, frontend 2572, tipos y lint, 19 pruebas contra PostgreSQL y 9 E2E reales, en verde. Nacional sale idéntica byte a byte en 16 archivos comparados con el código anterior.
- **Excel 16.** Doce libros sintéticos, de 3 a 80 deportistas: abren sin reparación, sin numerales, con la hoja oculta, las 90 fórmulas y el logo.
- **Verificación independiente.** Sin bloqueantes, sobre `4c42c37` y `ee0da01`: 372 listas APM, 56 de Nacional idénticas a las anteriores y alteraciones rechazadas en los dos formatos. De seis mutaciones, cinco las detectan las pruebas unitarias; quitar el control de rama y divisional solo la prueba contra PostgreSQL, que corre en la CI.
- **Sin corregir.** Un nombre de más de veinte caracteres chinos o emojis seguidos, sin espacios, podría no agrandar su fila.
- **Para decidir.** Imprimir hasta 25 deportistas en una sola hoja, más chica, en lugar de dos a escala oficial.

### L30 — 2026-12-27 — C1a aprobada e integrada; C1b autorizada
> Apruebo visualmente C1a con la escala oficial y las páginas verticales necesarias.
>
> Autorizo integrar el PR #190 mediante merge commit, siempre que los controles continúen en verde. Verificá posteriormente la CI de main.
>
> Registrá las observaciones menores de legibilidad como deuda técnica, sin generar otro PR exclusivamente por ellas.
>
> Después avanzá con C1b:
>
> - Validación y carga de plantillas APM desde ADMIN.
> - Compatibilidad con el sistema de plantillas vigente.
> - Preservación de la hoja oculta, fórmulas, imágenes y formatos oficiales.
> - Prueba, activación, retirada y versionado.
> - Aislamiento por escuela, temporada y tipo de competencia.
> - Mensajes claros ante incompatibilidades.
> - Interfaz responsive y consistente con el diseño aprobado.
> - Pruebas integrales y E2E con datos sintéticos.
>
> Prepará una demo navegable y evidencias visuales para mi revisión.
>
> Cumplí ODD, verificación independiente, RDD y CI.
>
> Autorizo commits, publicación y apertura del PR de C1b.
>
> No integres C1b sin mi aprobación.
> No actives banderas, no despliegues ni inicies U11 o Fase 10.

- **Impresión de APM, decidida.** Escala oficial, con las páginas que hagan falta.
- **#190** integrado con sus 18 controles en verde (`8cb2e56`). Revisión RDD de C1a: riesgo medio, tres lentes, aprobada y reconocida.
- **Deuda técnica de C1a** (S27), en `docs/9bis/06-apm-c1-diseno.md`, «Deuda técnica».
- **CI de `main`** sobre `8cb2e56`: 9 de 9 controles en verde.
- **C1b, RED:** 43 de 46 pruebas del validador APM, 2 de 3 de la prueba y 3 de la pantalla fallaban antes de implementarla.
- **C1b, GREEN:** backend 2379; PostgreSQL y HTTP 22; E2E real 10, con el circuito APM completo.
- **C1b, diferencial de Nacional:** 2500 archivos alterados con el código anterior y el nuevo. Mismo resultado, mensajes, mapa y prueba. Solo cambia el mensaje de un archivo APM cargado como Nacional.
- **C1b, 2500 variantes de APM.** Encontró un defecto: con un borde de menos en la última fila, la tabla quedaba más corta sin aviso. Ahora se rechaza y nombra la fila.
- **C1b, Excel 16:** la plantilla guardada por Excel y la convertida desde `.xls` se admiten. Las pruebas y las listas de 30 abren sin reparar, con 90 fórmulas, logo, hoja oculta, dos páginas y sin nombres cortados.
- **C1b, revisión visual propia.** Desde una competencia APM sin plantilla faltaba el enlace para cargarla: corregido, con prueba unitaria y E2E. Un archivo del otro tipo ya no pide «corregilo en Excel». Los rechazos por ancho o letra dicen qué hacer.
- **C1b, verificación independiente** sobre `60684ec`: tres bloqueantes, corregidos con prueba previa en rojo. (1) Una fila sin una línea entera de recuadro acortaba la tabla sin avisar: ahora se rechaza y nombra la fila. (2) Una Nacional con el delegado antes que el técnico mostraba un subdelegado inexistente. (3) El enlace desde la competencia APM, ya encontrado en la revisión propia. También: la advertencia de conservar la hoja oculta aparece aunque haya comentarios, propiedades o XML adjunto; las columnas detectadas siguen el orden de la hoja; los cinco mutantes que sobrevivían ahora se detectan.
- Repetido con el código corregido: 2500 variantes de Nacional sin diferencias; de 2500 variantes APM, 926 admitidas con el mismo mapa que antes.
- Aceptado sin cambio: la gramática cerrada admite `hiddenFill` y `hiddenLine` en las imágenes de los dos tipos, porque Excel los escribe al convertir la oficial. Los nombres en otra hoja o en una hoja oculta avisan, no rechazan: lo decide ADMIN, como en Nacional.
- **C1b, reverificación** de `be12c18`, limitada a los bloqueantes: todos resueltos. Se precisó en el diseño el límite de las filas de punta sin ninguna línea.
- Una prueba de base de datos comparaba la huella de dos copias de un Excel generado, que guarda la hora: fallaba si pasaba un segundo entre ambas. Ahora se genera una sola vez.
- **C1b, comprobaciones finales locales**: backend 2385, frontend 2575, base de datos 21 y E2E reales 10, sin fallas; tipos y lint limpios. Demo navegable con el validador y el generador reales, 13 estados en cuatro anchos y dos temas, sin desbordes ni problemas de accesibilidad automáticos.
- RDD sobre `dd95360`, con consentimiento: riesgo medio, tres lentes, aprobada y reconocida. Cinco observaciones que no bloquean. CI de #191: 18 de 18.

### L31 — 2026-12-27 — Aprobación de C1b y cierre de U10-BIS
Textual:
> Apruebo visualmente C1b.
>
> Antes de integrar, corregí el mensaje que identifica incorrectamente una plantilla APM incompleta como Nacional. Incorporá una prueba de regresión.
>
> Registrá las cuatro observaciones de legibilidad como deuda técnica.
>
> Actualizá ODD, ROADMAP y Engram con el cierre de U10-BIS.
>
> Repetí la verificación independiente focalizada, la evaluación RDD y la CI según corresponda.
>
> Autorizo integrar el PR #191 mediante merge commit cuando todos los controles obligatorios estén aprobados. Verificá posteriormente la CI de main.

El mismo mensaje pide el plan de U11, que tiene su propio documento, y mantiene: «No actives banderas en producción, no despliegues ni inicies Fase 10.»

- **Causa.** El tipo se decidía por el título, y el de APM también nombra a Intermedia: con una divisional de menos pasaba por Nacional. Ahora deciden solo las columnas, que son otras en cada tipo.
- **RED:** 8 pruebas de regresión fallaban antes del cambio: seis títulos incompletos, una sin los títulos de la tabla y una Nacional con el título de APM. **GREEN** con el cambio.
- **Verificación independiente focalizada:** encontró un caso que faltaba. Con el título incompleto y además sin la columna del nombre, no quedaban columnas para comparar, se volvía a mirar el título y una APM seguía pasando por Nacional. Corregido: si las columnas no distinguen el tipo, no se sugiere ninguno y se informa lo que falta. 7 pruebas más, en rojo antes del cambio.
- **Comprobaciones:** backend 2401 sin fallas. 2562 archivos del corpus de Nacional y 2500 variantes de APM: misma admisión y mismo mapa que antes de esta corrección. E2E de plantillas con backend y PostgreSQL: 5 de 5.
- **Deuda técnica:** las cuatro observaciones de legibilidad, en `docs/9bis/06-apm-c1-diseno.md`.
- **U10-BIS, cierre del desarrollo:** etapas A, B y C terminadas. Queda fuera de este cierre lo que ya estaba separado: R1, obligatoria antes de producción, y P2, a cargo del responsable. La bandera sigue apagada y nada está desplegado.
- **Recheck:** 0 de 160 combinaciones nombran el tipo equivocado y la admisión no cambió. Queda una observación menor, registrada en `docs/9bis/06-apm-c1-diseno.md`.
- **RDD:** la corrección (`dd95360..a5202b7`) da riesgo medio y no pide revisión (`under_budget`).
- **CI de #191:** 18 de 18 en `a5202b7`. Una corrida de la suite normal falló por `SupabaseAlmacenLecturaTest`, una prueba intermitente ajena a este cambio: la otra corrida del mismo commit pasó, y la repetida también.
- **Integrado:** #191 con merge commit, `main` en `bdc979d`. CI de `main`: 9 de 9.
