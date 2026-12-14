# Roadmap

Secuencia vigente desde 2026-10-31 (estados actualizados el 2026-11-02; fase 5, el 2026-12-14). Reemplaza el roadmap anterior. Cada fase cierra con evidencia, no con fechas. ✅ cerrada · 🔄 en curso.

## 1. Fases

| Fase | Resultado | Alcance | Depende de |
| --- | --- | --- | --- |
| **0** ✅ | Decisiones y documentación cerradas | `docs/ODD.md`, `docs/DECISIONES.md`, `docs/REVISION-DOCUMENTAL.md`, `docs/TEMPORADAS.md`, este roadmap; estados alineados; procedimiento de segunda cuenta ADMIN | — |
| **CI-0** ✅ | Pipeline verde | Suite normal y suite Testcontainers en GitHub Actions, sin secretos reales | Repo en GitHub |
| **1** 🔄 | Temporadas y datos anuales | `Temporada` + `DeportistaTemporada`; activación única; DNI enmascarado en listados | 0, CI-0 |
| **2** | Spike federativo | Playwright sobre los formularios reales de empadronamiento y apto: login Google, campos, secciones condicionales, uploads, hasta antes de "Enviar" | 0 |
| **3** | Documentos privados | Supabase Storage privado; carga FAMILIA/ADMIN; revisión; reemplazo; descarga firmada; ZIP | 1, 2 |
| **4** 🔄 | Aptos físicos | Apto por deportista/temporada con documento, médico, matrícula, estados | 1, 3 |
| **4-BIS** | U21-BIS — Autoservicio y empadronamiento familiar *(provisoria, sin implementar; antes de U22)* | El modelo admite varios usuarios por familia, varios tutores (con o sin cuenta) y familias independientes, pero el portal solo permite cargar documentos: no deja completar datos de tutores ni de deportistas, ni vincula la identidad del usuario con la del tutor. Releva y define qué puede completar la familia y qué sigue siendo solo de ADMIN | 1, 3, 4 |
| **5** ✅ | Empadronamiento y licencias (U22, diseño en `docs/U22-EMPADRONAMIENTO.md`). Integrado el 2026-12-14, **sin desplegar**; pendientes de producción en sus §11 y §13 | Checklist, estados, confirmación ADMIN, **historial de dominio** por cambio; licencias y seguros, presentación del apto, aranceles y pagos, automatización del formulario externo | 1, 3, 4 |
| **6** | Competencias | Convocatoria explícita materializada; respuesta FAMILIA solo para convocados; consolidado ADMIN | 1, 5 |
| **7** | LBF APM/Nacional | Plantillas oficiales reales, mapeo, Apache POI, validación previa | 6 + plantillas |
| **8** | Rifas | Creación, asignación, estado de número (FAMILIA) y de pago (ADMIN), totales | 0, 6 |
| **9** | Ficha, dashboards y auditoría | RF-08, RF-24, consulta de auditoría con filtros y retención 12 meses | Todas |
| **10** | Hardening | Carga, backup/restore, monitoreo, seguridad, OpenAPI, dependencias | Todas |

### Bloqueos explícitos

- **Fase 7 bloqueada** hasta tener las plantillas oficiales APM y Nacional reales. No se inventan plantillas.
- **Fase 2 bloqueada** hasta definir cuenta y datos de prueba (O12).
- **Fase 8** necesita una migración nueva: `numero_rifa` no tiene estado de pago.
- **Fase 5** necesita una migración nueva: no existe historial federativo.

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
| `temp-5-cierre` | OpenAPI, documentación del módulo, eventos de auditoría, revisión de riesgos | `./mvnw clean verify` y `-Pdb-tests` verdes | 🔄 en curso (cierre de la Fase 1) |

Orden: `ci-1` y `ci-2` antes de cerrar Fase 1; `temp-4` puede hacerse en paralelo porque no depende de las otras unidades.

## 3. Reglas transversales

- Toda ruta nueva entra con su prueba de autorización y su entrada OpenAPI en la misma unidad (RNF-14).
- Todo cambio de esquema va en una migración nueva; `V1`–`V4` son inmutables.
- Las pruebas que necesitan PostgreSQL real llevan `@Tag("db")` y corren con `-Pdb-tests`.
- Sin secretos en el repositorio ni en los workflows.
- Sin datos de menores en logs ni en memorias de trabajo.

## 4. Decisión de producto: alcance multiescuela (2026-11-27)

El sistema está destinado **exclusivamente a Patín Carrera Banfield San Pedro**. El modelo de datos sigue siendo multiescuela (RNF-18) y se conservan las protecciones internas ya implementadas, entre ellas la revocación de sesiones por escuela (V20). Se **posterga** cualquier desarrollo adicional de gestión multiescuela: no se implementan pantallas, endpoints ni funcionalidades comerciales para administrar varias escuelas (alta, baja, reactivación o configuración de escuelas). La baja o reactivación de una escuela sigue siendo una operación de mantenimiento con el rol propietario de la base, sin camino en la aplicación.
