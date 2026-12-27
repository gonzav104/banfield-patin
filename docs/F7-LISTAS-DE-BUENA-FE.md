# Fase 7 · Lista de buena fe por competencia
Diseño aprobado · Banfield San Pedro · 16/12/2026. Implementación autorizada por unidades, sin activación ni despliegue.

**Estado (17/12/2026):** F7-1 a F7-6 integradas en `main` (PR #136–#141). Las secciones de diseño que siguen se conservan como se aprobaron; lo construido se describe al final. Apertura e impresión verificadas en Excel 16 el 23/12/2026 (ver «Verificación del archivo»).

## Resultado y límites

Una competencia CERRADA produce una sola lista lógica y un solo XLSX. El tipo de competencia decide entre APM y Nacional. No hay selector de divisional. Se incluyen todas las inscripciones PARTICIPA no desconvocadas, una vez por deportista, con sus datos de la temporada de la competencia. La generación no cambia la inscripción. Los avisos de F6 no descalifican personas.

RF-19 y la decisión de unificación se aplican a todos los confirmados, sin separar divisionales. Siguen vigentes RF-18, el bloqueo por faltantes de RF-20, RNF-05, RNF-08 y RNF-13.

**Evidencia y límite:** inspección local de XML de los dos libros de noviembre, sin volcar registros, imágenes ni valores personales. Ambos tienen cuatro filas deportivas ocupadas. Rosario utiliza únicamente Intermedia para personas. La decisión de usar Intermedia para todos es explícita, no una inferencia del ejemplo. Se contrastó el tercer insumo, «Modelo LBF - carrera(1).xlsx», con Rosario y su instructivo. Ningún formato de 2026 queda aprobado para 2027.

## APM · mapa observado

> Es la muestra con la que se relevó el formato. La plantilla oficial de 2026 tiene otras filas: su mapa está en F7-4.

Libro con 75 estilos de celda, una imagen, dos hojas apaisadas y sin validaciones de datos detectadas. Preservar dibujos, anclajes y formatos; no copiar valores del ejemplar original.

| Región de LBF APM 2026 | Lectura y tratamiento |
| --- | --- |
| D2:H5 | Cuatro bandas combinadas de título, una por fila. No cambiar. |
| B6:C8 y D6:H8 | Pares combinados por fila. D6 emisión, D7 evento y fecha, D8 organización. Confirmar texto y fuente de organización. |
| Fila 9; filas 10:13 usadas | A ordinal, B referencia de licencia sin valores en la muestra, C número deportivo, D apellido y nombre, E categoría/código, F club, G nacimiento, H DNI. No confundir A, B y C. |
| 14; 15:17 | 14 vacía con formato, no presumir cupo. 15 y 16 contienen referencias a delegación y 17 a función técnica; D/E y G/H tienen contenido heterogéneo. Confirmar el esquema de las dos filas de delegación, no tratarlas como dos personas obligatorias. |
| 18:24 | Reservar separaciones, firmas C20/G20, referencias al club C21/G21, combinación D20:E20 y notas B23:B24. |

11 combinaciones en la hoja visible, sin fórmulas. G10:G13 usa formato 165, diferente de 164 en G15 y G17. Conservar el tipo Excel definido para cada destino. La auxiliar oculta Hoja1 no es otra lista: funciones A3:A5, series C3:C33, D3:D14 y E3:E52 con fórmulas desde fila 4; referencias de categorías y nacimientos G4:N12. Combinaciones G4:G5, H4:H5, I4:J5, L4:L5, M4:N5. No confundir las series con capacidad ni calcular reglas de edad desde una referencia de otra temporada.

## Nacional · mapa observado en Rosario

Tres hojas visibles, 63 estilos de celda, dos imágenes en el paquete, sin validaciones de datos detectadas. A4 horizontal en LBF_Modelo_Federados_; A4 vertical en LBF_Modelo_Intermedia e INSTRUCTIVO. Preservar los nombres literales, incluido el guion bajo final.

- En las dos primeras hojas: títulos E1:H1, E2:H2, E3:H3 y E5:H5. Por fila 6:11, B:D rótulo y E:H valor combinado. E6 emisión; E7 institución; E8 evento y fecha; E9 organización; E10 disciplina; E11 categoría de cabecera por validar para lista mixta. No cambiar el título unilateralmente.
- Fila 12: A ordinal; B licencia calculada; C número (confirmar que corresponde al dorsal); D función; E apellido y nombre; F nacimiento; G DNI; H categoría individual. La muestra deja D sin valor para atletas. No inventar un literal obligatorio. F13 y G13 tienen formatos 164 y 165. La indicación de apellido antes de nombres no fija el orden entre competidores.

| Hoja | Deportistas | Funciones y firmas | Fórmulas |
| --- | --- | --- | --- |
| LBF_Modelo_Federados_ | A13:A20 numerada, sin personas cargadas. Ocho posiciones aparentes, no ocho cupos adicionales. | D21 técnico, D22 delegado. Firmas 25:26 y 29:30, notas 32:33. 16 combinaciones. | B15:B22 compartida, raíz +G15. B13:B14 sin fórmula: no completarlas por analogía. |
| LBF_Modelo_Intermedia | 13:16 ocupadas, 17 separador. | C18:D18 combinado para técnico, D19 delegado; E:G datos de ambos. Firmas 22:23 y 26:27, notas 29:30. 17 combinaciones. | B13:B16 y B18:B19 compartidas, raíces +G13 y +G18. No escribir B ni usar licencia.numero como sustituto. |
| INSTRUCTIVO | Sin participantes. Instrucciones en A1:A17; referencias A19:D25. | Sin combinaciones. | Sin fórmulas. Conservar sin convertir su tabla en regla anual permanente. |

### Contrato de las copias sanitizadas de 2026

El modelo de carrera, no el ejemplo de Rosario, es la base Nacional. En Intermedia conserva ocho posiciones (13:20), técnico y delegado (21:22), firmas (25:26 y 29:30) y notas (32:33). Las dos hojas deportivas tienen 16 combinaciones cada una. El modelo trae fórmulas compartidas B14:B19 y B21:B22. Se conserva la referencia relativa a G de cada fila y se completa el mismo patrón en B13 y B20, sin valores manuales ni resultados almacenados. El instructivo A15:A17 remite las excepciones federadas al reglamento; no se codifican por inferencia.

APM (plantilla oficial recibida el 27/12/2026) conserva 28 filas de tabla, 11 a 38, las firmas, la certificación, el logo y la hoja oculta con sus 90 fórmulas. Llegó sin personas; se retiraron los contactos de D3. En ambos libros se eliminaron propiedades de autor, metadatos de intercambio, descripciones de dibujos, cadenas sin uso y resultados almacenados de fórmulas. Cada revisión se valida por SHA-256 antes de usarla. Las filas de personas solo se completarán al exportar.

## Decisiones aprobadas

- XLSX editable: APM utiliza su plantilla; Nacional escribe siempre en LBF_Modelo_Intermedia, incluidos Federados. La hoja de Federados se conserva sanitizada sin participantes. No se elige divisional ni se crean listas separadas. Mantener la divisional individual en el modelo y respetar la representación oficial.
- Edad al 31 de diciembre = año de la temporada menos año del nacimiento válido. Categoría y orden definitivos:

| Orden | Categoría | Edad |
| --- | --- | --- |
| 1 | Mayor | 18 o más |
| 2 | Juvenil | 15–17 |
| 3 | Cuarta | 13–14 |
| 4 | Quinta | 11–12 |
| 5 | Sexta | 9–10 |
| 6 | Promocional | 7–8 |

- ADMIN puede ajustar la categoría por excepción deportiva. Conservar el cálculo y el ajuste por separado, auditar el cambio y usar la categoría final tanto para ordenar como para exportar. Dentro de cada categoría ordenar por apellido y luego nombres, en ese mismo orden de presentación. No fijar años de nacimiento ni inventar excepciones federadas de Cuarta o Juvenil, códigos u orden para Transición. Mostrar casos sin regla para resolución expresa.
- Entrenador y delegado predeterminados por escuela; ADMIN puede sustituir cada función por competencia sin cambiar los valores del club. No deducir responsables de la cuenta ADMIN ni de los tutores. No crear firmas ni valores ficticios.
- Ampliar automáticamente el bloque para todos los participantes. Desplazar separadores, responsables, notas y firmas, conservar numeración, fórmulas relativas y compartidas, estilos, tipos, logos, áreas y configuración de impresión. No truncar, sobrescribir el pie ni usar otra hoja como desborde. Verificar con el modelo oficial dónde termina cada bloque.
- Vista previa con datos faltantes por campo, advertencias no bloqueantes de F6 y regeneración durante la preparación. Los faltantes obligatorios de la plantilla impiden exportar; no crear nuevas condiciones de elegibilidad deportiva.

### Versiones definitivas

Una lista lógica por competencia, con múltiples versiones definitivas inmutables. La descarga de preparación no confirma. ADMIN confirma expresamente la revisión previsualizada. Conservar los bytes exactos en almacenamiento privado y metadatos en PostgreSQL (escuela, competencia, versión, responsable, instante, revisión de plantilla, huella y referencia privada). Una edición externa del XLSX no modifica la versión archivada.

Serializar la asignación de versión por competencia, con unicidad e idempotencia. No mantener bloqueos durante la generación o la transferencia. Validar que el objeto privado existe y coincide con su huella, revalidar la revisión y registrar confirmación y auditoría en la misma transacción. Ante fallo no publicar versiones parciales; reconciliar objetos huérfanos sin borrar versiones confirmadas. Consultar y descargar el historial solo con autorización ADMIN de la escuela. Cambiar los datos de origen no altera versiones anteriores.

## Modelo, validación y flujo

| Dato | Fuente / brecha |
| --- | --- |
| Club, atleta | escuela.nombre_federativo; deportista.apellido, nombre, dni y fecha_nacimiento. Validar faltantes; no sustituir el nombre federativo sin aprobación. |
| Evento | competencia.nombre, fecha, lugar, tipo, temporada_id. Lugar no equivale a organizador. Emisión con fecha local de Argentina. |
| Participación | inscripcion_competencia con escuela_id y competencia_id, PARTICIPA y desconvocado_en nulo. Reutilizar criterio del consolidado; no filtrar silenciosamente por estado deportivo posterior. |
| Deporte | deportista_temporada.categoria, rama, divisional, numero_corredor; son opcionales en origen. No usar la temporada activa por defecto. |
| Licencia | licencia de la misma escuela, persona y temporada solo si el contrato la exige. No transformar las advertencias F6 en bloqueos generales. |
| Faltantes | No se identificó designación por competencia para funciones, organizador ni catálogo de códigos externos versionado. Validar con el responsable antes de proponer migraciones. |

Referencias: backend/src/main/resources/db/migration/V1__crear_esquema_inicial.sql (21, 123, 203, 413, 447), V41 y V42; ConsolidadoAdminService.java:93. Consultar mediante uniones externas cuando falte un dato para poder informar el error en vez de omitir al confirmado.

- ADMIN abre el consolidado cerrado y solicita validar. Mostrar cantidad, formato, versión y errores por deportista/campo o cabecera. Propuesta: validar documento y nacimiento, compatibilidad del código, duplicados, roles, capacidad, totalidad y plantilla aprobada. Sin mensajes con DNI, fecha individual ni contenido del libro en logs.
- Propuesta REST: validación de solo lectura y POST de exportación con CSRF y versión esperada, autorizados en backend por rol, escuela y sesión vigente. Revalidar en la descarga incluso tras una previsualización correcta. Sin acceso FAMILIA ni URL pública. Entrega privada como adjunto XLSX, nombre sin datos personales y Cache-Control: no-store.
- Leer una instantánea coherente de todos los datos. El cierre fija respuestas, no los datos personales. Comparar una revisión opaca que cubra también datos deportivos, personal y plantilla. Generar fuera de bloqueos largos. Antes de entregar, verificar de nuevo estado, autorización y revisión en transacción corta; ante cambio descartar el resultado y pedir revalidación. Evitar duplicar eventos por doble envío.
- Registrar actor, escuela, competencia, instante, acción, versión de plantilla, total y resultado; nunca el libro ni las filas. Registrar generación antes de enviar bytes, no confundir generación con recepción. Si falla la auditoría no entregar. RNF-05: consulta ADMIN y retención mínima de 12 meses.

## Apache POI y preservación

Arquitectura: módulo backend con lector de instantánea, validador común y adaptadores APM y Nacional. Abrir por solicitud una copia sanitizada con XSSF, sin compartir instancias ni construir un libro nuevo. Usar Apache POI (poi-ooxml). Catálogo por temporada, formato y revisión inmutable con hash, celdas permitidas, firmas de estructura y capacidad aprobada. Sin coincidencia exacta, detenerse.

Preferir modelo oficial vacío. Si se sanitiza un ejemplar, revisar también cadenas compartidas sin usar, cachés de fórmulas, propiedades, comentarios, nombres definidos, hojas ocultas, imágenes, objetos y vínculos externos. No publicar el resultado sin inspección independiente. Conservar solo recursos aprobados. Nunca usar los ejemplares reales como fixtures.

Escribir datos como texto literal o fecha/número según el contrato, sin interpretar entradas como fórmulas. Probar ceros iniciales y cálculo de B desde G. Preservar fórmulas y recalcular sus resultados sin sustituirlas por valores; evitar evaluateInCell. No asumir que desplazar filas preserva anclajes, impresiones o fórmulas compartidas. Comparar XML semántico y reabrir con un lector independiente. Referencia: https://poi.apache.org/components/spreadsheet/eval.html

## Unidades ODD autorizadas

| Unidad | Entrega y condición de aceptación |
| --- | --- |
| F7-1 | Contrato anual y plantillas sanitizadas: contraste con el tercer modelo, equivalencias, estilos, firmas y capacidad. Prueba de ida y vuelta sin pérdida. |
| F7-2 | Fuentes faltantes y designaciones aprobadas, permisos y auditoría con datos sintéticos. |
| F7-3 | Selección del conjunto cerrado, revisión coherente y validación por campo sin exclusiones silenciosas. |
| F7-4 | Adaptador APM: una lista, cabeceras, códigos, formatos y pie intactos. |
| F7-5 | Adaptador Nacional: una lista mixta, fórmulas y hojas preservadas, sin selector. |
| F7-6 | Flujo ADMIN accesible, descarga, confirmación e historial inmutable, concurrencia y cierre con pruebas integrales. |

Pruebas: cero, uno, cuatro, límite, límite + 1 y 30 confirmados sintéticos; distintas divisionales juntas, temporadas cruzadas, bajas, datos faltantes, permiso entre escuelas, cambio concurrente y fallo de auditoría. Comparar tipos, valores autorizados, fórmulas y resultados, estilos efectivos, dimensiones, combinaciones, dibujos, hashes de imágenes, visibilidad, validaciones e impresión. Inspeccionar apertura en Excel sin reparaciones y salida impresa. Medir desde solicitud hasta archivo completo: ≤5 s para 30 participantes (RF-20/RNF-08); medido el 17/12/2026 en local con 30 participantes sintéticos: borrador 1,2 s y confirmación 0,26 s. Bloquear la entrega si no se preserva el formato.

## F7-2 · Datos propios de la lista

V43 agrega `lista_cabecera` (organizador y categoría de encabezado, por competencia) y `lista_responsable` (ENTRENADOR y DELEGADO: predeterminado del club o reemplazo por competencia). DNI y nacimiento admiten vacío para que la vista previa los informe como faltantes. Concesiones en `backend/ops/postgresql/autorizar-runtime-f7.sql`, posteriores a `autorizar-runtime-f6.sql`.

| Operación (ADMIN) | Ruta |
| --- | --- |
| Predeterminados del club | `GET /api/admin/lista-buena-fe/responsables`, `PUT .../responsables/{funcion}` |
| Datos vigentes de una competencia | `GET /api/admin/competencias/{id}/lista-buena-fe/datos` |
| Encabezado | `PUT .../lista-buena-fe/cabecera` |
| Reemplazo por competencia | `PUT .../lista-buena-fe/responsables/{funcion}` y `POST .../{funcion}/restablecer?versionEsperada=` |

Las escrituras usan `versionEsperada` (0 para un alta), comparten la bandera de competencias y se rechazan en `CANCELADA`. La auditoría registra función y alcance, sin datos personales.

## F7-3 · Vista previa y categorías

V44 agrega `lista_ajuste_categoria` (concesiones en el mismo `autorizar-runtime-f7.sql`, ejecutado después de V44).

| Operación (ADMIN) | Ruta |
| --- | --- |
| Vista previa de una competencia `CERRADA` | `GET /api/admin/competencias/{id}/lista-buena-fe/vista-previa` |
| Ajuste de categoría (`null` vuelve a la calculada) | `PUT .../lista-buena-fe/categorias/{convocatoriaId}` |

Faltantes que impiden exportar: nombre federativo, organizador, entrenador y delegado con DNI y nacimiento, y por deportista apellido, nombre, DNI, nacimiento, categoría, rama y divisional. En APM también es obligatorio el número de corredor (RF-18), y la rama y la divisional tienen que ser una de las que se abrevian: si no, el campo llega como `rama.desconocida` o `divisional.desconocida`, sin su valor. La respuesta de la vista previa lleva el DNI de cada deportista enmascarado. La columna de categoría se escribe como texto completo en Nacional: categoría, rama y divisional (decisión del 17/12/2026). En APM va abreviada desde el 27/12/2026, con una letra por cada una, como CDT; la matriz y las equivalencias están en `9bis/06-apm-c1-diseno.md`. Un nacimiento anterior al 1/3/1900 también falta, porque Excel no puede mostrarlo. El alta y la edición de deportistas, los pedidos de corrección y los responsables admiten fechas desde 1900 y anteriores a hoy.

## F7-4 · Exportación APM

`ListaApm` completa la plantilla oficial con el motor de edición selectiva, y `VerificadorLista` comprueba que no cambió nada más. D6 emisión, D7 evento y fecha, D8 organizador; desde la fila 11, ordinal, número, apellido y nombre, categoría abreviada, club, nacimiento y DNI (la columna de licencia queda vacía). La plantilla no trae los rótulos de los responsables: se escriben en las filas 36 a 38, `DELEG` con el delegado, `SUB DELEG` sin datos y `TECN` con el entrenador. Hay lugar para 25 deportistas; con más se agregan filas y se desplaza el pie. La descarga por HTTP, la auditoría y las versiones llegan en F7-6.

Todas las fechas salen `dd/mm/aaaa` y todos los números sin separadores: la plantilla trae formato de fecha en el DNI de las filas 37 y 38, y separador de miles en las filas 33 a 36.

## F7-5 · Exportación Nacional

Siempre `LBF_Modelo_Intermedia`, con Federados incluidos; las otras hojas quedan intactas. E6 emisión, E7 institución, E8 evento y fecha, E9 organizador, E11 categoría de cabecera si se cargó. Desde la fila 13: ordinal, número, apellido y nombre, nacimiento, DNI y categoría completa. La licencia es la fórmula `+G` de la plantilla y la función queda vacía. Entrenador y delegado van en `TECNICO/A` y `DELEGADO/A`. Con más de ocho deportistas se agregan filas y se desplazan responsables, firmas y notas.

## F7-6 · Borrador, versiones e interfaz ADMIN

| Operación (ADMIN, competencia `CERRADA`) | Ruta bajo `/api/admin/competencias/{id}/lista-buena-fe` |
| --- | --- |
| Borrador Excel para revisar | `POST /borrador` |
| Confirmar la versión definitiva | `POST /versiones` con la `revision` de la vista previa |
| Historial y descarga | `GET /versiones`, `GET /versiones/{numero}/archivo` |

V45 agrega `lista_version`: el runtime solo inserta y lee. Los bytes van al almacenamiento privado existente; sin él, confirmar y descargar responden `503 ALMACEN_NO_DISPONIBLE` y el borrador sigue disponible. Confirmar dos veces la última revisión devuelve la misma versión. La descarga verifica tamaño y SHA-256 antes de entregar.

Pantalla (9-BIS U10): sección «Lista de buena fe» del detalle, `/admin/competencias/{id}?pestana=lista`. Con la competencia `CERRADA` muestra los datos faltantes agrupados por deportista, encabezado, responsables, confirmados por categoría (de Mayor a Promocional, en el orden del servidor), generación y versiones. Elegir una categoría no la guarda hasta «Guardar», y cambiar un responsable predeterminado se confirma porque afecta a las demás competencias. Con la competencia `FINALIZADA` o `CANCELADA` quedan el historial y la descarga de las versiones confirmadas.

### Verificación del archivo

Excel muestra `########` cuando un número o una fecha no entra en su columna, aunque el valor sea correcto. En Nacional le pasaba al nacimiento (la plantilla prevé año de dos cifras y la lista usa cuatro) y al número de orden desde el 10. Esas celdas llevan «reducir hasta ajustar»: no cambian la plantilla, los anchos ni la paginación.

| Qué se comprueba | Dónde |
| --- | --- |
| Paquete OOXML completo: cierre y CRC del ZIP, XML bien formado, tipos y relaciones | `LibroVerificado` (backend) y `e2e/support/xlsx.ts`, un lector propio que no usa POI |
| Fidelidad a la plantilla: hojas, imágenes, combinaciones, anchos, márgenes, papel, encabezado y fórmulas | `LibroVerificadoTest`, con 1 deportista, la capacidad, uno más y 30. No compara altos de fila ni textos fijos |
| Borrador y versión definitiva en los dos formatos, contra PostgreSQL | `ListaBuenaFeRuntimeDbTest` |
| Descarga desde el navegador: nombre, tipo, tamaño y, en la versión, SHA-256 igual al registrado | `competencias.real.spec.ts` |
| Apertura sin reparación, celdas legibles y salida impresa | A mano, en Excel 16. Repetir si cambian la plantilla o el generador |

Impresión: Nacional ocupa una página de ancho y las necesarias de alto, con márgenes laterales de 0,25". Los nombres largos se parten en líneas, los encabezados de columna se repiten en cada página y la certificación médica no queda sola en una página. El título «Comité» sale recortado, igual que en la plantilla. APM conserva el papel, los márgenes y la escala de su plantilla, que ya en blanco ocupa dos páginas: los encabezados se repiten y los responsables, las firmas y la certificación van juntos en la última.

Pendiente menor: en Nacional, un número de corredor de 7 cifras o más se vería en notación científica. Los reales son mucho más cortos; el límite del campo se revisa en Fase 10 (A5).

Para habilitarlo en un entorno: volver a ejecutar `autorizar-runtime-f7.sql` después de V45, cargar `escuela.nombre_federativo` (no tiene pantalla: sin él la lista queda incompleta) y permitir el tipo XLSX en el bucket privado. Un fallo entre la subida y el registro deja un objeto sin referencia, que nunca es una versión.

Las plantillas por temporada y tipo (U10-BIS) tienen su propia activación: `docs/9bis/05-plantillas-maestras-lbf.md`, «Activación». Con esa bandera apagada, el generador usa solo las copias del repositorio.
