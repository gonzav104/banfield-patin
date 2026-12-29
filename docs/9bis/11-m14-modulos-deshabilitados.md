# M14 · Módulos deshabilitados: propuesta definitiva

**Estado (29/12/2026): presentada para revisión.** Lo marcado como «Falta» no está implementado. No se enciende ninguna bandera.

## Reglas
1. **Sin nada que consultar, se oculta:** menú, tarjetas del inicio, contadores, botones y enlaces.
2. **Con datos que consultar, se muestra:** en solo lectura y con un aviso visible antes de actuar.
3. **Acceso directo por dirección:** la pantalla explica que no está disponible y ofrece volver. Sin error 404 ni redirección silenciosa.
4. **Ocultar no es un permiso:** el backend sigue rechazando cada operación. Primero decide el rol y la sesión; después, la bandera.
5. **Sin respuesta todavía:** no se ofrece. **Si la consulta falla:** se conserva la entrada y la pantalla permite reintentar.

## Por módulo y rol
| Módulo (bandera) | FAMILIA | ADMIN | Estado |
| --- | --- | --- | --- |
| Competencias | Sin menú, tarjeta ni contador | Menú; consulta con aviso fijo | Cumple |
| Solicitudes, responsabilidades y correcciones | Sin menú, tarjetas ni botones | La bandeja cubre solo los tipos encendidos; el filtro ofrece solo esos; con los tres apagados, sin entrada en el menú | **Falta:** el filtro ofrece todos y la entrada sigue visible |
| Empadronamiento | La ficha no muestra la sección | Consulta con aviso fijo | Cumple |
| Perfil propio, otros adultos y contacto | Datos en solo lectura con aviso | Sin pantalla propia | Cumple |
| Carga documental | Documentos visibles; sin carga, con aviso | Revisión sin cambios | Cumple |
| Plantillas de listas | No aplica | Sin enlace desde Competencias; la dirección explica | **Falta:** el enlace se ofrece siempre |
| Gestión de cuentas | No aplica | Lista visible, sin botones, con aviso | Cumple |
| Alta de responsables | No aplica | No ofrecer el formulario; avisar | **Falta:** se entera recién al enviar |

## De dónde sale el dato
| Opción | A favor | En contra |
| --- | --- | --- |
| **A. Lectura nueva `GET /api/modulos` (recomendada)** | Una sola fuente para los dos roles; reemplaza tres lecturas del portal y la inferencia por `null` del inicio de ADMIN; permite resolver el alta de responsables | Contrato nuevo: requiere aprobación |
| B. Seguir preguntando a cada módulo | Sin cambio de contrato | Más lecturas; el alta de responsables no tiene una lectura a la que preguntar |
| C. Agregarlo a `/api/auth/me` | Sin lecturas extra | Mezcla sesión con configuración y cambia un contrato ya usado |

Con la opción A: exige sesión completa, devuelve a cada rol solo los módulos que le corresponden, sin datos personales, y conserva las respuestas actuales de cada módulo.

## Trabajo si se aprueba
Una unidad de backend (lectura, OpenAPI, pruebas de autorización por rol) y una de frontend (un solo gancho, las tres filas «Falta»), con pruebas de cada módulo encendido y apagado para los dos roles.
