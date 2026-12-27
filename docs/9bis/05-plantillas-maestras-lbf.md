# U10-BIS · Plantillas maestras de la lista de buena fe

**Estado (27/12/2026):** alternativa C y plan aprobados, U10 integrada. El motor (A1), Nacional con su verificador (A2), la validación de plantillas (B1), su almacenamiento y API (B2), el uso de la vigente al generar (B3) y la pantalla (B4) están integrados, con la bandera apagada. APM usa el mismo motor sobre su plantilla oficial (C1a, integrada) y sus plantillas se cargan desde la misma pantalla (C1b, a la espera de aprobación): `06-apm-c1-diseno.md`. Unidades y bitácora en `odd/tasks/u10bis-plantillas-maestras.md`.

## Resultado buscado

El archivo exportado es la plantilla oficial con los datos escritos en sus celdas, como si un administrador la hubiera completado a mano. Todo lo que no es dato variable queda igual al original.

## Diseño funcional

### Quién y dónde
Solo ADMIN, desde Competencias → «Plantillas de listas de buena fe». Hay una plantilla vigente por temporada y tipo (APM o Nacional).

### Recorrido
1. **Cargar** el XLSX original para una temporada y un tipo. El sistema lo valida antes de guardarlo.
2. **Revisar** lo detectado: hoja, celdas de encabezado, filas de deportistas, columnas y responsables.
3. **Probar:** descargar una lista completada con datos sintéticos, con más deportistas que filas trae la plantilla.
4. **Activar** con confirmación explícita. Sin prueba previa de esa misma revisión no se puede activar.

Cada carga crea una revisión nueva. Ninguna se modifica ni se borra; una revisión anterior se puede volver a activar.

### Pantalla
`/admin/competencias/plantillas?temporada=…&tipo=NACIONAL|APM`. Se llega desde Competencias y desde una lista a la que le falta la plantilla.

| Parte | Qué hace |
| --- | --- |
| Plantilla vigente | Estado, revisión, temporada, tipo y fecha de activación. Dice si se usa la copia del sistema o si no hay ninguna. Desde ahí se retira |
| Cargar una plantilla | Igual para los dos tipos. En APM recuerda conservar la hoja oculta |
| Resultado | Un solo lugar, arriba de todo, dice cómo terminó la última acción. Un rechazo explica cada grupo de motivos y cómo corregirlo |
| Revisiones | Estado, advertencias, prueba, original y activación. Se destaca solo el paso que sigue. Los campos detectados se despliegan |
| Activaciones y retiros | Línea de tiempo, del último cambio al primero |

**Celdas.** Las advertencias y los rechazos dicen primero qué pasa y qué hacer. Las celdas están en un desplegable, para quien tiene el Excel abierto.

- **Activar** pide confirmar que se comprobó la prueba en Excel y dice qué reemplaza. El reemplazo es un solo paso: la temporada nunca queda sin plantilla.
- **Retirar** pide aceptar que no se van a poder generar listas. Si hay otra revisión probada, ofrece activarla en su lugar.
- **Errores.** Cada código tiene un texto propio. Del servidor solo se muestran los motivos de un rechazo y las advertencias, porque dicen qué corregir y dónde, y nunca citan el contenido.
- **Respuesta que no llega.** La pantalla lo dice y vuelve a leer el estado. Repetir una carga es seguro: el mismo archivo no se duplica.
- **Mientras algo se guarda o se descarga** no se puede cambiar de temporada ni de tipo desde la pantalla. Sí se puede salir de ella, con «Atrás» del navegador, con el menú o con otro enlace. La operación sigue, pero su resultado no llega a verse: al volver, la pantalla muestra el estado real.
- **Diálogos.** Confirman el estado que mostraban al abrirse. Si cambió, no se hace nada y se pide revisar.
- **Bandera apagada.** El acceso se ve y la pantalla informa que la gestión está deshabilitada.

### Qué pasa con las listas
| Situación | Comportamiento |
| --- | --- |
| Se activa otra plantilla | La vista previa pide actualizarse antes de confirmar (la revisión ya incluye la huella de la plantilla) |
| Versión ya confirmada | No cambia: conserva su propio archivo y la huella de la plantilla usada |
| Temporada sin plantilla vigente | No se exporta y se informa el faltante. 2026 conserva la copia actual hasta activar una |
| Se retira la vigente sin activar otra | No se exporta para esa escuela, temporada y tipo, tampoco en 2026: no se vuelve a la copia en silencio. Las versiones confirmadas se siguen descargando. Confirmado por el responsable |
| La plantilla vigente no se puede leer o completar | No se exporta y se informa el motivo. Nunca se usa otra en su lugar |

### Reglas que no cambian
Nacional usa siempre la hoja Intermedia, con todos juntos. El orden va de Mayor a Promocional. Siguen iguales los datos obligatorios, los ajustes de categoría, los responsables y las confirmaciones.

### Excepciones aprobadas para Nacional
| Celda | Motivo | Tratamiento |
| --- | --- | --- |
| Nacimiento (F), también la del delegado | La plantilla muestra mes/día/año, y la del delegado no tiene formato de fecha | `dd/mm/aaaa`, reducido hasta entrar |
| Orden (A) | Desde el 10 se ve `#` | Reducido hasta entrar |
| Licencia (B13 y B20) | El modelo no trae la fórmula en esas dos filas | Se agrega la misma de las filas vecinas; las demás no se tocan |
| Nombres largos (E) | Un nombre que no entra en la columna se corta | Se parte en líneas y su fila crece, 15 puntos por línea. Letra 12, sin reducir. Las demás filas no cambian |
| Impresión de Intermedia | El modelo ocupa dos páginas de ancho | Una página de ancho y las necesarias de alto. Papel, orientación y márgenes superior e inferior no cambian |
| Márgenes laterales | Con 0,79" la letra impresa queda en 7 puntos | 0,25" (6,4 mm): unos 8,3 puntos. Con menos, la letra casi no crece y muchas impresoras no llegan |
| Encabezados de columna | Solo están en la primera página | La fila 12 se repite arriba de cada página |
| Cortes de página | Excel corta donde se acaba el papel y puede dejar sola la certificación | La última página lleva firmas y certificación junto con los responsables y al menos tres deportistas |
| Orden en filas altas (A) | Queda abajo mientras el resto va centrado | Centrado en el alto, solo en esas filas |
| Hoja activa | El modelo abre en Federados | El libro abre en Intermedia; las demás hojas quedan intactas |

Cualquier otra excepción futura requiere aprobación.

### APM
La generación es C1a y la carga de plantillas desde ADMIN, C1b. Reglas propias en `06-apm-c1-diseno.md`.

- **Plantilla.** La oficial, convertida a `.xlsx` por el responsable. APM acepta XLSX. El original no se modifica.
- **Categoría.** Se escribe la abreviatura interna de Banfield: las iniciales de categoría, rama y divisional. Es una convención del club y no necesita un instructivo oficial.

| Abreviatura | Significado |
| --- | --- |
| CDT | Cuarta Damas Transición |
| CVT | Cuarta Varones Transición |
| SDT | Sexta Damas Transición |

- **Definido en C1.** Matriz completa y decisiones definitivas: `06-apm-c1-diseno.md`.
- **Nacional** usa siempre el texto completo.

## Diseño técnico

### Generación
```text
vista previa → plantilla vigente → motor (escribe) → verificador (POI, solo lee) → bytes
```

- **Qué plantilla.** `SelectorPlantilla` elige la vigente de la escuela, la temporada y el tipo de la competencia. Con la bandera apagada usa solo la copia de 2026, sin consultar las tablas de plantillas.
- **Una sola foto.** La vista previa, su revisión y la plantilla se leen en la misma transacción. Una activación simultánea nunca deja una versión con una plantilla distinta de la que registra: al confirmar se vuelve a comparar la revisión.
- **Integridad.** Antes de escribir se comprueban el tamaño y el SHA-256 del archivo guardado.
- **Dónde va cada dato.** Lo dice el mapa de la plantilla, también el orden del técnico y el delegado.

- **Motor.** Lee el XLSX como ZIP y edita solo el XML de la hoja destino. Las demás partes se copian con sus bytes originales. La hoja se procesa con el lector XML del JDK: conserva el significado de todo lo no autorizado, no necesariamente cada byte.
- **Textos.** Se escriben dentro de la celda (`inlineStr`), sin tocar la tabla compartida y nunca como fórmula.
- **Estilos.** Solo las excepciones agregan estilos, al final de `styles.xml`. Los existentes no cambian.
- **Hoja activa.** En Nacional cambian la hoja activa en `workbook.xml` y la marca de selección de Intermedia. No se modifica el XML de Federados ni del instructivo.
- **Alto de los nombres largos.** Excel no recalcula el alto al abrir, así que se escribe. `LineasDeTexto` cuenta las líneas con los anchos de Arial 12 y prefiere que sobre una: en 2400 nombres medidos con Excel 16 no faltó ninguna y sobró una en el 3 %. Vale para el ancho y las letras de esta plantilla, la de los nombres y la de base del libro; una plantilla con otras se rechaza al cargarla y obliga a medir de nuevo.
- **Cortes de página.** `MedidasHoja` toma de cada plantilla los altos, el área de impresión, el papel, la orientación y los márgenes, y calcula cuánto entra; `Paginas` suma las filas y corta antes. En la de 2026 son 1150 puntos de hoja, y Excel 16 admite cerca de 1200. Se admiten A4, A3, A5, carta y oficio; con otro papel, o si el encabezado o el pie no entran en una página, la plantilla se rechaza al cargarla. Entran 48 deportistas con nombres de una línea en una página. Solo se escriben cortes cuando hace falta más de una. Una plantilla que ya traiga cortes o títulos propios se rechaza hasta revisarla.
- **Filas nuevas.** Se insertan antes de la última fila del bloque y copian una fila interior: alto, estilos y fórmulas relativas. Lo que sigue se desplaza: filas, combinaciones, fórmulas (también las compartidas), anclajes de imágenes y área de impresión.
- **Fórmulas.** Conservan su texto. Se guarda además su resultado, porque Excel no calcula en Vista protegida.
- **Verificador.** `VerificadorLista` abre el resultado con Apache POI y lo compara con la plantilla, sin usar el código que lo escribió. Corre en cada generación de Nacional. Si hay una diferencia no declarada, o un dato no se lee igual, no se entrega ni se guarda el archivo. El motivo nombra la parte o la celda, nunca su contenido.

#### Qué comprueba el verificador
| Qué | Regla |
| --- | --- |
| Partes del archivo | Son las mismas. Imágenes, textos compartidos, instructivo y Federados quedan iguales |
| Datos | Cada uno se lee con POI igual al declarado, con su tipo: texto, número o fecha |
| Resto de las celdas | Mismo contenido y estilo que en la plantilla. Una fila o celda de más, repetida, de menos o fuera de orden se rechaza |
| Fórmulas | Las de la plantilla, corridas si hubo filas nuevas. El resultado guardado es el que da recalcular |
| Estilos | Los estilos y formatos originales no cambian ni se redefinen. Una celda reducida, partida en líneas o centrada en el alto conserva fuente, bordes, relleno y alineación |
| Estructura | Altos, anchos, combinaciones, imágenes, saltos, márgenes, encabezado, pie y nombres definidos. Cambian solo los altos, márgenes laterales, cortes y títulos de impresión declarados, y con el valor exacto |
| Al abrir | La hoja de carga es la activa y la única marcada |

No compara datos auxiliares que Excel recalcula solo: la dimensión de la hoja, los contadores de estilos y el atributo `spans` de las filas.

#### Límites del motor
Clases `PaqueteXlsx`, `FormulaXlsx` y `HojaXlsx`. Escribir en celdas no pisa fórmulas ni celdas ocultas por una combinación. Agregar filas exige más: si el libro tiene algo que depende de las filas y el motor no sabe correr, se niega y lo nombra.

| Se corre | Impide agregar filas |
| --- | --- |
| Filas, estilos, fórmulas simples y compartidas | Fórmulas de matriz, de otro libro o que abarcan varias hojas |
| Combinaciones, imágenes, saltos de página | Formato condicional, validaciones, tablas, filtros, hipervínculos y comentarios |
| Área y títulos de impresión, nombres definidos, orden de cálculo | Gráficos, tablas dinámicas u otra hoja con fórmulas que dependen de esta |

Si una plantilla oficial necesita algo de la segunda columna, se agrega con sus pruebas.

`ListaNacional` declara qué celdas cambian y el motor las escribe. `ListaApm` hace lo mismo con APM desde C1a; el generador anterior se retiró.

### Mapa de la plantilla
El mapa dice dónde va cada dato. Se obtiene por los rótulos («FECHA DE EMISION», «APELLIDO Y NOMBRE», «TECNICO/A»…) y no por posiciones fijas. Se guarda con cada revisión.

| Resultado | Ejemplo | Acción |
| --- | --- | --- |
| Compatible | Rótulos y columnas conocidos, aunque estén corridos | ADMIN revisa, prueba y activa. Sin código |
| No compatible | Falta una columna, hay una obligatoria desconocida o un rótulo repetido | Se rechaza con el motivo. Requiere una unidad de desarrollo |

Reglas de detección (`DetectorMapa`, con `DetectorNacional` y `DetectorApm`). Las de la hoja de carga, la tabla y la letra son las de Nacional:

- Los rótulos se comparan sin mayúsculas, tildes ni signos: «F. NAC.» y «f nac» son iguales.
- La hoja de carga es la única visible titulada «LISTA DE BUENA FE - INTERMEDIA». Su nombre puede cambiar.
- El dato del encabezado va a la derecha de su rótulo. Debajo del primero, en esa columna, un texto desconocido se toma como un dato nuevo y se rechaza.
- La tabla empieza bajo la fila de «APELLIDO Y NOMBRE» y termina en el técnico y el delegado, en cualquier orden y sin número. Trae al menos tres filas numeradas desde el 1.
- La columna de nombres conserva el ancho y la letra con que se midieron los nombres largos, el libro conserva su letra de base, y la fecha de emisión tiene formato de fecha.
- El dato del encabezado empieza justo donde termina su rótulo y todos comparten columna. Si no, se rechaza: iría encima del rótulo.
- Un archivo del otro tipo se rechaza con ese único motivo.

El límite es deliberado: ADMIN no edita el mapa a mano, porque un error escribiría datos en la columna equivocada.

### Persistencia (V46)
| Tabla | Contenido | Permisos |
| --- | --- | --- |
| `lista_plantilla` | Escuela, temporada, tipo, revisión, tamaño, SHA-256, objeto privado, mapa, avisos, autor y fecha | Solo insertar y leer |
| `lista_plantilla_evento` | PROBADA, ACTIVADA o RETIRADA, con autor y fecha. Activar y retirar llevan un número de orden, `vigencia` | Solo insertar y leer |

- La vigente es la del último evento de activación o retiro.
- **Concurrencia.** Cargar, activar y retirar bloquean la fila de la temporada, con espera acotada. La versión que ADMIN observó es la última `vigencia`: si cambió, no se activa ni se retira nada.
- **La base repite las reglas.** Los triggers exigen un autor ADMIN activo de la misma escuela, revisiones y vigencias consecutivas, una prueba antes de activar y que solo se retire la vigente.
- Cargar el mismo archivo dos veces devuelve la misma revisión.
- El archivo se sube antes de registrarlo. Si el registro falla, queda un objeto sin referencia, que nunca es una plantilla.
- **Aislamiento.** La clave es escuela + temporada + tipo, con claves foráneas compuestas. Toda consulta filtra por la escuela de la sesión, nunca por un dato del cliente, y el objeto privado se resuelve solo desde el registro. Una plantilla de otra escuela responde `404`. No se agregan funciones multiclub.
- `lista_version` no cambia: ya guarda la huella de la plantilla.

### API nueva (solo ADMIN)
Base: `/api/admin/lista-buena-fe/plantillas`

| Operación | Ruta |
| --- | --- |
| Listar por temporada | `GET ?temporadaId=` |
| Cargar | `POST` (multipart) |
| Descargar el original | `GET /{id}/original` |
| Generar la prueba | `POST /{id}/prueba` |
| Activar o retirar | `POST /{id}/activacion`, `POST /{id}/retiro` |

El listado trae, por cada tipo de competencia:

| Campo | Qué dice |
| --- | --- |
| `version` | La que se envía como `versionEsperada` |
| `enUso` | Con qué salen hoy las listas: `CARGADA`, `SISTEMA` (la copia de 2026, mientras no hubo una activación) o `NINGUNA` |
| `revisiones` | De la más nueva a la más vieja, con su mapa y sus avisos |
| `historial` | Activaciones y retiros, del último al primero. El autor queda en la auditoría |

La carga lleva exactamente tres partes: `archivo`, `temporadaId` y `tipo`. Activar y retirar reciben `versionEsperada`, que es la `version` del listado.

| Respuesta | Cuándo |
| --- | --- |
| `201` / `200` | Revisión nueva / el mismo archivo ya estaba cargado |
| `404 TEMPORADA_NO_ENCONTRADA`, `404 PLANTILLA_NO_ENCONTRADA` | No existe o es de otra escuela |
| `409 PLANTILLA_SIN_PRUEBA` | Se intenta activar sin haber descargado la prueba |
| `409 PLANTILLA_NO_VIGENTE` | Se intenta retirar una que no es la vigente |
| `409 PLANTILLA_NO_COMPATIBLE` | El sistema cambió y ya no puede completar esa revisión |
| `409 PLANTILLA_DANIADA` | El archivo guardado no coincide con el que se cargó |
| `409 EDICION_DESACTUALIZADA` | Otra persona activó o retiró una plantilla mientras tanto |
| `413 ARCHIVO_DEMASIADO_GRANDE` | Supera 5.000.000 de bytes |
| `422 PLANTILLA_RECHAZADA` | No pasa la validación; `detalles` lleva cada motivo |
| `422 ARCHIVO_PELIGROSO` | Lo detectó el antivirus |
| `429 CARGA_OCUPADA` | Sin lugar para recibir o procesar otro archivo |
| `503` | Bandera apagada, antivirus o almacenamiento no disponibles |

Se audita cada operación sin guardar contenido.

#### Al generar una lista
Las rutas de la lista no cambian. Con la bandera encendida, el borrador y la confirmación agregan estas respuestas, y no guardan ni auditan nada:

| Respuesta | Cuándo |
| --- | --- |
| `409 LISTA_INCOMPLETA` | No hay plantilla vigente. La vista previa lo informa como faltante `PLANTILLA` |
| `409 PLANTILLA_NO_COMPATIBLE` | El sistema no puede completar la vigente |
| `409 PLANTILLA_DANIADA` | Su archivo no coincide con el que se cargó. Hay que activar otra |
| `503 ALMACEN_NO_DISPONIBLE` | Su archivo no se puede leer |

La auditoría del borrador y de la confirmación agrega el id y la revisión de la plantilla. Las versiones confirmadas se descargan sin consultar ninguna plantilla.

### Activación
1. Aplicar V46 y `backend/ops/postgresql/autorizar-runtime-u10bis.sql`, después de `autorizar-runtime-f7.sql`.
2. Tener encendida la carga documental, que aporta el antivirus, y el tipo XLSX admitido en el bucket privado.
3. Definir `LISTA_PLANTILLAS_HABILITADAS=true` y reiniciar el backend.

Al encenderla, 2026 sigue con la copia del sistema hasta la primera activación. Para volver atrás alcanza con apagar la bandera: las listas vuelven a la copia de 2026 y las demás temporadas dejan de exportar.

### Validación al cargar
`ValidadorPlantilla` revisa el archivo sin modificarlo ni guardarlo, en tres pasos: el paquete (`InspectorPaquete`), las celdas (`InspectorCeldas`) y un ensayo que completa la plantilla con datos sintéticos y la pasa por el mismo verificador que una lista real. Devuelve el mapa, los **rechazos** y los **avisos**.

Se rechaza antes de guardar:

- **Tamaño y ZIP:** más de 5 MB, demasiadas partes, expansión excesiva, nombres repetidos o rutas inválidas. También comentarios o datos agregados al comprimir. Los datos que el ZIP repite (nombre, método, tamaños y CRC, junto a cada parte y en el directorio final) tienen que coincidir: Excel lee una copia y otros programas la otra. Tampoco se admite un segundo directorio de 64 bits.
- **Contenido activo:** macros, controles, objetos incrustados, conexiones, vínculos externos, fórmulas externas o cifrado.
- **XML:** DTD o entidades externas.
- **Antivirus:** se reutiliza ClamAV, antes de la validación y dentro del mismo cupo que la carga documental. Si no responde, no se acepta la carga.
- **Datos personales:** celdas variables con contenido en cualquier hoja (también ocultas), textos huérfanos que ya no usa ninguna celda, comentarios y autor del documento. Los mensajes nombran la celda, nunca su valor.

Vaciar una lista usada no alcanza: en la prueba de viabilidad los textos borrados seguían dentro del archivo.

#### Qué se comprueba
| Grupo | Se rechaza |
| --- | --- |
| Archivo | Más de 5 MB, 4 MB sin contar imágenes, 150.000 etiquetas, 100.000 caracteres en celdas, textos de 4.000, fórmulas de 200, 20 hojas o, por hoja, 500 combinaciones y 200 anchos de columna; dañado, con contraseña, `.xls`, con algo agregado después del final |
| Contenido | Lista cerrada de partes, elementos, atributos, valores y funciones (`gramatica-xlsx.txt`). Macros, vínculos, objetos, controles, conexiones, gráficos, comentarios, cuadros de texto, validaciones, formato condicional y nombres definidos propios quedan fuera |
| Datos personales | Celdas que se completan con contenido, en todas las hojas con la tabla; documento guardado como resultado de una licencia; textos y números con forma de documento, teléfono, correo o carpeta; autor y propiedades; carpeta del usuario; metadatos de imágenes |
| Contenido oculto | Textos sin celda, partes sueltas, atributos y elementos que Excel ignora, filas, columnas y combinaciones que tapan contenido, hojas que Excel no permite mostrar, comentarios de XML y bytes después del final de una imagen |
| Estructura | Lo que impide ubicar o completar cada dato, un área de impresión que deja afuera algo obligatorio, un papel desconocido, un encabezado o un pie que no entran en una página, y los títulos o saltos de página propios: el sistema agrega los suyos |

**Área de impresión.** Excel no avisa de lo que queda fuera de ella: la lista saldría incompleta sin que nadie lo note.

| Área de Intermedia | Resultado |
| --- | --- |
| Ninguna, o por columnas o filas enteras que cubren todo | Se admite |
| Deja afuera el título, el encabezado, los títulos de las columnas, un deportista, un responsable, una columna de la tabla, las firmas, la certificación médica u otro texto oficial | Se rechaza, se nombra lo que falta y se dice cómo corregirlo. De las firmas y la certificación se dice también la celda, y de los demás textos oficiales cuando es lo único que falta |
| Más de una, o la que señala otra hoja | Se rechaza: cada una se imprime en hojas separadas, y la otra no dice nada de Intermedia |
| Deja afuera una anotación que nombra una firma, un certificado, un médico, una póliza, una secretaría o un presidente | Se rechaza igual: el sistema no distingue la nota de la firma o la certificación. Se borra la nota o se amplía el área |
| Deja afuera otro contenido, como una anotación al costado o parte de una imagen | Se avisa: lo decide ADMIN |

Las firmas y la certificación se reconocen por sus palabras, también si las escribe una fórmula. Un signo suelto, como un guion, no cuenta como texto oficial. También es obligatorio todo texto de las plantillas aprobadas y el pie: lo que sigue a la tabla con hasta tres filas en blanco de por medio, aunque sea nuevo.

Al agregar filas, el área crece con la tabla.

**Avisos.** Un programa no distingue un nombre de un texto de la asociación. Todo texto, número, fórmula o resultado guardado, imagen, encabezado de página y nombre de hoja, estilo, fuente, formato o tema que no esté en las plantillas aprobadas ni sea propio de Excel (`nombres-de-excel.txt`) se informa para que ADMIN lo mire. También se avisa de una hoja oculta y del nombre de la impresora. Un aviso no impide cargar: la pantalla los muestra antes de activar. Cada uno lleva `motivo`, `mensaje`, que explica qué comprobar, y `detalle`, con la hoja y las celdas; puede ser nulo.

**Remedio comprobado con Excel 16.** Al guardar, Excel anota la carpeta del usuario y su nombre. «Inspeccionar documento» quita ambos, los comentarios y el autor, y el mensaje lo indica. No quita los datos de la impresora: por eso son un aviso y no un rechazo.

**La gramática.** Excel y las bibliotecas ignoran en silencio lo que no conocen, y ahí un dato pasa inadvertido. Por eso cada elemento declara quién lo contiene, si se repite, sus atributos y la forma de cada valor. Si una plantilla legítima trae algo que falta, se rechaza y se agrega un renglón a la lista.

**Fuera de esta validación.** No se lee lo que muestra una imagen.

### Dónde viven los originales
Solo en el almacenamiento privado. **El repositorio es público:** no se versionan originales, ni siquiera en pruebas. Las pruebas usan libros sintéticos y las copias sanitizadas existentes.

## Unidad pendiente: restaurar archivos perdidos (R1)
**Obligatoria antes de producción. Documentada, sin implementar: requiere autorización.**

Las plantillas y las listas confirmadas guardan en la base la huella de su archivo, y el archivo en el almacenamiento privado. Si el archivo se pierde o se altera, el sistema no lo entrega, pero tampoco ofrece cómo reponerlo: volver a cargar la misma plantilla devuelve la revisión existente.

### Requisitos
| Tema | Regla |
| --- | --- |
| Contenido | Solo se acepta un archivo cuyo tamaño y SHA-256 coincidan con los registrados. Pasa antes por el antivirus y, ya guardado, se vuelve a leer y a comparar |
| Historial | Ninguna revisión, versión ni evento cambia. La restauración es un registro nuevo que solo se agrega |
| Quién | Solo ADMIN, con CSRF y la bandera de plantillas encendida |
| Auditoría | Actor, fecha, recurso, revisión o versión y resultado, también si se rechaza. Nunca el nombre del archivo ni su contenido |
| Aislamiento | La escuela sale de la sesión. Un recurso ajeno responde el mismo `404` que uno inexistente |
| Concurrencia | Dos restauraciones simultáneas dejan una sola vigente. Si el archivo guardado está sano, no se reemplaza |

### Propuesta a confirmar al iniciarla
- **Dónde queda el archivo.** En un objeto nuevo, referido por una tabla que solo admite agregar. La lectura usa la última restauración y, si no hay, el objeto original. Reescribir el objeto original no sirve: el almacenamiento no admite pisar uno que existe, así que un archivo alterado seguiría sin arreglo.
- **Alcance.** Plantillas y listas confirmadas, que comparten el almacenamiento. Los documentos de deportistas y tutores quedan afuera: tienen su propio circuito.
- **Diagnóstico.** Distinguir archivo alterado de almacenamiento sin respuesta, para no pedir una restauración por un corte momentáneo.
- **Pruebas.** Huella distinta, archivo sano, dos escuelas, dos restauraciones a la vez, falla del almacenamiento y falla de la auditoría.

Mientras tanto, la única salida es restaurar el objeto desde un respaldo del almacenamiento.

## Riesgos

| Riesgo | Mitigación |
| --- | --- |
| Error propio al mover filas o fórmulas | Verificador independiente en cada generación, pruebas con 1, capacidad, +1 y 30, y apertura en Excel real |
| Plantilla con datos personales | Rechazo previo al guardado y ningún valor en mensajes, registros o auditoría |
| Archivo malicioso | Lista cerrada de contenidos, límites y antivirus obligatorio |
| Acceso cruzado entre escuelas | Aislamiento en consultas y claves, con pruebas de dos escuelas en cada operación |
| Detección equivocada de una columna | Rechazo ante ambigüedad, revisión de ADMIN y prueba obligatoria |
| Reglas de categoría distintas en 2027 | La plantilla no cambia reglas: si el instructivo nuevo las modifica, es otra unidad |
| Pérdida del historial | Sin actualizar ni borrar; las versiones guardan su propio archivo |
| Pérdida de un archivo guardado | No se entrega nada que no coincida con su huella. Reponerlo es R1, antes de producción |
| Almacenamiento privado no habilitado | Igual que hoy: responde `503`. Falta admitir XLSX en el bucket |

## Pendientes externos
1. Plantilla APM: recibida en XLSX el 27/12/2026. La copia sanitizada se usa desde C1a.
2. Modelo Nacional: el responsable confirmó una plantilla nueva sin participantes y con E13 vacía. Validada y sin metadatos en la carpeta privada, es equivalente a la copia sanitizada del repositorio, que se sigue usando.
