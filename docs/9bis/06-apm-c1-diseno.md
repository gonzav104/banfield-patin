# C1 · Lista de buena fe APM sobre su plantilla oficial

**Estado (27/12/2026):** diseño para aprobar. Nada de esto está implementado: APM sigue con el generador anterior.

Medido sobre la copia sanitizada de APM que ya está en el repositorio. La plantilla que consiguió el responsable, `FORMATO LBF 2026 (1).xls`, todavía no está en la carpeta privada: lo que depende de ella se marca con 🔎.

## Decisiones ya tomadas
| Decisión | Fecha |
| --- | --- |
| APM acepta XLSX | 26/12/2026 |
| La categoría se abrevia con las iniciales de categoría, rama y divisional: CDT, CVT, SDT. Es una convención de Banfield, sin instructivo oficial. Reemplaza el texto completo aprobado el 17/12/2026 | 26/12/2026 |
| Nacional sigue con el texto completo | 26/12/2026 |
| Una sola lista por competencia, con todos juntos, de Mayor a Promocional y por apellido | 16/12/2026 |
| El número de corredor es obligatorio en APM. «LIC / SEG» queda vacía | 17/12/2026 |
| Se conserva todo lo que no es dato variable. Cada excepción se aprueba | 23/12/2026 |
| Las filas que faltan copian una fila interior del bloque | 23/12/2026 |
| Una plantilla retirada sin reemplazo impide listas nuevas; las versiones confirmadas no cambian | 26/12/2026 |
| Ningún archivo con personas sirve de plantilla. El original no se modifica | 23/12/2026 |

## Dónde va el archivo
```text
~/banfield-plantillas/2026/originales/     FORMATO LBF 2026 (1).xls    intacto
                                           FORMATO LBF 2026 (1).xlsx   guardado desde Excel
~/banfield-plantillas/2026/sanitizadas/    apm-2026.xlsx               la genera la herramienta de limpieza
```

1. Abrir el `.xls` en Excel y comprobar que no tenga personas cargadas. También en `Hoja1`, que está oculta.
2. Volver a ocultarla y usar «Guardar como» → «Libro de Excel (.xlsx)», en la misma carpeta.
3. **No usar «Inspeccionar documento» con todas sus opciones.** Entre ellas está quitar las hojas ocultas, y borraría `Hoja1` con sus 90 fórmulas. El autor y las propiedades los quita la herramienta de limpieza en una copia.

La limpieza informa cantidades, tipos y ubicaciones, nunca valores, igual que con Nacional. Leer esa carpeta requiere autorización.

## Conversión única a XLSX
Medida con Excel 16: la copia sanitizada se guardó como `.xls` y se volvió a guardar como `.xlsx`.

| Qué | Resultado |
| --- | --- |
| Contenido, alineación, bordes, rellenos y ajuste de texto | Iguales en las 405 celdas con contenido o estilo |
| Altos de fila y combinaciones | Iguales |
| 90 fórmulas | Iguales, y con su resultado guardado |
| Hoja oculta | Sigue oculta |
| Imagen | Los mismos bytes |
| Papel, orientación, márgenes y área de impresión | Iguales |
| Formato de fecha `D/M/YYYY` | Pasa a ser la fecha corta regional: cambia según la computadora |
| Anchos de columna | Redondeo a píxeles, menos de 0,1 carácter |

Conviene convertir una sola vez, con Excel, y conservar los dos archivos. Convertir en el servidor exigiría leer `.xls`, un formato binario antiguo que hoy se rechaza por seguridad.

Las celdas vacías sin letra propia toman la de base del libro. No se ve.

🔎 `Hoja1` parece el origen de listas desplegables («Deportista», «Entrenador», «Delegado»). Un `.xls` las guarda solo si usan un nombre definido, y ese nombre sobrevive a la conversión. La copia sanitizada no trae ninguna. Si el original las trae, hoy el validador rechazaría el archivo: habría que admitirlas y enseñar al motor a correrlas, o quitarlas de la copia.

## Compatibilidad con lo ya construido
| Pieza | Estado |
| --- | --- |
| Motor | Compatible. Con 3, 4, 12 y 30 deportistas cambia la hoja visible y, si se agregan filas, el orden de cálculo y el área de impresión. Excel 16 abre los cuatro sin reparar |
| Gramática | Falta admitir dos elementos inofensivos que Excel agrega a una imagen al convertir (`hiddenFill` y `hiddenLine`) |
| Detección del mapa | Hay que escribirla: los rótulos son otros |
| Validador | Hay que quitar el rechazo de APM y medir la columna de nombres con su letra, Arial 10 |
| Verificador | Se reutiliza. Hay que admitir sus excepciones |
| Mensaje de «Inspeccionar documento» | Con una hoja oculta tiene que avisar que no se la quite |
| Pantalla | Ya informa el tipo. Hay que habilitar la carga y mostrar los campos de APM |

### Diferencias del mapa
| Dato | Nacional | APM |
| --- | --- | --- |
| Título | LISTA DE BUENA FE - INTERMEDIA | LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS |
| Evento | EVENTO Y FECHA REALIZACION | EVENTO Y FECHA |
| Institución | En el encabezado | En la columna CLUB, por deportista |
| Categoría de la lista y disciplina | En el encabezado | No existen |
| Licencia | Fórmula que copia el documento | LIC / SEG, vacía |
| Número, nacimiento y documento | Nº · F. NAC. · DNI | Nº DEP · FECHA NAC · NUM DNI |
| Función | Columna propia | 🔎 En la columna de categoría, solo para los responsables |

El mapa guardado admite campos ausentes. Los mapas de Nacional ya guardados se siguen leyendo igual.

## Abreviaturas
Letra de la categoría, de la rama y de la divisional, en ese orden y en mayúsculas.

| Categoría | Letra | · | Rama | Letra | · | Divisional | Letra |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Mayor | M | | Damas | D | | Escuela | E |
| Juvenil | J | | Varones | V | | Transición | T |
| Cuarta | C | | | | | Intermedia | I |
| Quinta | Q | | | | | Federados | F |
| Sexta | S | | | | | | |
| Promocional | P | | | | | | |

Las categorías son las del sistema. Las divisionales salen del título de la propia plantilla.

### Matriz completa
| | Damas Escuela | Damas Transición | Damas Intermedia | Damas Federados | Varones Escuela | Varones Transición | Varones Intermedia | Varones Federados |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Mayor** | MDE | MDT | MDI | MDF | MVE | MVT | MVI | MVF |
| **Juvenil** | JDE | JDT | JDI | JDF | JVE | JVT | JVI | JVF |
| **Cuarta** | CDE | **CDT** | CDI | CDF | CVE | **CVT** | CVI | CVF |
| **Quinta** | QDE | QDT | QDI | QDF | QVE | QVT | QVI | QVF |
| **Sexta** | SDE | **SDT** | SDI | SDF | SVE | SVT | SVI | SVF |
| **Promocional** | PDE | PDT | PDI | PDF | PVE | PVT | PVI | PVF |

Son 48 combinaciones y 48 códigos distintos. En negrita, los tres ejemplos del responsable. La matriz no afirma que las 48 se compitan.

### Ambigüedades
Dentro de esas listas no hay ninguna. Aparecen con lo que quede fuera, porque rama y divisional son texto libre:

| Caso | Problema | Propuesta |
| --- | --- | --- |
| Rama o divisional vacía | El código quedaría de dos letras | Ya resuelto: hoy impide exportar |
| «Femenino», «Masculino» | Darían F y M, y no D y V | Impedir la exportación y pedir «Damas» o «Varones» |
| «Mixta» | No tiene letra | Impedir la exportación |
| «Iniciación», «Formativa», «Elite» | Comparten inicial con Intermedia, Federados y Escuela | Impedir la exportación y nombrar las cuatro admitidas |
| Mayúsculas, tildes, singular y plural | «transicion», «Dama», «Varón», «Federada» | Se aceptan como equivalentes |
| Varias palabras | «Damas Transición» en un solo campo | Impedir la exportación: no se adivina cuál es cuál |
| **Prejuvenil** | Compartiría la P con Promocional | Requiere una decisión: ver abajo |

Se recomienda la lista cerrada. Tomar la primera letra de cualquier texto parece más simple, pero escribiría códigos equivocados sin que nadie lo note. El aviso aparece en la vista previa, junto al deportista, y el dato se corrige en sus datos deportivos de la temporada. Solo afecta a APM.

**Prejuvenil.** La hoja oculta trae una tabla con otras categorías: Mayores de 19 en adelante, Juveniles de 17 y 18, **Prejuveniles de 15 y 16**, y después las mismas cuatro que usa el sistema. Sus años de nacimiento corresponden a 2021, así que puede ser un resto. El sistema usa una sola tabla, aprobada el 16/12/2026, con Juvenil de 15 a 17 y Mayor desde 18.

## Qué se conserva y qué cambia
| Parte | Tratamiento |
| --- | --- |
| 90 fórmulas | Están todas en `Hoja1`: 30 en C4:C33, 11 en D4:D14 y 49 en E4:E52. Son series que se cuentan a sí mismas y no miran la hoja visible. No se tocan |
| Hoja oculta | Queda idéntica byte a byte y oculta. El sistema no usa sus edades ni sus años. Al cargar la plantilla se avisa que existe |
| Imágenes | El logo no se mueve: está arriba de la tabla. Los mismos bytes |
| Hoja activa | Ya abre en la visible: no hace falta la excepción de Nacional |
| Textos, estilos, combinaciones, anchos | Iguales |
| Filas agregadas | Copian una interior. Hoy se copia la última, que tiene otra alineación |
| Categoría | La abreviatura entra en una línea: se eliminan el ajuste de texto y las filas más altas que hoy agrega el generador |

### Responsables
Hoy el delegado va en la fila 15 con «DELEG», el entrenador en la 17 con «TECN» y la 16 queda vacía. 🔎 La copia sanitizada no conserva los rótulos originales: con la plantilla oficial se usan los que traiga, y solo se escriben si faltan. La fila 14 vacía tiene el formato de un deportista: con el original se confirma si es un quinto lugar o un separador.

### Impresión
La copia no define papel y Excel la toma como Carta; es apaisada, sin ajuste de escala. Medido con Excel 16:

| Deportistas | Páginas | Qué pasa |
| --- | --- | --- |
| 3 y 4 | 1 | Entra completa |
| 12 | 2 | El corte cae en medio de los responsables, y las firmas quedan en otra página |
| 30 | 3 | Las firmas y la certificación quedan solas en la tercera, y las páginas siguientes no repiten los títulos de las columnas |

## Decisiones pendientes
| | Decisión | Recomendación |
| --- | --- | --- |
| D1 | ¿APM usa las seis categorías del sistema, o tiene Prejuvenil? | Las seis. Si existe Prejuvenil, hacen falta sus edades y otra letra |
| D2 | ¿Lista cerrada de ramas y divisionales, que impide exportar lo que no conoce? | Sí |
| D3 | Impresión con más de una página | Conservar papel, márgenes y escala oficiales. Repetir los títulos y cortar sin separar las firmas de los responsables |
| D4 | Fechas | `dd/mm/aaaa` en las tres (emisión, deportistas y responsables), como en Nacional: el formato convertido depende de la computadora |
| D5 | Segunda fila de delegación | Vacía, como hoy |
| D6 | Autorización para leer el `.xlsx` convertido y generar su copia limpia | Necesaria antes de empezar C1a |

## Unidades propuestas
| Unidad | Alcance | Riesgo previsto |
| --- | --- | --- |
| C1a | Limpieza y copia versionada nueva; mapa de APM; abreviaturas y su control en la vista previa; generación con motor y verificador; retiro del generador anterior. Muestras de 3, 4, 12 y 30 para revisar en Excel | Contrato del archivo y un motivo nuevo que impide exportar |
| C1b | Validación y carga de plantillas APM desde ADMIN; pantalla, demo y E2E | Seguridad: amplía lo que se admite |

Cada una con RED y GREEN, verificación independiente, RDD, Excel 16 y revisión visual. La copia versionada nueva cambia la revisión de las vistas previas de APM; las versiones confirmadas conservan su archivo.
