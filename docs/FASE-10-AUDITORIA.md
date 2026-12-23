# Fase 10 · Auditoría integral (planificación pendiente)

**Estado (23/12/2026):** planificada, sin iniciar. Este documento solo registra el alcance pedido por el responsable. No autoriza cambios de código, despliegues ni banderas. Al iniciar la fase, cada punto se convierte en una unidad ODD con sus propios criterios de aceptación.

| N.º | Punto a auditar | Pendientes ya registrados que se relacionan |
| --- | --- | --- |
| A1 | SEO técnico y metadatos de páginas públicas | — |
| A2 | Exclusión de indexación de contenido privado | — |
| A3 | Alertas, mensajes de error y confirmaciones | U11 de 9-BIS unifica los estados transversales antes de esta fase |
| A4 | Validación de todos los campos del sistema, frontend y backend | — |
| A5 | Restricciones de longitud, caracteres, formatos y fechas | Número de corredor: admite 30 caracteres y no entra en el Excel desde 7 cifras (`docs/F7-LISTAS-DE-BUENA-FE.md`) |
| A6 | Prevención de envíos duplicados | — |
| A7 | Integridad y seguridad de archivos | Storage y antivirus reales, purga de huérfanos (`docs/DOCUMENTOS.md`); XLSX admitido en el bucket (`docs/F7-LISTAS-DE-BUENA-FE.md`) |
| A8 | Rendimiento, consultas SQL, caché y pruebas de carga | RNF-06, RNF-07 y RNF-08; medición de auditoría en producción (`docs/SEGURIDAD.md` §10.y) |
| A9 | Seguridad de autenticación, autorización y sesiones | MFA de ADMIN activo (`docs/SEGURIDAD.md`) |
| A10 | Protección de datos personales de menores | Logs del hosting sin parámetros sensibles, obligatorio antes de producción (`docs/SEGURIDAD.md` §6 y §7); plazos de retención sin definir |
| A11 | Seguridad de infraestructura, backups y monitoreo | RNF-09 (RPO 24 h, RTO 8 h) |

Los pendientes de producción de cada módulo siguen en `docs/ROADMAP.md` §1.3; esta lista no los reemplaza.
