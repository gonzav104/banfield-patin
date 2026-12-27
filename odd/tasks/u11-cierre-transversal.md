# U11 · Cierre transversal de la Fase 9-BIS
Rama del plan `docs/9bis-u11-plan`, desde `origin/main` `bdc979d` · entrega `ask-on-risk`, un PR por unidad · pruebas: `./mvnw test`, `-Pdb-tests`, `npm test`, E2E reales con `.github/scripts/frontend-e2e.sh` y CI.
**Solo plan: no se implementa hasta que el responsable lo apruebe.** Diseño en `docs/9bis/07-u11-cierre-transversal.md`.

## Specs
- S1 · «Inventario completo de pantallas y funcionalidades.»
- S2 · «Auditoría integral de UX/UI.»
- S3 · «Responsive en todos los dispositivos previstos.» Tamaños: S6 de `fase-9bis-rediseno-ux.md`.
- S4 · «Accesibilidad y zoom real del navegador al 200 %.»
- S5 · «Validación de los circuitos completos de ADMIN y FAMILIA.»
- S6 · «Pruebas integrales con backend y PostgreSQL reales y datos sintéticos.»
- S7 · «Simulación completa de una temporada deportiva.»
- S8 · «Inventario consolidado de errores y deuda técnica pendiente.»
- S9 · «Criterios definitivos de aceptación y cierre de Fase 9-BIS.»
- S10 · Límites: «Presentame el plan de U11 antes de implementarlo.» «No actives banderas en producción, no despliegues ni inicies Fase 10.»

## Tasks
- [x] P0 · S1 a S10 · inline · Diseño y plan. Evidencia en L2
- [ ] U11.0 · S6, S8 · inline · Pruebas que dependen del año. Espera aprobación
- [ ] U11.1 · S1, S2, S3, S4, S8 · Entorno, datos y auditoría. Revisión del responsable
- [ ] U11.2 · S2, S4 · Estados comunes, títulos de pestaña y error inesperado
- [ ] U11.3 · S2, S3, S4 · Correcciones de responsive y accesibilidad. Revisión visual
- [ ] U11.4 · S5, S6 · Circuitos C1 a C10 en la CI, Firefox y WebKit
- [ ] U11.5 · S7 · Simulación de la temporada
- [ ] U11.6 · S8, S9 · Matriz final, verificación, documentación y aprobación

## Log
### L1 — 2026-12-27 — Pedido
Textual:
> Una vez integrado, prepará el diseño y la planificación de U11, incluyendo:
>
> - Inventario completo de pantallas y funcionalidades.
> - Auditoría integral de UX/UI.
> - Responsive en todos los dispositivos previstos.
> - Accesibilidad y zoom real del navegador al 200 %.
> - Validación de los circuitos completos de ADMIN y FAMILIA.
> - Pruebas integrales con backend y PostgreSQL reales y datos sintéticos.
> - Simulación completa de una temporada deportiva.
> - Inventario consolidado de errores y deuda técnica pendiente.
> - Criterios definitivos de aceptación y cierre de Fase 9-BIS.
>
> Presentame el plan de U11 antes de implementarlo.
>
> No actives banderas en producción, no despliegues ni inicies Fase 10.

### L2 — 2026-12-27 — Relevamiento para el plan
Solo lectura del código y pruebas en copias descartables.
- **Inventario:** desde `frontend/src/app/routes.tsx` (35 rutas de ADMIN, 15 de FAMILIA) y 184 operaciones en los controladores.
- **Zoom:** Playwright con el Chromium completo (`channel: 'chromium'`) y un perfil con `partition.default_zoom_level.x = ln 2 / ln 1,2` abre las páginas al 200 %: `devicePixelRatio` 2 y 640 px de ancho en una ventana de 1280. `chromium-headless-shell` ignora la preferencia.
- **Reloj:** `libfaketimeMT` con `FAKETIME="+36d"` y `FAKETIME_DONT_FAKE_MONOTONIC=1` adelanta Java 21 y PostgreSQL a la vez, sin instalar nada en el sistema. Con fecha de febrero de 2027 pasan 84 de 85 pruebas de diez clases de base de datos. Falla `RevisionDocumentoDbTest.esperaDeBloqueoAcotadaNoCambiaNada`, y `CargaDocumentalHttpDbTest` no terminó en 17 minutos. Causa sin confirmar.
- **E1:** `documentos-apto-fisico.real.spec.ts:155` compara el año con 2026, pero `ReglaVigenciaApto` confirma 2026 y 2027.
- **Decisiones pendientes:** las cuatro del diseño.
