# Fase 10 · Auditoría integral (planificación pendiente)

**Estado (23/12/2026):** planificada, sin iniciar. Este documento solo registra el alcance pedido por el responsable. No autoriza cambios de código, despliegues ni banderas. Al iniciar la fase, cada punto se convierte en una unidad ODD con sus propios criterios de aceptación.

| N.º | Punto a auditar | Pendientes ya registrados que se relacionan |
| --- | --- | --- |
| A1 | SEO técnico y metadatos de páginas públicas | — |
| A2 | Exclusión de indexación de contenido privado | — |
| A3 | Alertas, mensajes de error y confirmaciones | U11 de 9-BIS unifica los estados transversales antes de esta fase |
| A4 | Validación de todos los campos del sistema, frontend y backend | **Obligatorio (U11, B12):** un número de página enorme da error 500 en 8 listas (`docs/9bis/08-u11-hallazgos.md`) |
| A5 | Restricciones de longitud, caracteres, formatos y fechas | Número de corredor: admite 30 caracteres y no entra en el Excel desde 7 cifras (`docs/F7-LISTAS-DE-BUENA-FE.md`) |
| A6 | Prevención de envíos duplicados | — |
| A7 | Integridad y seguridad de archivos | Storage y antivirus reales, purga de huérfanos (`docs/DOCUMENTOS.md`); XLSX admitido en el bucket (`docs/F7-LISTAS-DE-BUENA-FE.md`) |
| A8 | Rendimiento, consultas SQL, caché y pruebas de carga | RNF-06, RNF-07 y RNF-08; medición de auditoría en producción (`docs/SEGURIDAD.md` §10.y) |
| A9 | Seguridad de autenticación, autorización y sesiones | MFA de ADMIN activo (`docs/SEGURIDAD.md`) |
| A10 | Protección de datos personales de menores | Logs del hosting sin parámetros sensibles, obligatorio antes de producción (`docs/SEGURIDAD.md` §6 y §7); plazos de retención sin definir |
| A11 | Seguridad de infraestructura, backups y monitoreo | RNF-09 (RPO 24 h, RTO 8 h) |

## Plantillas de listas (U10-BIS): casos para esta fase

Registrados por pedido del responsable al aprobar B3. Ninguno bloquea hoy: la bandera de plantillas está apagada. **R1, restaurar archivos perdidos, no espera a esta fase:** es un requisito previo a producción (`docs/9bis/05-plantillas-maestras-lbf.md`).

### Límites de procesamiento concurrente (A8)

| Operación | Límite actual |
| --- | --- |
| Cargar una plantilla y descargar su prueba | Comparten el cupo de la carga documental: 2 a la vez en todo el servidor, y 8 recepciones de archivos. Sin lugar, responden `429 CARGA_OCUPADA` sin esperar |
| Generar un borrador o confirmar una lista | Sin cupo propio. Cada una lee la plantilla (hasta 5 MB comprimidos y 20 MB expandidos), la completa y la verifica en memoria |

A definir con una prueba de carga: cuántas listas simultáneas admite el servidor con una plantilla del tamaño máximo, y si hace falta un cupo. Agregarlo suma un rechazo nuevo al confirmar, que la pantalla tiene que explicar.

### Casos menores

| Caso | Efecto | Punto |
| --- | --- | --- |
| Fila de títulos muy alta, papel A5 apaisado y nombres de 200 caracteres a la vez | La página puede pasarse unos puntos y Excel agrega un corte | A4 |
| El archivo guardado de una plantilla creció por encima de 5 MB | Se informa `ALMACEN_NO_DISPONIBLE` en lugar de `PLANTILLA_DANIADA`. No se entrega nada | A7 |
| Una regla de validación nueva no alcanza a las plantillas ya guardadas | Probar, activar y generar no vuelven a validarlas: solo se responde `409` si el sistema no puede completarla. Un área de impresión incompleta guardada antes de B4 no se detectaría. Hoy no hay ninguna: la bandera nunca se encendió | A7 |
| Al confirmar, falla el almacenamiento con las plantillas encendidas | El mensaje ofrece el borrador, que también puede fallar | A3 |
| Documentos de la prueba descargable (90.000.0xx) | No existen hoy, pero la numeración podría alcanzarlos | A10 |

Los pendientes de producción de cada módulo siguen en `docs/ROADMAP.md` §1.3; esta lista no los reemplaza.
