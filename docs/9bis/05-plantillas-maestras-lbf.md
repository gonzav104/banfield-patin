# U10-BIS · Plantillas maestras de la lista de buena fe

**Estado (24/12/2026):** alternativa C y plan aprobados, U10 integrada. El motor (A1) está integrado. Nacional ya se genera con él y con el verificador (A2, en revisión); APM sigue con el generador anterior. Unidades y bitácora en `odd/tasks/u10bis-plantillas-maestras.md`.

## Resultado buscado

El archivo exportado es la plantilla oficial con los datos escritos en sus celdas, como si un administrador la hubiera completado a mano. Todo lo que no es dato variable queda igual al original.

## Diseño funcional

### Quién y dónde
Solo ADMIN, desde Competencias → «Plantillas de listas». Hay una plantilla vigente por temporada y tipo (APM o Nacional).

### Recorrido
1. **Cargar** el XLSX original para una temporada y un tipo. El sistema lo valida antes de guardarlo.
2. **Revisar** lo detectado: hoja, celdas de encabezado, filas de deportistas, columnas y responsables.
3. **Probar:** descargar una lista completada con datos sintéticos, con más deportistas que filas trae la plantilla.
4. **Activar** con confirmación explícita. Sin prueba previa de esa misma revisión no se puede activar.

Cada carga crea una revisión nueva. Ninguna se modifica ni se borra; una revisión anterior se puede volver a activar.

### Qué pasa con las listas
| Situación | Comportamiento |
| --- | --- |
| Se activa otra plantilla | La vista previa pide actualizarse antes de confirmar (la revisión ya incluye la huella de la plantilla) |
| Versión ya confirmada | No cambia: conserva su propio archivo y la huella de la plantilla usada |
| Temporada sin plantilla vigente | No se exporta y se informa el faltante. 2026 conserva la copia actual hasta activar una |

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

### APM: pendiente
Espera la plantilla en blanco y el instructivo oficial de categorías. Hasta entonces sigue el generador actual, con la categoría en texto completo. No se deducen códigos a partir de ejemplos.

## Diseño técnico

### Generación
```text
vista previa → plantilla vigente → motor (escribe) → verificador (POI, solo lee) → bytes
```

- **Motor.** Lee el XLSX como ZIP y edita solo el XML de la hoja destino. Las demás partes se copian con sus bytes originales. La hoja se procesa con el lector XML del JDK: conserva el significado de todo lo no autorizado, no necesariamente cada byte.
- **Textos.** Se escriben dentro de la celda (`inlineStr`), sin tocar la tabla compartida y nunca como fórmula.
- **Estilos.** Solo las excepciones agregan estilos, al final de `styles.xml`. Los existentes no cambian.
- **Hoja activa.** En Nacional cambian la hoja activa en `workbook.xml` y la marca de selección de Intermedia. No se modifica el XML de Federados ni del instructivo.
- **Alto de los nombres largos.** Excel no recalcula el alto al abrir, así que se escribe. `LineasDeTexto` cuenta las líneas con los anchos de Arial 12 y prefiere que sobre una: en 2400 nombres medidos con Excel 16 no faltó ninguna y sobró una en el 3 %. Vale para el ancho y la letra de esta plantilla; una prueba lo fija, y una plantilla con otra columna obliga a medir de nuevo.
- **Cortes de página.** `Paginas` suma los altos de las filas y corta antes de llegar a 1150 puntos de hoja; Excel 16 admite cerca de 1200 con esos márgenes en A4. Entran 48 deportistas con nombres de una línea en una página. Solo se escriben cortes cuando hace falta más de una. Una plantilla que ya traiga cortes o títulos propios se rechaza hasta revisarla.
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

`ListaNacional` declara qué celdas cambian y el motor las escribe. El generador anterior (`ListaExcel`) sigue solo para APM y se retira al cerrarla.

### Mapa de la plantilla
El mapa dice dónde va cada dato. Se obtiene por los rótulos («FECHA DE EMISION», «APELLIDO Y NOMBRE», «TECNICO/A»…) y no por posiciones fijas. Se guarda con cada revisión.

| Resultado | Ejemplo | Acción |
| --- | --- | --- |
| Compatible | Rótulos y columnas conocidos, aunque estén corridos | ADMIN revisa, prueba y activa. Sin código |
| No compatible | Falta una columna, hay una obligatoria desconocida o un rótulo repetido | Se rechaza con el motivo. Requiere una unidad de desarrollo |

El límite es deliberado: ADMIN no edita el mapa a mano, porque un error escribiría datos en la columna equivocada.

### Persistencia (V46)
| Tabla | Contenido | Permisos |
| --- | --- | --- |
| `lista_plantilla` | Escuela, temporada, tipo, revisión, tamaño, SHA-256, objeto privado, mapa, autor y fecha | Solo insertar y leer |
| `lista_plantilla_evento` | PROBADA, ACTIVADA o RETIRADA, con autor y fecha | Solo insertar y leer |

- La vigente es la del último evento de activación o retiro. Se serializa por temporada y tipo.
- Cargar el mismo archivo dos veces devuelve la misma revisión.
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

Los contratos existentes no cambian. Todo queda detrás de una bandera nueva, apagada por defecto. Se audita cada operación sin guardar contenido.

### Validación al cargar
Se rechaza antes de guardar:

- **Tamaño y ZIP:** más de 5 MB, demasiadas partes, expansión excesiva, nombres repetidos o rutas inválidas.
- **Contenido activo:** macros, controles, objetos incrustados, conexiones, vínculos externos, fórmulas externas o cifrado.
- **XML:** DTD o entidades externas.
- **Antivirus:** se reutiliza ClamAV. Si no responde, no se acepta la carga.
- **Datos personales:** celdas variables con contenido en cualquier hoja (también ocultas), textos huérfanos que ya no usa ninguna celda, comentarios y autor del documento. Los mensajes nombran la celda, nunca su valor.

Vaciar una lista usada no alcanza: en la prueba de viabilidad los textos borrados seguían dentro del archivo.

### Dónde viven los originales
Solo en el almacenamiento privado. **El repositorio es público:** no se versionan originales, ni siquiera en pruebas. Las pruebas usan libros sintéticos y las copias sanitizadas existentes.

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
| Almacenamiento privado no habilitado | Igual que hoy: responde `503`. Falta admitir XLSX en el bucket |

## Pendientes externos
1. Plantilla APM en blanco.
2. Instructivo oficial de categorías de APM.
3. Modelo Nacional: el responsable confirmó una plantilla nueva sin participantes y con E13 vacía. Validada y sin metadatos en la carpeta privada, es equivalente a la copia sanitizada del repositorio, que se sigue usando.
