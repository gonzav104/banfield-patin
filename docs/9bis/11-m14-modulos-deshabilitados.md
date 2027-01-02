# M14 · Módulos deshabilitados

**Estado (02/01/2027): aprobado visualmente e integrado (#205, #206 y #209).** No se enciende ninguna bandera. El acceso de ADMIN a las plantillas está en `odd/tasks/m14-acceso-plantillas.md`.

## Reglas
1. **Sin nada que consultar, se oculta:** menú, tarjetas del inicio, filtros, contadores, botones y enlaces.
2. **Con datos cuya consulta está permitida, se muestra:** en solo lectura y con un aviso visible antes de actuar.
3. **Acceso directo por dirección:** la pantalla explica que no está disponible y ofrece volver. Sin error 404 ni redirección silenciosa.
4. **Ocultar no es un permiso:** el backend conserva cada autorización y cada bandera.
5. **Sin respuesta, no se ofrece.** Si la consulta falla, el portal lo dice, ofrece reintentar y no habilita nada sin comprobar.

## Contrato: `GET /api/modulos`
Sin parámetros, solo con sesión completa. Responde `{"modulos": {"<clave>": "ACTIVO" | "CONSULTA"}}` según el rol y la escuela o
familia de la sesión; una clave ausente no se ofrece. Detalle y alcance en `docs/SEGURIDAD.md` §4.2.

Las banderas son de la instalación, no de cada escuela: la escuela o la familia solo deciden si hay datos históricos para consultar.

| Módulo | FAMILIA con la bandera apagada | ADMIN con la bandera apagada |
| --- | --- | --- |
| Competencias | No se ofrece | Consulta si hay competencias |
| Solicitudes, responsabilidades y correcciones | No se ofrecen (sus lecturas se rechazan) | No se ofrecen; la bandeja cubre solo los tipos encendidos |
| Empadronamiento | No se ofrece | Consulta si hay datos |
| Perfil, otros adultos y contacto | Consulta si hay datos | Sin pantalla propia |
| Carga documental | Consulta si hay documentos | Consulta si hay comprobantes |
| Alta de responsables | No aplica | Consulta si hay responsables; sin formulario |
| Gestión de cuentas | No aplica | Lista en consulta, sin acciones |
| Plantillas de listas | No aplica | No se ofrece (sus lecturas se rechazan) |

`cargaPlantillas` acompaña a `plantillas`: cargar una plantilla y generar su prueba procesan un archivo y exigen además la carga
documental. Sin ella, la pantalla lo avisa antes y conserva la consulta y la activación. `confirmacionLista` hace lo mismo con la
versión definitiva de la lista de buena fe, que guarda un archivo y exige almacenamiento.

La ficha de ADMIN conserva las participaciones y el empadronamiento ya registrados cuando el módulo está en consulta.

## Los tres casos de ADMIN
- La bandeja de solicitudes filtra solo los tipos ofrecidos y sale del menú si no queda ninguno.
- El enlace a las plantillas aparece solo si el módulo se ofrece.
- El alta de responsables apagada se informa antes de abrir el formulario.
