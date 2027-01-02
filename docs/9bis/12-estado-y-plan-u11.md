# Fase 9-BIS · 12 · Estado consolidado y plan de U11.4 a U11.6

**Estado (02/01/2027):** plan presentado, sin aprobar. No se implementa nada de U11.4 a U11.6 hasta que se apruebe.

## Estado de la Fase 9-BIS
| Bloque | Estado |
| --- | --- |
| U1 a U10 (rediseño) y U9-BIS (circuito federativo) | Integrado |
| U10-BIS (plantillas oficiales, Nacional y APM) | Integrado. R1 (restaurar archivos perdidos) es obligatoria antes de producción |
| U11.0 a U11.3 y M15 | Integrado (#192 a #201) |
| M14 y acceso a las plantillas | Integrado (#202 a #206 y #209), `main` en `076a950` |
| Plantillas sin conexión | En un PR propio, sin integrar |
| U11.4, U11.5 y U11.6 | Pendientes |
| M17 (recuperar el segundo factor) | Solo diseño. Antes de producción |

Banderas apagadas y nada desplegado.

## Qué falta para cerrar la fase
Criterios de `07-u11-cierre-transversal.md` §9:

| Criterio | Dónde se cumple |
| --- | --- |
| 1 a 4: matriz visual, axe, zoom 200 % y teclado | U11.6 (auditados en U11.1; falta repetirlos sobre el `main` final) |
| 5 y 7: circuitos C1 a C10 en la CI, Firefox y WebKit | U11.4 |
| 6: temporada 2027 simulada | U11.5 |
| 8: sin altos abiertos y los medios corregidos o aceptados por escrito | Necesita las decisiones de abajo |
| 9 y 10: sin dependencia del año y sin datos reales | Cumplidos en U11.0; se vuelven a comprobar en U11.6 |

## U11.4 · Circuitos completos en la CI
Hoy hay 46 archivos E2E reales (334 pruebas). Los tres grupos tardan 22, 26 y 3 minutos, con un límite de 40.

| PR | Contenido | Por qué en este orden |
| --- | --- | --- |
| 4a | M16: encontrar la causa de las pruebas intermitentes (`SupabaseAlmacenLecturaTest`, `V5OperacionDbTest` y «Extensión de formularios federativos») | Un rojo al azar le quita valor a todo lo que sigue |
| 4b | Repartir de nuevo los grupos y agregar un cuarto solo si hace falta | Hacer lugar antes de sumar pruebas |
| 4c | Tabla de qué cubre hoy cada circuito, y C1 a C3 (ingreso, alta de deportista, documentos) | La tabla evita duplicar lo que ya se prueba |
| 4d | C4 a C6 (apto, empadronamiento, correcciones y adultos) | |
| 4e | C7 a C9 (competencias APM y Nacional, y plantillas) | Incluye las 12 operaciones con pantalla y sin E2E |
| 4f | C10 (dos ADMIN a la vez), módulos apagados y cortes de red | |
| 4g | C1, C3 y C7 en Firefox y WebKit, en un trabajo aparte | No alargar los grupos de Chromium |

Riesgo: cambia la CI (ítem 5). Verificador independiente y revisión nativa según la evaluación.

## U11.5 · Simulación de la temporada 2027
1. Herramienta de reloj propia para PostgreSQL, backend, Vite y navegador, solo sobre una base descartable (ya se probó en U11.0).
2. Recorrido por las etapas de `07-u11-cierre-transversal.md` §7, con el club sintético.
3. En cada etapa: números del inicio, listados, fichas y Excel coinciden; nada de una temporada aparece en otra; la auditoría lo registra.
4. Cada defecto encontrado, en un PR propio. Los que toquen reglas, permisos, migraciones o contratos se presentan antes.

Entrega: la herramienta y el guion en el repositorio, más un informe. No corre en la CI. Límite conocido: no hay formularios federativos de 2027.

## U11.6 · Cierre
1. Repetir la matriz de tamaños y temas, axe, zoom al 200 % y teclado sobre el `main` final.
2. Verificación independiente final y revisión nativa donde la evaluación la pida.
3. Guía para probar con lector de pantalla y en un Android y un iPhone.
4. Inventario de deuda, sistema de diseño, ROADMAP y Engram al día.
5. Demo y aprobación visual final.

## Decisiones que se necesitan
| Decisión | Propuesta |
| --- | --- |
| **Sin conexión fuera de Plantillas.** Comprobado el 02/01/2027 en el navegador: las 11 pantallas de ADMIN del menú quedan cargando. No se midieron las de FAMILIA | Corregirlo una sola vez para toda la aplicación, como primer PR de U11.4, con el mismo criterio que Plantillas |
| **M6, parcial:** «Mis datos» y otros adultos no avisan cambios sin guardar | Corregirlo en U11.4; si no, aceptarlo por escrito (criterio 8) |
| **M17** | Aceptar por escrito que queda fuera de la fase y antes de producción |
| **Lector de pantalla y teléfonos reales** (los hace una persona) | Hacerlos antes del cierre; si no, registrarlos como pendientes de producción |
