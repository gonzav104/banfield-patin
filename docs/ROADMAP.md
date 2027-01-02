# Roadmap

Secuencia vigente desde 2026-10-31. Estados reconciliados el 2026-12-27 contra `main` (`bdc979d`), los documentos ODD y los PR integrados. Cada fase cierra con evidencia, no con fechas.

Dos ejes separados:

- **Desarrollo:** ✅ integrado en `main` y cerrado · 🟡 integrado con un alcance pendiente (§1.2) · 🔄 en curso · ⬜ sin empezar · ➖ retirada del alcance.
- **Producción:** nada está desplegado ni activado; las banderas siguen apagadas. Los pendientes de §1.3 no reabren el desarrollo.

## 1. Fases

| Fase | Desarrollo | Resultado | Alcance | Depende de | Evidencia |
| --- | --- | --- | --- | --- | --- |
| **0** | ✅ | Decisiones y documentación cerradas | ODD, decisiones, temporadas, roadmap, segunda cuenta ADMIN | — | `odd/tasks/fase-0-decisiones.md` |
| **CI-0** | ✅ | Pipeline verde | Suite normal y suite Testcontainers en GitHub Actions | — | PR #1–#3 |
| **1** | ✅ | Temporadas y datos anuales | `Temporada`, `DeportistaTemporada`, activación única, DNI enmascarado | 0, CI-0 | PR #4–#8 (cierre `temp-5`: #8) |
| **2** | ✅ con reserva | Spike federativo | Viabilidad sobre los formularios reales. Su objetivo operativo lo cubre U22-8 (preparación asistida y extensión) | 0 | PR #9 (experimental, no apto para datos reales: `docs/auditoria-federacion-spike.md`), `docs/U22-8-VIABILIDAD.md`, PR #109–#118 |
| **3** | 🟡 | Documentos privados | Storage privado; carga FAMILIA (deportista y tutor); revisión; reemplazo; descarga; bandeja y checklist; ZIP del trámite | 1, 2 | PR #10–#14, FE07–FE12, U22-8 |
| **4** | ✅ | Aptos físicos | Apto por deportista/temporada con documento, médico, matrícula, revisión, vigencia y presentación | 1, 3 | U21 (`odd/tasks/u21-cierre.md`), U22-4 (PR #96, #103) |
| **4-BIS** | ✅ | U21-BIS — Autoservicio familiar | Cuentas, perfil, tutores, solicitudes de alta, responsabilidades y correcciones | 1, 3, 4 | C0–C5 hasta PR #85 (`docs/U21-BIS-AUTOSERVICIO-FAMILIAR.md`) |
| **5** | ✅ | Empadronamiento y licencias (U22) | Checklist, estados con historial, licencias, aranceles y pagos, presentación del apto, envío asistido | 1, 3, 4 | PR #86–#122 (`docs/U22-EMPADRONAMIENTO.md`) |
| **6** | ✅ | Competencias | Convocatoria explícita; respuesta FAMILIA solo para convocados; consolidado ADMIN | 1, 5 | Unidades F6-1 a F6-7 (`docs/F6-COMPETENCIAS.md`); bandera apagada, sin desplegar |
| **7** | ✅ | LBF APM/Nacional | Plantillas oficiales, mapeo, Apache POI, validación previa | 6 + plantillas | F7-1 a F7-6, PR #136–#141 (`docs/F7-LISTAS-DE-BUENA-FE.md`); sin desplegar; apertura e impresión verificadas en Excel 16 |
| **8** | ➖ | Rifas — retirada del alcance (17/12/2026) | El club continúa con su método manual; RF-21 a RF-23 fuera de alcance | — | `odd/tasks/retiro-fase-8.md` |
| **9** | ✅ | Ficha, dashboards y auditoría | RF-08, RF-24, consulta de auditoría y retención 12 meses | 1–7 | F9-1 a F9-6 (`odd/tasks/f9-ficha-dashboards.md`); sin desplegar; mediciones solo locales |
| **9-BIS** | 🔄 | Rediseño de la interfaz y plantillas maestras de listas | Aplicación completa rediseñada (U1–U10), circuito documental federativo (U9-BIS) y plantillas oficiales de la lista de buena fe (U10-BIS), con el desarrollo terminado; en el cierre transversal (U11, `docs/9bis/07-u11-cierre-transversal.md`): U11.0 a U11.3 integradas (PR #192 a #201) y M14 completo, con el acceso de ADMIN a las plantillas (PR #202 a #206 y #209). Pendientes: U11.4 a U11.6, que esperan aprobación del plan de ejecución. M17 (`docs/9bis/10-m17-recuperacion-segundo-factor.md`) tiene solo diseño | 9 | `docs/9bis/04-plan-de-implementacion-odd.md`. U1–U10 integradas hasta PR #177. U10-BIS: A1 (#180), A2 (#181), B1 (#183), B2 (#184), B3 (#185) y B4 (#186 a #188) y APM (C1a #190 y C1b #191, `docs/9bis/06-apm-c1-diseno.md`): desarrollo cerrado. R1 (restaurar archivos perdidos) es obligatoria antes de producción |
| **9-TER** | ⬜ | Landing pública (RF-01) | Alcance preliminar: información institucional, horarios y lugar de entrenamiento, contacto y acceso al portal de familias, sin mostrar la administración (RF-01, RF-03); carga principal en ≤ 2,5 s con 4G; responsive y accesibilidad con el sistema de diseño de 9-BIS. Tiene su propio diseño, prototipo y aprobación visual | 9-BIS (U11) | Sin iniciar. Anterior a la Fase 10 |
| **2027** | ⬜ | Adecuación reglamentaria 2027 | Registrada el 29/12/2026. Alcance sin definir: no se diseña ni se implementa todavía | 9-BIS (U11) | Posterior a U11 y anterior a producción |
| **10** | ⬜ | Hardening y auditoría integral | Carga, backup/restore, monitoreo, seguridad, OpenAPI, dependencias y los once puntos de la auditoría integral | Todas | Planificada, sin iniciar (`docs/FASE-10-AUDITORIA.md`) |

### 1.1 Bloqueos vigentes

No hay bloqueos vigentes.

Levantados: el de Fase 2 (O12 aprobada el 2026-11-01) y el de Fase 5 (el historial federativo existe desde V31/V32).

### 1.2 Alcance de desarrollo pendiente en fases integradas

No bloquea la Fase 6. Se retoma solo si el responsable lo pide.

| Origen | Pendiente | Situación actual |
| --- | --- | --- |
| RF-01 | Landing pública | No existe en la aplicación: `/` lleva al ingreso familiar. Hay prototipos sin publicar. Es criterio de salida del MVP. Fase 9-TER |
| RF-13 | ZIP con nombres «identificables por deportista, tipo de documento y temporada» | **Cumplimiento parcial.** El ZIP privado de U22 reúne los documentos aprobados de un trámite (empadronamiento o apto) y la descarga individual existe. Las entradas son `NN-tipo.ext` y el archivo `documentos-<trámite>.zip`: identifican el tipo, no el deportista ni la temporada |
| RF-13 | ZIP en ≤ 5 s hasta 10 archivos | Sin medición registrada |
| RF-10 | ADMIN asigna `VENCIDO` | La revisión solo admite `APROBADO` u `OBSERVADO`. El vencimiento del apto se deriva de la fecha |
| Alcance de Fase 3 | Carga de documentos por ADMIN | No existe (ADMIN solo carga comprobantes de pago). RF-09 exige la carga solo a FAMILIA |

### 1.3 Pendientes de producción

| Módulo | Pendiente | Detalle |
| --- | --- | --- |
| Competencias (Fase 6) | Activación: aplicar `autorizar-runtime-f6.sql` antes de encender `COMPETENCIAS_HABILITADAS`; lector de pantalla | `docs/F6-COMPETENCIAS.md` §10 y §11 |
| Listas de buena fe (Fase 7) | Activación: `autorizar-runtime-f7.sql` después de V45, nombre federativo del club (sin pantalla), XLSX admitido en el bucket, plantillas aprobadas solo para 2026, retención de versiones sin definir | `docs/F7-LISTAS-DE-BUENA-FE.md` |
| Documentos | Retención y depuración (incluye aptos vencidos), purga de temporales y huérfanos, claves `sb_secret_…` (R4-001), límites de infraestructura, Storage y antivirus reales | `docs/DOCUMENTOS.md`, `odd/tasks/documentos-carga-habilitable.md` |
| U21-BIS | Retención de solicitudes, confirmar topes, activación por cortes, medir bloqueos de migración | `docs/U21-BIS-AUTOSERVICIO-FAMILIAR.md` §13 y §14 |
| U22 | **Verificar el correo federativo del servidor (§6.1)**, retención, formularios 2027, comprobaciones reales en Google, vigencia del apto posterior a 2027, auditoría de lecturas, lector de pantalla | `docs/U22-EMPADRONAMIENTO.md` §6.1, §11 y §13 |
| Spike (Fase 2) | La prueba de robustez con 3 deportistas (`REQUERIMIENTOS.md` §7) no está acreditada | `docs/auditoria-federacion-spike.md` |
| Plantillas de listas (U10-BIS) | Activación: V46, `autorizar-runtime-u10bis.sql` después de `autorizar-runtime-f7.sql`, carga documental encendida (antivirus) y XLSX admitido en el bucket. Encendida, cada lista usa la plantilla vigente. **Antes de producción:** R1, restaurar archivos perdidos. Límites de concurrencia y casos menores: Fase 10 (`docs/FASE-10-AUDITORIA.md`) | `docs/9bis/05-plantillas-maestras-lbf.md` |
| Ficha, inicio y auditoría (Fase 9) | Activación: `autorizar-runtime-f9.sql` después de `autorizar-runtime-f7.sql`; política definitiva de retención de auditoría y medición en producción (Fase 10); lector de pantalla | `docs/SEGURIDAD.md` §10.y |
| Logs del hosting | **OBLIGATORIO antes de producción (Fase 10).** Configurar los logs de acceso del hosting, la CDN y el proxy para que no registren parámetros sensibles: omitir la query de `/api/admin/*` (las búsquedas contienen nombres, también de menores) y redactar la ruta `/registro/invitacion/*`. No se habilita producción sin comprobarlo con una búsqueda de prueba que no aparezca en esos logs | `docs/SEGURIDAD.md` §6 y §7 |
| Adecuación reglamentaria 2027 | Posterior a U11 y **anterior a producción**. Sin diseñar. Pendientes ya registrados que se relacionan: formulario federativo oficial de 2027, plantillas de listas aprobadas solo para 2026 y vigencia del apto posterior a 2027 | Filas U22 y Plantillas de esta tabla |
| Segundo factor de ADMIN (U11, M17) | **Antes de producción:** recuperación cuando un ADMIN pierde su dispositivo. Diseño presentado, sin aprobar ni implementar | `docs/9bis/10-m17-recuperacion-segundo-factor.md` |
| Paginación (U11, B12) | **OBLIGATORIO en Fase 10.** Un número de página enorme en la dirección da error 500 en 8 listas de ADMIN y FAMILIA. No expone datos | `docs/FASE-10-AUDITORIA.md` A4 · `docs/9bis/08-u11-hallazgos.md` |
| Deuda técnica de U11 | B15 (404 en consola sin presentación del apto), B16 (correos cortados a 360 px), B17 (contador al borde del menú en 844×390), B18 (E10, E11, E12 y comprobación repetida en E2E). «Mis datos» y el alta o edición de adultos de FAMILIA no avisan cambios sin guardar. El portal de familia hace hasta tres lecturas para saber qué módulos están activos: un dato único en la API las evitaría. Una pantalla de reemplazo (sin permiso, sin servicio) que siga montada al cambiar la dirección puede quedar con el título de la ruta, y la prueba de títulos aceptaría una ruta nueva que coincida con otra con parámetro (revisión de #195). Detectado al integrar: tras un ingreso rechazado el foco puede ir al aviso anterior (#195), y en las participaciones de la ficha las áreas táctiles se superponen (#199) | `docs/9bis/08-u11-hallazgos.md` |
| Auditoría integral | SEO e indexación, mensajes, validaciones, duplicados, archivos, rendimiento, autenticación, datos de menores e infraestructura | Fase 10, `docs/FASE-10-AUDITORIA.md` |
| General | MFA de ADMIN activo, rendimiento (RNF-06/07), backup y restauración (RNF-09), monitoreo | Fase 10 |

## 2. Orden de unidades ODD

### CI-0

| Unidad | Contenido | Verificación | Estado |
| --- | --- | --- | --- |
| `ci-1-suite-normal` | `.github/workflows/backend.yml`: job con `./mvnw -B clean verify`, cache de Maven, triggers `push` y `pull_request` | Workflow verde en un PR de prueba | ✅ PR #1 |
| `ci-2-suite-db` | Segundo job con `./mvnw -B verify -Pdb-tests` (Docker disponible en `ubuntu-latest`) | Job verde; sin Supabase ni secretos | ✅ PR #2 |
| `ci-3-proteccion` | Jobs obligatorios en `main` (configuración de GitHub, no código) | PR bloqueado si falla un job | ✅ PR #3 |

Riesgo de `ci-2`: Testcontainers descarga la imagen en cada corrida. Mitigación: cache de imágenes o aceptar el costo inicial.

### Fase 1 — Temporadas

| Unidad | Contenido | Verificación | Estado |
| --- | --- | --- | --- |
| `temp-1-temporada` | Entidad, repositorio, servicio, controller ADMIN: alta, listado, detalle, activación con `FOR NO KEY UPDATE` sobre la escuela + índice parcial | Servicio, WebMvc (401/403/CSRF/validación), DB (unicidad, activación concurrente, auditoría) | ✅ PR #4 |
| `temp-2-deportista-temporada` | Alta, edición y consulta de categoría, rama, divisional, número de corredor y estado deportivo | Servicio, WebMvc, DB (unicidad por deportista/temporada y por número de corredor) | ✅ PR #5 |
| `temp-3-lectura-familia` | Lectura de temporada y datos anuales para FAMILIA, solo de sus deportistas vinculados | WebMvc de autorización; prueba de aislamiento entre familias | ✅ PR #6 |
| `temp-4-dni-enmascarado` | `DeportistaResumen` sin DNI completo; búsqueda por prefijo se mantiene; DNI completo solo en detalle | WebMvc de contrato + prueba de búsqueda | ✅ PR #7 |
| `temp-5-cierre` | OpenAPI, documentación del módulo, eventos de auditoría, revisión de riesgos | `./mvnw clean verify` y `-Pdb-tests` verdes | ✅ PR #8 |

Orden: `ci-1` y `ci-2` antes de cerrar Fase 1; `temp-4` puede hacerse en paralelo porque no depende de las otras unidades.

## 3. Reglas transversales

- Toda ruta nueva entra con su prueba de autorización y su entrada OpenAPI en la misma unidad (RNF-14).
- Todo cambio de esquema va en una migración nueva; las migraciones integradas (`V1`–`V40`) son inmutables.
- Las pruebas que necesitan PostgreSQL real llevan `@Tag("db")` y corren con `-Pdb-tests`.
- Sin secretos en el repositorio ni en los workflows.
- Sin datos de menores en logs ni en memorias de trabajo.

## 4. Decisión de producto: alcance multiescuela (2026-11-27)

El sistema está destinado **exclusivamente a Patín Carrera Banfield San Pedro**. El modelo de datos sigue siendo multiescuela (RNF-18) y se conservan las protecciones internas ya implementadas, entre ellas la revocación de sesiones por escuela (V20). Se **posterga** cualquier desarrollo adicional de gestión multiescuela: no se implementan pantallas, endpoints ni funcionalidades comerciales para administrar varias escuelas (alta, baja, reactivación o configuración de escuelas). La baja o reactivación de una escuela sigue siendo una operación de mantenimiento con el rol propietario de la base, sin camino en la aplicación.
