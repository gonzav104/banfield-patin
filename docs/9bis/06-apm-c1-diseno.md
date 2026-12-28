# C1 · Lista de buena fe APM sobre su plantilla oficial

**Estado (27/12/2026):** diseño aprobado por el responsable, con las decisiones definitivas de abajo. C1a está integrada (#190), con la escala oficial y las páginas verticales necesarias aprobadas por el responsable. C1b, la carga desde ADMIN, está implementada y espera su aprobación para integrarse.

El responsable dejó la plantilla convertida, `LBF_APM.xlsx`, en la carpeta privada. Las mediciones de conversión y del motor se hicieron antes, con la copia sanitizada del repositorio.

## Decisiones definitivas (27/12/2026)
| | Decisión |
| --- | --- |
| Categorías | Mayor, Juvenil, Cuarta, Quinta, Sexta y Promocional. De Cuarta se pasa a Juvenil: **no existe Prejuvenil**. La referencia es el instructivo Nacional de la LBF. Se respetan las excepciones que el sistema ya contempla. Las edades de la hoja oculta no se usan |
| Abreviaturas | Las 48 combinaciones. Ramas: Damas y Varones. Divisionales: Escuela, Transición, Intermedia y Federados. Se aceptan equivalencias inequívocas, como Femenino y Masculino. Un valor desconocido impide exportar y dice qué corregir |
| Impresión | Repetir encabezados; mantener juntos responsables, firmas y certificación; evitar nombres cortados; conservar el diseño oficial y priorizar la legibilidad |
| Fechas | `dd/mm/aaaa` |
| Responsables | Solo entrenador y delegado. Se conserva el rótulo `SUB DELEG`, con sus datos vacíos |
| Plantilla | Lectura autorizada solo del XLSX oficial convertido, para generar una copia sanitizada. Se preservan la hoja oculta, las 90 fórmulas y el logo. Los originales no se modifican |

El instructivo Nacional trae la misma tabla que el sistema: 18 en adelante, 15 a 17, 13 y 14, 11 y 12, 9 y 10, 7 y 8, con la edad al 31 de diciembre. Aclara que Cuarta y Juveniles federados siguen el reglamento nacional; eso se resuelve con el ajuste de categoría que ya hace ADMIN.

## La plantilla oficial
| Qué | Resultado |
| --- | --- |
| Personas cargadas | Ninguna, en ninguna de las dos hojas |
| Encabezado, títulos, firmas y certificación | Los mismos textos que la copia del repositorio |
| Logo | Los mismos bytes |
| `Hoja1` | Oculta, con sus 90 fórmulas |
| Tabla | Fila 10 de separación y **28 filas** con recuadro, 11 a 38. La copia del repositorio tenía ocho |
| Letra | Calibri 10 en la tabla |
| Rótulos `DELEG`, `SUB DELEG` y `TECN` | **No los trae** |
| Impresión | Apaisada, sin papel definido ni ajuste de escala. En blanco ya ocupa dos páginas, con las firmas en la segunda |
| Listas desplegables | Ninguna |

**Responsables.** Como no trae los rótulos, el sistema los escribe en las tres últimas filas de la tabla, en el orden que ya usaba: `DELEG`, `SUB DELEG` y `TECN`. Quedan 25 filas para deportistas. Desde el 26 se agregan.

**Copia sanitizada.** Se quitan el autor, los metadatos de Google Sheets, la descripción de la imagen y los dos correos institucionales de la celda D3. El repositorio es público y la copia anterior ya los omitía. El resto conserva sus bytes.

**Formatos que no servían.** El DNI de las filas 37 y 38 tenía formato de fecha y salía como `########`; en las filas 33 a 36 llevaba separador de miles. El sistema fija el formato de cada número y de cada fecha en todas las filas.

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
~/banfield-plantillas/2026/originales/     LBF_APM.xlsx     convertida por el responsable; no se modifica
~/banfield-plantillas/2026/sanitizadas/    apm-2026.xlsx    la genera la herramienta de limpieza
```

Para reemplazarla: comprobar que no tenga personas, tampoco en `Hoja1`; volver a ocultarla y guardar como `.xlsx`. **No usar «Inspeccionar documento» con todas sus opciones:** quitaría la hoja oculta con las 90 fórmulas.

La limpieza informa cantidades, tipos y ubicaciones, nunca valores, igual que con Nacional.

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

## Compatibilidad con lo ya construido
| Pieza | Estado |
| --- | --- |
| Motor | Compatible. Con 3, 4, 12 y 30 deportistas cambia la hoja visible y, si se agregan filas, el orden de cálculo y el área de impresión. Excel 16 abre los cuatro sin reparar |
| Gramática | C1b admite los dos elementos inofensivos que Excel agrega a una imagen al convertir (`hiddenFill` y `hiddenLine`) |
| Detección del mapa | C1b: `DetectorApm`. Comparte con Nacional la lectura de rótulos; las filas las reconoce por el recuadro |
| Validador | C1b admite APM y mide las columnas de nombres y de club con sus letras |
| Verificador | Se reutiliza, con las excepciones de APM desde C1a |
| Mensaje de «Inspeccionar documento» | C1b: con una hoja oculta agrega que no se la quite |
| Pantalla | C1b: misma pantalla que Nacional, con la carga y los campos de APM |

### Diferencias del mapa
| Dato | Nacional | APM |
| --- | --- | --- |
| Título | LISTA DE BUENA FE - INTERMEDIA | LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS |
| Evento | EVENTO Y FECHA REALIZACION | EVENTO Y FECHA |
| Institución | En el encabezado | En la columna CLUB, por deportista |
| Categoría de la lista y disciplina | En el encabezado | No existen |
| Licencia | Fórmula que copia el documento | LIC / SEG, vacía |
| Número, nacimiento y documento | Nº · F. NAC. · DNI | Nº DEP · FECHA NAC · NUM DNI |
| Función | Columna propia | En la columna de categoría, solo para los responsables |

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

| Caso | Problema | Qué hace el sistema |
| --- | --- | --- |
| Rama o divisional vacía | El código quedaría de dos letras | Ya resuelto: hoy impide exportar |
| «Femenino», «Masculino» | La primera letra daría F y M | Se aceptan como Damas y Varones |
| «Mixta» | No tiene letra | Impedir la exportación |
| «Iniciación», «Formativa», «Elite» | Comparten inicial con Intermedia, Federados y Escuela | Impedir la exportación y nombrar las cuatro admitidas |
| Mayúsculas, tildes, singular y plural | «transicion», «Dama», «Varón», «Federada» | Se aceptan como equivalentes |
| Varias palabras | «Damas Transición» en un solo campo | Impedir la exportación: no se adivina cuál es cuál |

La lista es cerrada. Tomar la primera letra de cualquier texto parece más simple, pero escribiría códigos equivocados sin que nadie lo note. El aviso aparece en la vista previa, junto al deportista, y el dato se corrige en sus datos deportivos de la temporada. Solo afecta a APM.

**Edades de la hoja oculta.** Trae otra tabla, con Prejuveniles y años que corresponden a 2021. No se usa.

## Qué se conserva y qué cambia
| Parte | Tratamiento |
| --- | --- |
| 90 fórmulas | Están todas en `Hoja1`: 30 en C4:C33, 11 en D4:D14 y 49 en E4:E52. Son series que se cuentan a sí mismas y no miran la hoja visible. No se tocan |
| Hoja oculta | Queda idéntica byte a byte y oculta. El sistema no usa sus edades ni sus años. Al cargar la plantilla se avisa que existe |
| Imágenes | El logo no se mueve: está arriba de la tabla. Los mismos bytes |
| Hoja activa | Ya abre en la visible: no hace falta la excepción de Nacional |
| Textos, estilos, combinaciones, anchos | Iguales |
| Filas agregadas | Copian una interior |
| Categoría | La abreviatura entra en una línea: se eliminan el ajuste de texto y las filas más altas que hoy agrega el generador |

### Impresión
Papel, márgenes y escala quedan como en la plantilla. Con más de una página se repiten los títulos, y el corte cae antes de los responsables: la última página los lleva junto con las firmas y la certificación. Un nombre que no entra en su columna ocupa los renglones que necesite.

Medido con Excel 16 sobre las muestras de C1a:

| Deportistas | Páginas | Última página |
| --- | --- | --- |
| 3, 10 y 12 | 2 | Responsables, firmas y certificación |
| 30 | 2 | Los últimos deportistas, responsables, firmas y certificación |
| 30, todos con nombres de dos o tres renglones | 3 | Igual que la anterior |
| 80, uno de cada cinco con nombre largo | 5 | Igual que la anterior |

- **Papel.** La plantilla no declara uno, así que los cortes se calculan para que sirvan en A4 y en Carta.
- **Nombres.** Conservan su letra. Cada renglón reserva 14 puntos, porque al imprimir ocupa algo más que en pantalla, y la fila entera se centra.
- **Club.** Se achica hasta unos 8 puntos si así entra en un renglón, como «Banfield San Pedro»; si no, se parte. Un nombre más largo agranda todas las filas y suma páginas.
- **Título «Comité de carreras».** Sale recortado, igual que en la plantilla oficial.
- **Escala.** El responsable aprobó la oficial, con las páginas que hagan falta (27/12/2026). Se descartó ajustar la lista a una sola hoja: obligaba a imprimir cerca del 86 % del tamaño, y del 75 % con varios nombres largos.

## Carga desde ADMIN (C1b)
El recorrido es el de Nacional: cargar, revisar, probar, activar y retirar. Cada escuela, temporada y tipo tiene sus propias revisiones y su propia vigente. Una APM vigente reemplaza a la copia del sistema; retirarla sin reemplazo impide listas nuevas, también en 2026.

### Qué se reconoce
| Parte | Regla |
| --- | --- |
| Hoja de carga | La única visible titulada «LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS» |
| Tabla | Las filas con recuadro en todas sus celdas que siguen a los títulos, hasta una fila más abajo |
| Responsables | Las tres últimas filas: `DELEG`, `SUB DELEG` y `TECN`. Los rótulos pueden venir escritos, en ese orden, o no |
| Orden | La columna sin rótulo a la izquierda de las demás. Puede venir numerada desde el 1 |
| Capacidad | Cualquiera desde tres deportistas. Si hay más, se agregan filas |

### Qué se rechaza
| Motivo | Por qué |
| --- | --- |
| Es la plantilla del otro tipo (`OTRO_TIPO`) | No hay nada que corregir: la pantalla dice qué tipo elegir y no muestra otros motivos |
| APM con el título incompleto | El tipo se reconoce por las columnas, no por el título, que nombra a Intermedia en los dos. El mensaje pide corregir el título |
| Archivo al que además le faltan las columnas que distinguen el tipo | No se sugiere ningún tipo. Se informa la columna que falta o el título que se espera |
| Tabla cortada, o una fila con el recuadro incompleto | Quedaría más corta sin que nadie lo note |
| Otro ancho u otra letra en nombres o club | Los renglones de un nombre largo se calculan con esas medidas. El mensaje pide volver a los de la oficial; si la LBF cambió el modelo, hay que medirlo de nuevo |
| Saltos de página, títulos repetidos o ajuste a una cantidad de páginas | El sistema calcula los cortes para cada lista, con la escala oficial |
| La lista no entra a lo ancho | Saldría repartida en dos hojas |
| Datos de personas, en cualquier hoja | Igual que en Nacional |

### Qué se avisa
No impide cargar: lo decide una persona, que lo vuelve a leer antes de activar.

- **Hay una hoja oculta.** No hay que borrarla; sí mostrarla, comprobar que no tenga datos y volver a ocultarla.
- **Falta la hoja oculta con fórmulas o el logo.** La oficial de 2026 los trae.

### Comprobaciones
- Con la oficial cargada por ADMIN, la lista es idéntica byte a byte a la de la copia del sistema.
- La plantilla guardada por Excel 16 y la convertida desde `.xls` se admiten. Si conserva el autor o la carpeta, se rechaza y se explica cómo quitarlos sin perder la hoja oculta.
- 2500 variantes alteradas de la oficial: toda la que se admite se puede completar con 1, 12, 25, 26 y 45 deportistas. La excepción fue una que declara mal su cantidad de combinaciones, algo que Excel no escribe: no se entrega el archivo y se informa.
- 2500 variantes de Nacional: mismo resultado, mismos mensajes y misma prueba que antes de C1b. Cambió a propósito el texto de los rechazos por ancho o letra, que ahora dicen qué hacer.

## Deuda técnica
Observaciones menores de legibilidad de las revisiones de C1a y C1b. No cambian el resultado. Se corrigen cuando se toque ese código, sin un PR propio (decisión del responsable, 27/12/2026).

| Dónde | Qué mejorar |
| --- | --- |
| `Impresion.lateral` | Un valor nulo hace de selector entre dos modos. Convendría nombrarlos |
| `ListaApm`, fila `SUB DELEG` | Se ubica como «delegado + 1», sin un nombre que lo explique. La pantalla repite la cuenta |
| `ListaNacional.aplicar` y `altos` | Son del motor común y también los usa APM: deberían estar fuera de Nacional |
| Javadoc de `ListaApm` | «Todos juntos» no dice que se refiere a una sola lista por competencia |
| Enumeración `Letra` | El nombre es ambiguo y el factor 10/12 está poco explicado |
| `DetectorApm.filas`, mapa (C1b) | La columna `CATEGORIA` se pasa dos veces, como función y como categoría. Es a propósito, porque APM escribe las dos en la misma, pero no lo dice |
| `DetectorApm.filas`, delegado (C1b) | Su fila es `ultima - 2`, sin nombre ni relación con `RESPONSABLES`: el orden de los responsables queda escrito dos veces |
| `DetectorApm.conRecuadroIncompleto` (C1b) | Mezcla `\|\|` y `&&` sin paréntesis |
| `DetectorApm.filas` (C1b) | Un solo método ubica la tabla, valida y arma el mapa |

Límites conocidos, sin corregir:
- Una plantilla sin las columnas que distinguen el tipo, cargada en el otro, puede recibir el pedido de poner el título de ese otro tipo. No se admite, pero orienta mal (E12 en `07-u11-cierre-transversal.md`).
- Las filas del principio o del final de la tabla que no tienen ninguna línea propia no se distinguen del espacio que la rodea: la plantilla se admite con menos filas, y se ve en los campos detectados y en la prueba.
- «Categoría del encabezado» se puede completar en una lista APM, que no tiene ese dato: se guarda y no se escribe en el Excel.
- Un nombre con más de 20 caracteres chinos, japoneses, coreanos o emojis seguidos puede no agrandar su fila.
- El control de rama y divisional desconocidas se prueba con PostgreSQL, sin una prueba unitaria propia.

## Unidades propuestas
| Unidad | Alcance | Riesgo previsto |
| --- | --- | --- |
| C1a | Limpieza y copia versionada nueva; mapa de APM; abreviaturas y su control en la vista previa; generación con motor y verificador; retiro del generador anterior. Muestras de 3, 10, 12 y 30, con nombres largos, para revisar en Excel | Contrato del archivo y un motivo nuevo que impide exportar |
| C1b | Validación y carga de plantillas APM desde ADMIN; pantalla, demo y E2E | Seguridad: amplía lo que se admite |

Cada una con RED y GREEN, verificación independiente, RDD, Excel 16 y revisión visual. La copia versionada nueva cambia la revisión de las vistas previas de APM; las versiones confirmadas conservan su archivo.
