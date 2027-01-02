# U11 · Cierre transversal de la Fase 9-BIS
Rama del plan `docs/9bis-u11-plan`, desde `origin/main` `bdc979d` · entrega `ask-on-risk`, un PR por unidad · pruebas: `./mvnw test`, `-Pdb-tests`, `npm test`, E2E reales con `.github/scripts/frontend-e2e.sh` y CI.
Plan aprobado (L3). Diseño en `docs/9bis/07-u11-cierre-transversal.md`.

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
- S11 · U11.0: «Corregir las pruebas dependientes del cambio de año.» «Revisar toda la suite buscando dependencias de fechas que puedan provocar fallos futuros.» «Utilizar relojes controlados y datos de prueba deterministas.» «Investigar la prueba que falló con febrero de 2027 y la clase de carga documental que no terminó.» «Comprobar el funcionamiento durante cambios de temporada.» «No debilitar la cobertura ni modificar reglas de negocio para hacer pasar las pruebas.»
- S12 · Navegadores: «Incorporar Chromium, Firefox y WebKit en la validación. Documentar las diferencias entre motores y las limitaciones respecto de dispositivos físicos y Safari real.»
- S13 · Defectos: «Autorizo corregir defectos bloqueantes y de severidad alta, tanto de frontend como de backend, mediante PR independientes.» «Los cambios de contratos, permisos, migraciones o reglas de negocio requieren mi aprobación previa.» «Clasificar y documentar los defectos medios y bajos para decidir su tratamiento.»
- S14 · Validación integral: la lista textual de L3, punto 5.
- S15 · Integración: «implementar e integrar U11.0 mediante merge commit cuando todos los controles obligatorios estén aprobados.» «Verificá la CI de main después de cada integración.» «Posteriormente, avanzá hasta el primer punto de revisión previsto en el plan de U11, respetando las autorizaciones de integración correspondientes.» «No actives banderas en producción, no despliegues ni comiences Fase 9-TER o Fase 10.»
- S16 · #194: «Autorizo integrar #194 mediante merge commit cuando toda la CI esté en verde y verificar posteriormente la CI de main.»
- S17 · M7: «Apruebo agregar el nombre y apellido del deportista a la respuesta de la API.» «Mantener el aislamiento por familia y escuela, sin incorporar datos personales adicionales innecesarios.» «Actualizar OpenAPI y las pruebas correspondientes.»
- S18 · M15: «Autorizo corregirlo mediante un PR independiente.» «Utilizar America/Argentina/Buenos_Aires para las fechas de negocio.» «Preservar los instantes históricos y la coherencia de auditoría.» «Revisar todas las operaciones afectadas por el cambio.» «Probar especialmente cambios de día, mes, año y temporada.» «Verificar el comportamiento con el servidor configurado en UTC.» «Si requiere migraciones o cambios adicionales de contrato, consultame previamente.»
- S19 · M14: «Ocultarlos en navegación, inicio, fichas y accesos relacionados.» «Mantener las protecciones del backend y el tratamiento adecuado de accesos directos por URL.»
- S20 · M17: «Apruebo planificar una unidad independiente antes de producción, fuera de U11.» «Debe contemplar verificación de identidad, reautenticación, auditoría, invalidación del factor anterior, revocación de sesiones cuando corresponda y prevención de abusos.» «Presentame el diseño de seguridad antes de implementarlo.»
- S21 · Medios y bajos: «Autorizo corregir los 13 medios y 11 bajos propuestos.» «B13: aclarar la diferencia entre deportistas activos y deportistas con datos de temporada.» «B14: revisar la duplicación de competencias pendientes, distinguiendo correctamente competencias y respuestas individuales de hermanos.» «Mantener B12 como pendiente obligatorio de Fase 10 y registrar los demás en la deuda técnica.»
- S22 · Ejecución: «Avanzá con U11.2 y U11.3 hasta el segundo punto de revisión visual previsto.» «Priorizá los cuatro hallazgos altos.» «No debilites pruebas ni reduzcas cobertura para resolver fallos.» «Autorizo commits, publicación y apertura de los PR necesarios.»
- S23 · Entrega y límites: «Prepará una demo navegable y comparativas antes/después para mi revisión visual.» «No integres los PR funcionales de U11.2 y U11.3 sin mi aprobación.» «No avances con U11.4, Fase 9-TER ni Fase 10.» «No actives banderas en producción ni despliegues.»
- S10 · Límites: «Presentame el plan de U11 antes de implementarlo.» «No actives banderas en producción, no despliegues ni inicies Fase 10.»

- S24 · «Registrá en el ROADMAP la adecuación reglamentaria 2027, después de U11 y antes de producción. Todavía no la diseñes ni implementes.»
- S25 · «No avances con U11.4 hasta que revisemos M14 y M17.» «No actives banderas ni despliegues.»

- S26 · M14, contrato: «Apruebo M14 y la ampliación del contrato mediante GET /api/modulos». «Endpoint exclusivamente autenticado.» «Devolver únicamente los módulos y capacidades correspondientes al rol y escuela de la sesión.» «No exponer configuraciones internas innecesarias.» «Mantener todas las autorizaciones y protecciones del backend.» «Evitar consultas redundantes, N+1 y sondeos periódicos.» «Garantizar el aislamiento de la caché entre usuarios, roles y escuelas.» «Ante un error de consulta, evitar habilitar acciones cuya disponibilidad no se pudo comprobar.»
- S27 · M14, comportamiento: «Si no hay información disponible, ocultar el módulo.» «Si existen datos históricos cuya consulta está permitida, mantenerlos en solo lectura con un aviso claro.» «Eliminar accesos, acciones, filtros y contadores incompatibles con el estado del módulo.» «Contemplar navegación, inicio, fichas, formularios y accesos directos por URL.» «Evitar que el usuario descubra al enviar un formulario que la funcionalidad está deshabilitada.» «Corregí los tres casos identificados en ADMIN y verificá nuevamente FAMILIA.» «Actualizá OpenAPI, documentación y pruebas.»
- S28 · Foco del login, PR independiente: «Reproducir primero el defecto con una prueba permanente.» «Garantizar que el foco se dirija al primer campo inválido.» «Evitar mensajes de error obsoletos o contradictorios.» «Verificar ambos accesos y la navegación mediante teclado.»
- S29 · Áreas táctiles de #199: «Medí el problema real en navegador, incluyendo celular y zoom al 200 %.» «Si se confirma, autorizo corregirlo con pruebas de regresión, manteniendo los objetivos táctiles mínimos de 44 px.»
- S30 · Auditoría: «Revisá la clasificación de los hallazgos.» «M14 no debe figurar como completamente resuelto mientras existan casos pendientes en ADMIN.» «Detallá también las limitaciones de M6 y evaluá qué correcciones corresponden a esta unidad.»
- S31 · M17: «Mantener únicamente el diseño documentado.» «No autorizo todavía su implementación, migraciones ni cambios de contrato relacionados con M17.»
- S32 · Ejecución: «Autorizo publicar el commit documental 49b6234 mediante el PR correspondiente y crear los commits y PR necesarios para los cambios autorizados.» «Los mensajes de commit deben estar en español.» «No debilites pruebas ni reduzcas cobertura.» «Prepará una demo navegable con módulos habilitados, deshabilitados, datos históricos y errores de lectura para ambos roles.» «Esperá mi aprobación antes de integrar los nuevos PR.» «No avances con U11.4, adecuación reglamentaria 2027, Fase 9-TER ni Fase 10.» «No actives banderas en producción ni despliegues.»

## Tasks
- [x] P0 · S1 a S10 · inline · Diseño y plan. Evidencia en L2
- [x] U11.0 · S11, S15 · inline · Pruebas que dependen de la fecha. PR #193, merge `071560e` (L4, L5)
- [x] U11.1 · S1, S2, S3, S4, S8, S12, S14 · inline · Entorno, datos y auditoría (L5). Aprobada (L6). PR #194, merge `1c9a184`
- [x] U11.2a · S13, S22 · inline · Los cuatro altos: A1, A2, A3 y A4. PR #195 (`774249f`), merge `ee5a4bc` (L7, L16). Risk: item 3 (`useSubmitFeedback` actúa sobre todos los formularios)
- [x] U11.2b · S21 · inline · Estados comunes: M3, M4, M5, M11 y M13. Commit `3f2c8c2`, PR #197, merge `b0d37c0` (L8, L16). Risk: item 3 (piezas de error y avisos compartidos por pantallas existentes)
- [x] U11.2c · S21 · inline · Aviso de cambios sin guardar: M6 (L9). PR #198, merge `3041b20` (L16). Risk: item 3 (formularios existentes ahora preguntan antes de salir)
- [x] U11.3a · S21 · inline · Responsive y accesibilidad: M1, M2, M10, M12, B3, B4 y B10 (L10). PR #199, merge `da315ea` (L16). Risk: item 3 (estilos y componentes compartidos)
- [x] U11.3b · S21 · inline · Textos y navegación: M8, M9, B1, B2, B5 a B9, B11, B13 y B14 (L12). PR #200, merge `e775204` (L16). Risk: item 3 (bandeja, paginación y pendientes compartidos)
- [x] U11.3c · S17, S19 · inline · M7 y M14. Cierra U11.3: demo, comparativas y revisión visual (S23) (L13; commits 95d907f y c889f3b). PR #201, merge `8d70901` (L16). Risk: item 2 (nombre y apellido en una respuesta de la API), item 3 (menú e inicio compartidos)
- [x] M15 · S18 · delegada (paralela a U11.2a, superficie de backend) · Fecha de negocio en Argentina, PR propio desde `main`. PR #196, merge `196d90f` (L7, L16). Risk: item 5 (conexiones a la base)
- [ ] M17-D · S20 · inline · Diseño de seguridad, sin implementar. Propuesta en `docs/9bis/10-m17-recuperacion-segundo-factor.md`, a la espera de revisión
- [x] R2027 · S24 · inline · Registrar en el ROADMAP la adecuación reglamentaria 2027, sin diseñarla (L16)
- [x] M14-P · S25 · inline · Propuesta definitiva de módulos deshabilitados para los dos roles. Presentada en `docs/9bis/11-m14-modulos-deshabilitados.md`, aprobada (L17)
- [x] M14-B · S26, S32 · delegada · `GET /api/modulos`: estado por módulo según rol, escuela y familia. Rama `feat/9bis-m14-modulos-api` · commit `1d9e5fa` · PR #205, merge `64a255e`
- [x] M14-F · S27, S32 · delegada (mismo writer que M14-B) · Portales de ADMIN y FAMILIA según ese estado. Rama `feat/9bis-m14-modulos-portales`, apilada sobre M14-B · commit `94bc118` · PR #206, merge `b3ae07e`
- [x] LOGIN · S28 · inline · Foco tras un ingreso rechazado. Rama `fix/9bis-u11-foco-login` · commit `00137a8` (RED 7 fallos; GREEN, 2694/2694) · PR #203, merge `48d59e2`
- [x] TACTIL · S29 · inline · Medir y, si se confirma, corregir las áreas táctiles de participaciones. Rama `fix/9bis-u11-areas-tactiles` · commit `e94b498` (RED en ficha y vínculos; GREEN, E2E 11/11 y 2685/2685) · PR #204, merge `97c48fb`
- [x] AUD · S30, S31 · inline · Reclasificar hallazgos y detallar M6 · `docs/9bis/08-u11-hallazgos.md` y `11-m14-modulos-deshabilitados.md`
- [x] DEMO · S32 · inline · Demo navegable de M14 para ambos roles · demo local en `~/banfield-patin-evidencias/9bis/u11/demo/`, sin integrar
- [x] OBS-207 · L18 · inline · Integrar #207 y cerrar las observaciones de #203, #205 y #206. Commits `d5b6d29` (#203), `9b3460d` (#205), `8a8ed25` y `f107406` (#206); auditoría en PR #208 (`d83dba2`), integrado en `5a408d7` (L18, L19). Risk: item 5 (dependencias, #208); el resto, ninguno
- [x] PLANT-ACC · L19, L22 · Acceso de ADMIN a las plantillas con competencias deshabilitadas (`m14-acceso-plantillas.md`) · PR #209, merge `076a950`
- [ ] CONEXION · L22 · Plantillas sin conexión (`m14-plantillas-sin-conexion.md`) · PR propio, sin integrar hasta su aprobación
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

### L3 — 2026-12-27 — Aprobación del plan
Textual:
> Apruebo el plan de U11 y las cuatro recomendaciones, con las siguientes condiciones.
>
> 1. U11.0 — Prioridad inmediata
>
> Autorizo comenzar inmediatamente.
>
> - Corregir las pruebas dependientes del cambio de año.
> - Revisar toda la suite buscando dependencias de fechas que puedan provocar fallos futuros.
> - Utilizar relojes controlados y datos de prueba deterministas.
> - Investigar la prueba que falló con febrero de 2027 y la clase de carga documental que no terminó.
> - Comprobar el funcionamiento durante cambios de temporada.
> - No debilitar la cobertura ni modificar reglas de negocio para hacer pasar las pruebas.
>
> 2. Landing pública
>
> Crear una fase independiente denominada Fase 9-TER, posterior a U11 y anterior a Fase 10.
>
> Registrar su alcance preliminar en el ROADMAP, sin implementarla todavía. Tendrá su propio proceso de diseño, prototipado y aprobación visual.
>
> 3. Navegadores
>
> Incorporar Chromium, Firefox y WebKit en la validación.
> Documentar las diferencias entre motores y las limitaciones respecto de dispositivos físicos y Safari real.
>
> 4. Defectos
>
> Autorizo corregir defectos bloqueantes y de severidad alta, tanto de frontend como de backend, mediante PR independientes.
>
> Los cambios de contratos, permisos, migraciones o reglas de negocio requieren mi aprobación previa.
>
> Clasificar y documentar los defectos medios y bajos para decidir su tratamiento.
>
> 5. Validación integral
>
> Asegurar que U11 contemple:
>
> - Títulos individuales por pantalla.
> - Manejo global de errores inesperados.
> - Estados de carga, vacío, error y recuperación.
> - Accesibilidad, navegación por teclado y lector de pantalla.
> - Zoom real al 200 %.
> - Responsive y orientación horizontal y vertical.
> - Conservación de formularios y filtros cuando corresponda.
> - Circuitos completos de ADMIN y FAMILIA.
> - Simulación de una temporada deportiva completa con datos sintéticos.
> - Validación de módulos habilitados y deshabilitados en entornos aislados.
> - Consolidación de deuda técnica y pendientes de producción, incluyendo R1.
>
> Autorizo publicar el plan documental e implementar e integrar U11.0 mediante merge commit cuando todos los controles obligatorios estén aprobados.
>
> Verificá la CI de main después de cada integración.
>
> Posteriormente, avanzá hasta el primer punto de revisión previsto en el plan de U11, respetando las autorizaciones de integración correspondientes.
>
> Cumplí ODD, verificación independiente, RDD y CI.
>
> No actives banderas en producción, no despliegues ni comiences Fase 9-TER o Fase 10.

### L4 — 2026-12-28 — U11.0: pruebas que dependen de la fecha
**Método.** Se corrieron las suites completas con otra fecha, además de buscar en el código las lecturas del reloj y los años fijos.

| Suite | Fechas | Resultado antes de corregir |
| --- | --- | --- |
| Backend normal (2401) | 31/12/2026 22:30 y 15/07/2031 21:30 | Todo en verde |
| Backend con base (934; `V5OperacionDbTest` corre solo en la CI, necesita Docker) | 31/12/2026 22:30, 29/02/2028 y 15/07/2031 21:30 | Fallan 8 pruebas de 3 clases, en 2028 y en 2031 |
| Frontend (2575) | 31/12/2026 22:30, 29/02/2028 y 15/07/2031 | Fallan 4 pruebas desde 2028 |
| E2E reales | 1/1/2027 y 1/1/2028 | `documentos-apto-fisico` falla en ambos años; `presentacion-federativa` se omite |

**Corregido.**
- `V41CompetenciaDbTest`, `ConsolidadoRuntimeDbTest` y `ListaBuenaFeRuntimeDbTest`: tenían límites de confirmación en 2027. Usan una temporada fija y lejana (`ANIO`, 2090), porque la base compara con su propio reloj.
- Frontend: `src/test/setup.ts` hace que todas las pruebas empiecen el mismo día. El reloj avanza y los temporizadores siguen siendo reales.
- `documentos-apto-fisico` y su par con la carga apagada: la emisión era el 1 de marzo del año en curso, una fecha futura en enero y febrero. El aviso provisional se espera según las temporadas confirmadas, 2026 y 2027.
- `presentacion-federativa`: ya no se omite. Si falta el formulario oficial del año, `frontend-e2e.sh` le da al backend una copia de prueba del último. El formulario oficial de 2027 sigue pendiente antes de producción.
- `deportistas-datos-deportivos`: sus temporadas fijas coincidían con las que otras pruebas calculan desde el año en curso.

**Las dos pruebas trabadas en febrero de 2027.** No era un defecto de la aplicación: con `libfaketime` no se cumplen `lock_timeout` ni `statement_timeout` de PostgreSQL, y pasa igual con una tabla suelta. Con un corrimiento de reloj propio, `RevisionDocumentoDbTest` pasa completa y `CargaDocumentalHttpDbTest` termina en menos de dos minutos, 122 de 122.

**Después de corregir.** Backend con base: las 17 clases tocadas o relacionadas pasan el 20/12/2027, después de los límites viejos. Frontend: 2575 en verde en 2031. E2E el 1/1/2027: los tres shards, 335 en verde (más una medición de volumen que solo corre a pedido); en 2028, aptos, documentos y presentación federativa.

**Cambio de temporada.** La noche del 31/12 (ya 1/1 en UTC) y el 1/1 pasan el backend y los E2E. Las reglas del último día ya tenían pruebas propias (`AptoFisicoDbTest`, `ReglaVigenciaAptoTest`, `VigenciaAptoAlineadaConV38Test`).

**Reglas sin cambios.** Solo se modificaron pruebas y el script de E2E. Hallazgo nuevo para el inventario: E13.

**Verificación independiente** (`871f320..d08da07`): sin bloqueantes. Se corrigieron el reloj del frontend, que quedaba congelado, y dos imprecisiones de este registro y de E13. Queda anotado que `frontend/e2e/manual/extension.seed.ts`, una herramienta manual, exige estar en 2026 hasta tener los formularios de 2027.

### L5 — 2026-12-27 — U11.0 integrada y U11.1 terminada
**Integración.** #192 (`61b751c`) y #193 (`071560e`) con merge commit, 18 controles verdes en cada PR y `main` 9/9 después de cada uno. RDD de U11.0 consentida: fiabilidad, aprobada (`review-6f4e2b71a96a1d5a`), con una sugerencia que quedó en B18.

**U11.1.** No cambia la aplicación. Agrega `frontend/e2e/manual/club.seed.ts`, que crea un club sintético desde la API (se usa con `E2E_SEMILLA=club.seed.ts` y `playwright.manual.config.ts`), y `docs/9bis/08-u11-hallazgos.md`. Resultado: 0 bloqueantes, 4 altos, 17 medios y 18 bajos. E2E locales con registro de accesos: 163, 165 (1 omitida, la medición de volumen) y 7 en verde; 163 de las 184 operaciones se usan con éxito.

**Mediciones descartadas.** Las primeras capturas del tema oscuro usaban la clave equivocada y salían claras: se repitieron. El inventario inicial no resolvía las rutas escritas como constantes: se rehízo y son 184, sin repetidas.

**Decisiones que se piden.** M7 (campo nuevo en la API), M15 (zona horaria de la conexión), M14 (módulos apagados a la vista de FAMILIA), M17 (pantalla para reiniciar el segundo factor) y el alcance de medias y bajas.

**Siguiente paso.** Revisión del responsable. U11.2 no empieza antes.

### L6 — 2026-12-28 — Aprobación de U11.1 y de las cinco propuestas
Textual:
> Apruebo la auditoría U11.1 y las cinco propuestas con las siguientes condiciones.
>
> Autorizo integrar #194 mediante merge commit cuando toda la CI esté en verde y verificar posteriormente la CI de main.
>
> 1. M7 — Solicitudes de incorporación
> Apruebo agregar el nombre y apellido del deportista a la respuesta de la API. Mantener el aislamiento por familia y escuela, sin incorporar datos personales adicionales innecesarios. Actualizar OpenAPI y las pruebas correspondientes.
>
> 2. M15 — Zona horaria
> Autorizo corregirlo mediante un PR independiente. Utilizar America/Argentina/Buenos_Aires para las fechas de negocio. Preservar los instantes históricos y la coherencia de auditoría. Revisar todas las operaciones afectadas por el cambio. Probar especialmente cambios de día, mes, año y temporada. Verificar el comportamiento con el servidor configurado en UTC. Si requiere migraciones o cambios adicionales de contrato, consultame previamente.
>
> 3. M14 — Módulos deshabilitados
> Ocultarlos en navegación, inicio, fichas y accesos relacionados. Mantener las protecciones del backend y el tratamiento adecuado de accesos directos por URL.
>
> 4. M17 — Recuperación del segundo factor
> Apruebo planificar una unidad independiente antes de producción, fuera de U11. Debe contemplar verificación de identidad, reautenticación, auditoría, invalidación del factor anterior, revocación de sesiones cuando corresponda y prevención de abusos. Presentame el diseño de seguridad antes de implementarlo.
>
> 5. Hallazgos medios y bajos
> Autorizo corregir los 13 medios y 11 bajos propuestos. Incluí también B13 (aclarar la diferencia entre deportistas activos y deportistas con datos de temporada) y B14 (revisar la duplicación de competencias pendientes, distinguiendo correctamente competencias y respuestas individuales de hermanos). Mantener B12 como pendiente obligatorio de Fase 10 y registrar los demás en la deuda técnica.
>
> 6. Ejecución de U11
> Avanzá con U11.2 y U11.3 hasta el segundo punto de revisión visual previsto. Priorizá los cuatro hallazgos altos. No debilites pruebas ni reduzcas cobertura para resolver fallos. Autorizo commits, publicación y apertura de los PR necesarios. Cumplí ODD, verificación independiente, RDD y CI según corresponda. Prepará una demo navegable y comparativas antes/después para mi revisión visual. No integres los PR funcionales de U11.2 y U11.3 sin mi aprobación. No avances con U11.4, Fase 9-TER ni Fase 10. No actives banderas en producción ni despliegues.

**Decisiones de ejecución.** #194 integrado (`1c9a184`) con 18/18. PR apilados en el orden de las tareas (la CI corre en todos). A4 pasa de U11.3 a U11.2a para cerrar juntos los cuatro altos. M16 está entre los 13 medios pero pertenece a U11.4, que no está autorizada: queda pendiente. M15 no se integra sin aprobación.

### L7 — 2026-12-28 — U11.2a y M15
**U11.2a (#195, `774249f`).** Título de pestaña por pantalla y salida ante un error inesperado (A1, A2); vista y foco al motivo del rechazo (A3); «Soy yo: {nombre}» (A4). RED observado (6 pruebas y 2 archivos de prueba sin implementación), GREEN, lint y tipos limpios. La CI falló en el shard 1 porque el E2E de «Mis datos» buscaba el nombre viejo; corregido en `774249f`, 18/18 en verde.

**M15 (#196).** `SET TIME ZONE` por conexión, validaciones de fecha en hora argentina y pool de resolución con la misma zona. Sin migraciones ni cambios de contrato. RED 6/6 en UTC y 2/2 con base a las 22:30 del 31/12/2027; suite normal 2407 sin fallos; base 1475 con 11 errores de `V5OperacionDbTest` por falta de Docker local (pasa en la CI). Verificación independiente: aprobada, sin bloqueantes; 99 pruebas con base y 49 sin base, y fallan al revertir la corrección. Comprobación puntual del padre en verde. Se precisó en la documentación la columna de Flyway.

**RDD pendiente.** `assess` da riesgo alto en U11.2a (ruta de autenticación, 479 líneas) y en M15 (ítem 5, 297 líneas). El consentimiento se pide al llegar al punto de revisión.

### L8 — 2026-12-28 — U11.2b
M3: mientras carga otra temporada no se muestran los datos de la anterior. M4: aviso con «Reintentar» si no se pueden leer las opciones de un filtro. M5: una pieza común de falla de lectura, sin reintento cuando no hay permiso, y título en las vistas que cargan o fallan. M11: «Está todo al día» exige algún deportista activo. M13: aviso fijo en las pantallas de ADMIN de un módulo apagado; sin temporada activa no se afirma nada sobre empadronamiento. RED observado en M3 y M11; frontend 2606 pruebas con 1 fallo, una prueba que ahora encontraba dos veces el texto del módulo apagado y quedó apuntando al error del envío. E2E reales en local: 163, 165 (1 omitida) y 7 en verde. `assess`: riesgo medio, sin RDD.

**Desviación.** No se creó la pieza de lista vacía que proponía M5: las listas vacías ya se explican. El «sin reintento» del detalle de una responsabilidad era un falso positivo de la auditoría.

### L9 — 2026-12-28 — U11.2c
El aviso que ya usaban las altas de deportista y tutor (`useUnsavedChangesGuard`) cubre ahora competencia, familia nueva, invitación, aranceles, contacto, solicitud de incorporación, responsabilidad, corrección (alta y reenvío) y apto. RED 9/9 antes de implementar; las dos pruebas de reenvío se agregaron junto con el cambio. Se corrigió que los campos del alta de solicitud no marcaban el formulario como modificado. Frontend 2615 de 2615; con los dos reenvíos, las carpetas de solicitudes y correcciones 61 de 61, tipos y lint limpios. Dos pruebas que salían de un formulario a medio completar ahora confirman «Descartar y salir», con las mismas verificaciones. No lleva aviso la corrección del tipo de responsabilidad (un solo desplegable). Límite conocido: el botón Atrás del navegador no se intercepta, igual que antes.

### L10 — 2026-12-28 — U11.3a
Cambios de estilo sin una prueba unitaria que pueda fallar antes: la evidencia son los guiones de la auditoría y capturas sobre el club sintético con la misma fecha (`u11/despues`). M1: `solapes.mjs` sin superposiciones. M10: `objetivos.mjs` sin enlaces ni botones de menos de 44 px de alto (quedan las entradas de archivo ocultas, de 1 px). M2: el nombre entra completo a 320, 360 y 390. B3: las barras de los cuatro formularios quedan a 20 px (la causa era `m-0` sobre `space-y`; también en datos deportivos). B10: sombra del lado donde hay más pestañas. M12: con colores forzados solo la pestaña elegida queda subrayada y los botones llenos conservan borde. B4: los títulos que reciben foco desde la aplicación no dibujan recuadro. Frontend 2617 de 2617, tipos y lint limpios.

### L11 — 2026-12-28 — Verificación independiente de U11.2 y corrección (3d748c9)
Verificador sobre `origin/main..8f65cb5`: cuatro bloqueantes. B1 (dos formularios sin guardar impedían salir), B2 (el código del segundo factor perdía el foco; además `reset` nunca se lo devolvía), B3 (el texto de módulo apagado quedaba tapado), B4 (pantallas de ADMIN ofrecían reintentar un 403 y dos no nombraban la falta de conexión). Un lote de corrección en la rama de U11.2c, con el aviso fuera del formulario incluido (`data-feedback-scope`, observado en competencias). Recheck limitado a los cuatro: resueltos, sin pruebas debilitadas. Las dos pruebas que pedían «Reintentar» ante un 403 ahora exigen que no esté y prueban el reintento con error de servidor o de red. Anotado sin corregir: «Mis datos» y el alta y edición de adultos de FAMILIA no avisan cambios sin guardar (M6 no los nombraba). La rama U11.3a incorpora la corrección por merge: 2663 de 2664 con la máquina cargada; el archivo que falló pasa solo (13/13). Risk: item 3 (gancho de envío, aviso de cambios y pieza de error compartidos).

### L12 — 2026-12-28 — U11.3b
M8: una dirección sin tipo muestra todas las solicitudes habilitadas. M9: acciones y recursos con palabras claras; el identificador queda detrás de «Ver identificador». B1, B2, B11 y B8 según la propuesta (B8 con enlace a la ficha). B5: las altas dicen «Alta», las ediciones «Edición» y los documentos de un adulto tienen menú y ruta. B6: ningún «Volver» lleva flecha y «Tutores por verificar» ofrece volver a esa lista. B7: el portal de familia dice «adulto» (ADMIN sigue diciendo «tutor»). B9: una competencia cancelada no cuenta «Sin responder». B13: el panel aclara que solo cuenta a quienes tienen datos en la temporada. B14: la competencia se lista solo en su tarjeta, que nombra por quién falta responder; «Tus pendientes» suma las respuestas en una línea con enlace. El contador del menú sigue contando respuestas (una por deportista). Las pruebas que fijaban los textos y comportamientos anteriores se actualizaron; 2666 de 2666, tipos y lint limpios. Los E2E reales se corren en la CI.

### L13 — 2026-12-28 — U11.3c
M7: el listado de solicitudes de incorporación devuelve el nombre y apellido declarados, con el mismo cruce por escuela y familia que el detalle; nulos cuando la solicitud ya se resolvió. Solo se agregan esos dos campos; la prueba contra la base fija el conjunto exacto de claves y el aislamiento entre familias (RED 1 de 36, luego 36 de 36; contrato OpenAPI y solicitudes 2401 sin fallos). M14: no hizo falta un dato nuevo de la API. El portal pregunta a cada módulo por su propio listado y oculta menú, tarjetas del inicio y botones de corrección cuando responde que está apagado; ante otro fallo conserva la entrada. Son hasta tres lecturas adicionales al entrar al portal, y solo se conserva el sí o no. El acceso directo por dirección sigue explicando la situación; el backend no cambia. Las pruebas del menú completo ahora encienden los módulos y las que enumeran lecturas suman las tres consultas. Frontend 2671 de 2671, tipos y lint limpios.

### L14 — 2026-12-29 — Verificación de U11.3, comparativas y cierre de A3
**Verificación independiente de U11.3.** Cinco bloqueantes (prueba E2E del portal frente a las lecturas de módulos, casilla de 20 px, título «tutor», foco perdido al paginar y módulo apagado que reaparecía), corregidos en `129f7ff`; el recheck los dio por resueltos y la prueba de módulos se reforzó en `4f8bda9`.
**Comparativas.** Encontraron dos defectos que las pruebas no veían: con un conflicto o un resultado sin confirmar el aviso no recibía el foco porque el botón quedaba deshabilitado (`1c68f93`, RED 2/2) y una categoría larga se cortaba letra por letra en empadronamiento (`0ccc6fb`, diseño; evidencia en la captura M1 y `solapes.mjs` sin superposiciones en 16 anchos). Verificación independiente de ambos: aprobada, sin bloqueantes; suite 2677/2677.
**Alcance restante de A3.** El verificador señaló que «Mis datos» mostraba el rechazo fuera del formulario. El barrido encontró lo mismo en otros adultos, tutores por verificar, gestión y alta de solicitudes de incorporación, resolución de solicitudes, convocados, encabezado de la lista y carga del apto (`58fc160`, 19 pruebas en RED antes; 2679/2679, tipos y lint limpios). No cambia el código común. Risk: none.
**Notas sin corregir.** Un aviso posterior en un formulario cuyo botón sigue deshabilitado tomaría el foco hasta el primer clic o tecla (ningún formulario actual llega a ese caso).


L15 (29/12/2026): cuatro revisiones (RDD) consentidas, aprobadas y reconocidas, sin hallazgos bloqueantes. 1) `#195`, hasta `774249f`. 2) `#196` (M15), hasta `4741443`; su sugerencia (una prueba que no podía fallar) se corrigió en `1a70f9f`. 3) `0d20d04..3d748c9` (segundo factor y avisos); dos pruebas faltantes en `97bc291`; la observación sobre `MfaCodeForm` no aplica: su único consumidor sube `resetSignal` ante cualquier error. 4) `f1588b3..97bc291` (M7 y módulos deshabilitados); falta una prueba del botón de corrección de adultos, agregada en este commit. La porción `774249f..d04f880` superó el presupuesto de contexto de los revisores y se partió; `774249f..0d20d04`, `3d748c9..d04f880` y `d04f880..f1588b3` son de riesgo medio bajo el presupuesto y quedaron sin revisión propia.

### L16 — 2026-12-29 — Aprobación visual e integración de U11.2, U11.3 y M15
Textual:
> Apruebo visualmente U11.2 y U11.3. Estamos en un punto satisfactorio para continuar avanzando.
>
> Autorizo integrar los siete PR mediante merge commit.
>
> - Primero #196.
> - Después #195 → #197 → #198 → #199 → #200 → #201.
> - Verificá las dependencias y la CI de main después de cada integración.
> - Investigá cualquier regresión antes de continuar.
>
> Mantené ODD, RDD, verificación independiente y CI.
>
> Una vez integrado todo:
>
> 1. Presentame el diseño de recuperación del segundo factor (M17), incluyendo riesgos y alternativas. No lo implementes todavía.
>
> 2. Presentame la propuesta definitiva para los módulos deshabilitados (M14), contemplando ambos roles, navegación, accesos directos y permisos.
>
> 3. Informame qué hallazgos de U11.1 quedaron resueltos, cuáles siguen pendientes y cuáles se trasladaron a deuda técnica.
>
> 4. Registrá en el ROADMAP la adecuación reglamentaria 2027, después de U11 y antes de producción. Todavía no la diseñes ni implementes.
>
> 5. Actualizá ROADMAP, ODD y Engram.
>
> No avances con U11.4 hasta que revisemos M14 y M17.
> No actives banderas ni despliegues.

**Integración.** En el orden pedido, con merge commit y redirigiendo cada PR apilado a `main` tras comprobar que aportaba solo sus commits. CI de `main` 9/9 después de cada uno: `196d90f`, `ee5a4bc`, `b0d37c0`, `3041b20`, `da315ea`, `e775204` y `8d70901`. El árbol final (`8a1f075`) coincide con la prueba de merge de las ramas aprobadas. Sin banderas ni despliegue.

**Observaciones de la revisión automática** (cuatro, sin resolver en los PR). Ya corregidas y con prueba: botón bloqueado sin foco al aviso (#195) y doble aviso al salir de la ficha (#198). Abiertas: tras un ingreso rechazado, el reintento con un campo inválido enfoca el aviso anterior (#195, regresión confirmada con una prueba temporal, no conservada); áreas táctiles superpuestas unos 7 px en las participaciones de la ficha (#199, calculado, sin medir). Ninguna pierde ni expone datos: se registran sin corregir y no frenaron la integración.

### L17 — 2026-12-30 — Aprobación de M14 y correcciones autorizadas
Textual:
> Apruebo M14 y la ampliación del contrato mediante GET /api/modulos, con las siguientes condiciones.
>
> (El texto completo de las condiciones está citado en S26 a S32.)

**Contrato decidido para cumplir S26 y S27.** Un sí o no por módulo no alcanza: con el módulo apagado hay que distinguir si queda historial consultable. `GET /api/modulos`, sin parámetros, devuelve `{"modulos": {"<clave>": "ACTIVO" | "CONSULTA"}}`. Una clave ausente significa que no se ofrece. `ACTIVO`: bandera encendida. `CONSULTA`: bandera apagada, el backend permite leer y la escuela (o la familia) tiene datos. Solo las claves del rol de la sesión. El historial se comprueba con una consulta de existencia por módulo apagado, filtrada por escuela. Las banderas son de la instalación; no hay configuración por escuela, así que la escuela solo decide el historial. No se relaja ninguna protección: dónde el backend rechaza la lectura con el módulo apagado, el módulo se oculta.

**Entrega.** PR apilados como en U11.2 y U11.3 (estrategia ya usada): M14-F sobre M14-B. Sin integrar ningún PR nuevo hasta la aprobación. Ruta: M14 delegada por el respaldo de contexto del padre; LOGIN y TACTIL inline, son cambios chicos.

**Riesgo.** M14-B: ítem 2 (endpoint autenticado y aislamiento) e ítem 3 (contrato nuevo). Lleva verificación independiente y RDD.

### L18 — 2026-12-30 — Avance de L17
- M14 lo implementó un writer delegado. **No siguió test primero** (lo declaró); como evidencia posterior, sus pruebas nuevas de
  frontend daban 39 fallos contra la base. Revisión del padre: con plantillas encendidas y la carga apagada, ADMIN se enteraba al
  enviar el archivo; corregido con prueba en rojo primero (clave `cargaPlantillas`).
- Táctiles: confirmado en navegador (ficha 7 px, auditoría 12 px, vínculos 4 px). La constante `TOUCH_TARGET` no cambia: solo las
  filas afectadas.
- `gentle-ai review assess`: login alto (ítem 3), M14 alto (ítem 2), táctiles medio sin revisión. Las revisiones requieren el
  consentimiento del usuario; todavía no se pidió.
- Demo navegable local (fuera del repo): `~/banfield-patin-evidencias/9bis/u11/demo/levantar.sh`.
- Risk: login ítem 3; táctiles ninguno; M14 ítems 2 y 3.

### L19 — 2026-12-30 — Verificación independiente
- Primera pasada: S26, S28 y S29 (por lectura) pasan; S27 falla por dos bloqueantes (checklist en consulta que ofrecía
  registrar; confirmar lista con almacenamiento apagado). Corregidos, junto con el inicio de FAMILIA que ofrecía cargar sin
  comprobarlo y la ficha de ADMIN que ocultaba el historial (commits `5317961` y `da8d21d`, rojo observado antes).
- Recheck acotado en `da8d21d`: los cuatro pasan.
- Árbol combinado (M14 + login + táctiles): frontend 2725/2725. Backend `mvnw test` sin fallos.

### L20 — 2026-12-30 — PR abiertos y CI
- #202 (documentos), #203 (login), #204 (táctiles), #205 (M14 API), #206 (M14 portales, base #205) y #207 (`minimatch`).
  Ninguno integrado: esperan aprobación del usuario.
- CI: #207 18/18 en verde. En #202 a #206 falla solo «Auditoría de dependencias», por el aviso GHSA-p9q2-3w37-w9wr publicado
  por npm; lo corrige #207. Al integrarlo hay que incorporar `main` en las otras ramas (sin reescribir historia).
- #206: el primer E2E falló porque el inicio de la familia hace menos lecturas; lista exacta actualizada en `c4b17cc`
  (40/40 en local con los dos specs del portal; CI en verde).
- Pendiente del usuario: consentimiento de `gentle-ai review` para login y M14.

**L21** (30/12, revisiones `gentle-ai review` con consentimiento del usuario; las tres aprobadas y reconocidas)
- #203 `00137a8` (lente reliability): una sugerencia no bloqueante; la prueba del segundo rechazo en
  `login-focus.test.tsx` no distingue el aviso nuevo del anterior. Queda para un cambio aparte.
- #205 `5317961` (risk, reliability): una advertencia no bloqueante; falta probar el resumen de la ficha cuando el rol de la
  aplicación no tiene SELECT sobre la tabla. Los permisos de `f6` y `u22-1` cubren las tablas consultadas.
- #206 `da8d21d` y `c4b17cc` (resilience, reliability): ambas lentes advierten que `ListaSection` muestra «almacenamiento
  no habilitado» sin comprobar que la lectura de módulos terminó. `ModuleRoute` no monta la pantalla si la lectura falla;
  por código, solo podría verse un instante si cambia la cuenta con la pantalla abierta (no se probó en navegador). Sin
  corregir; propuesta: condicionar el aviso a `status === 'ready'` en un cambio aparte.
- #206 `5daa422` (78 archivos) queda **sin revisión RDD**: excede el presupuesto del revisor
  (`lens_context_budget_exceeded`) y partirlo exigiría reescribir historia publicada. Tiene verificación independiente y CI.

### L18 — 2026-12-31 — Aprobación de la demo, integración de #207 y observaciones
Textual:
> Apruebo visualmente la demo de M14 y las correcciones de interfaz presentadas. Conservá los datos actuales de la demo sin volver a sembrar la base de datos.
>
> Autorizo integrar exclusivamente el PR #207 mediante merge commit, siempre que conserve todos los controles en verde. Verificá posteriormente la CI de main.
>
> Actualizá las ramas restantes respetando sus dependencias y comprobá que la auditoría de dependencias quede resuelta.
>
> Antes de integrar los demás PR, quiero cerrar las siguientes observaciones:
>
> 1. PR #203
> Reforzá la prueba para distinguir inequívocamente el aviso anterior del nuevo y verificar el comportamiento del foco.
>
> 2. PR #205
> Agregá la prueba faltante del resumen de la ficha sin permiso de lectura. Verificá también aislamiento por escuela, familia y rol.
>
> 3. PR #206
> Reproducí en navegador la posible aparición incorrecta del aviso «almacenamiento no habilitado», incluyendo cambios de cuenta, respuestas lentas y errores de consulta.
>
> Corregí el comportamiento si corresponde. Diferenciá explícitamente los estados de carga, error y módulo deshabilitado.
>
> 4. Cobertura RDD de #206
> El commit principal 5daa422 comprende 78 archivos y quedó fuera de la revisión nativa por presupuesto.
>
> Evaluá si es posible realizar una revisión focalizada por grupos funcionales, respetando el contrato de Gentle AI, especialmente sobre permisos, aislamiento de caché y disponibilidad de acciones.
>
> No reescribas el historial ni dividas artificialmente los commits para forzar la revisión. Si requiere consentimiento, presentámelo.
>
> 5. Verificación final
> - Repetí la verificación independiente sobre los cambios definitivos.
> - Confirmá la CI completa de cada PR.
> - Actualizá ODD y Engram.
> - Mantené disponible la demo navegable.
>
> Autorizo los commits y publicaciones necesarios para estas correcciones.
>
> No integres todavía #202 a #206.
>
> No avances con U11.4, M17, adecuación reglamentaria 2027, Fase 9-TER ni Fase 10.
>
> No actives banderas ni despliegues.

**#207.** Integrado con merge commit (`b28a3e3`) con 18/18. CI de `main`: 8 de 9 en verde; falló la auditoría por cinco avisos altos de `ws` y `js-yaml` publicados después. Corrección en PR #208 (`d83dba2`, solo dependencias de desarrollo, 18/18), sin autorización de merge todavía.

**#203 (`d5b6d29`).** La prueba distingue el aviso anterior del nuevo como elementos distintos y comprueba el foco; falla con el defecto sembrado.

**#205 (`9b3460d`, head `3864b53`).** Resumen sin permiso de lectura y aislamiento entre deportistas, escuelas y rol. La prueba de permiso falla sin la comprobación. El aislamiento por familia de los datos se apoya en `ModulosHttpDbTest`.

**#206 (`8a8ed25`, `f107406`).** Reproducido en navegador contra la demo, simulando otra identidad y demorando, fallando o recortando `GET /api/modulos`:
- El aviso de almacenamiento no apareció por error en ningún caso.
- Al ingresar otra cuenta desde otra pestaña, mientras se releían los módulos aparecían «No se generan nuevas versiones de la lista» y «La carga de archivos no está habilitada». Con la misma cuenta no se releen.
- Con error de consulta solo se muestra el aviso del portal.
- Corregido: las pantallas afectadas indican que están consultando, y los avisos de módulo apagado aparecen solo con respuesta del servidor. La descripción de `8a8ed25` menciona de más el aviso de almacenamiento; `f107406` lo aclara.

**RDD de `5daa422`.** No se hizo. El commit solo (base `5317961`, 78 archivos) ya había sido rechazado con `lens_context_budget_exceeded`. El contrato 5.3.1 no ofrece selección por rutas (`--focus` solo elige la lente) y armar un candidato parcial equivale a dividir el commit y aprobar un árbol que nunca existió. La evaluación de riesgo es `medium` y `under_budget`, igual que la de los commits nuevos (`c4b17cc..f107406` y `5317961..3864b53`): no corresponde pedir consentimiento. La cobertura sobre permisos, caché y acciones es la verificación independiente, que no es un recibo RDD.

**Verificación independiente.** `#203` y `#205` pasan. `#206` quedó parcial (pantallas sin indicador de consulta) y pasó en la segunda revisión limitada sobre `f107406`. Permisos, aislamiento de caché y acciones pasan. Quedan dos notas sin cambiar: con competencias apagadas y sin historial, el enlace a las plantillas activas solo se alcanza escribiendo la dirección (decisión de producto); las consultas de `perfil` y `adultos` no miran si la familia está activa, pero `SesionVigenteJdbc` ya rechaza su sesión. Durante la segunda revisión el verificador escribió por error una copia en el checkout principal y la borró; no quedó ningún archivo modificado.

**Controles.** Frontend: 2725/2725, tipos y lint. Backend: `ResumenDeportistaDbTest` y `ModulosHttpDbTest` 13/13. CI de #202 a #206: 16/18, con las dos auditorías de dependencias como único rojo (se resuelve al integrar #208 y actualizar las ramas).

**Demo.** Arriba, con los datos anteriores, sin resembrar; frontend reconstruido desde `f107406`.

**Siguiente paso.** Autorización para integrar #208; después, actualizar #202 a #206 con `main`.

### L19 — 2027-01-01 — Integración de #208, excepción de RDD y acceso a las plantillas
Textual:
> Autorizo integrar el PR #208 mediante merge commit, siempre que conserve los 18 controles en verde.
>
> 1. Verificá posteriormente la CI de main.
> 2. Actualizá los PR #202 a #206 respetando sus dependencias, especialmente #205 → #206.
> 3. Confirmá que todos los PR tengan la CI completa en verde.
> 4. Si aparecen nuevas alertas de dependencias, investigalas sin desactivar controles ni reducir las exigencias de seguridad.
>
> Respecto de RDD, acepto la limitación documentada del commit 5daa422, considerando la verificación independiente realizada. Conservá el registro de esta excepción en ODD.
>
> Respecto de las plantillas activas con competencias deshabilitadas, quiero que ADMIN pueda acceder a ellas desde la interfaz cuando tenga permiso y existan plantillas que consultar, sin depender de escribir la URL manualmente.
>
> Presentame la solución propuesta antes de implementarla.
>
> Asegurate de que los verificadores independientes trabajen exclusivamente en los worktrees correspondientes y no escriban en el checkout principal.
>
> Mantené la demo disponible y conservá sus datos.
>
> No integres todavía #202 a #206.
> No avances con U11.4 ni M17.
> No actives banderas ni despliegues.

**Excepción de RDD aceptada.** El commit `5daa422` (#206, 78 archivos) queda sin recibo de revisión nativa porque excede el presupuesto del revisor. El usuario acepta esta limitación considerando la verificación independiente (L18). La excepción vale solo para ese commit.

**#208.** Integrado con merge commit (`5a408d7`) con 18/18. CI de `main` 9/9. Sin alertas nuevas de dependencias.

**Ramas.** Actualizadas con merge, sin force push: #203 `d09a35f`, #204 `cba363b`, #205 `52510f7`, #206 `f9916ed` (contiene #205) y #202 `5d5072b`. Las cinco quedaron 18/18. En #202 se relanzó una vez «Extensión de formularios federativos» por un cierre inesperado del navegador (`Page crashed`), ajeno al cambio.

**Regla para verificadores.** Trabajan solo en el worktree asignado, comprueban el directorio antes de escribir y no escriben en el checkout principal.

**Demo.** Se cayó por un reinicio de WSL y se levantó con `revivir.sh` sobre la misma base: 27 familias, 34 deportistas, 4 competencias y 72 documentos.

**Acceso a las plantillas.** Pendiente de aprobación; no se implementó. Propuesta: clave nueva `plantillasCargadas` en `GET /api/modulos` para ADMIN (bandera de plantillas encendida y al menos una plantilla de su escuela) y una entrada de menú solo cuando competencias no se ofrece.

### L22 — 2027-01-02 — Aprobación de M14 y #209, integración y pedido siguiente
Textual:
> Apruebo visualmente M14 y el PR #209. Apruebo también la ampliación del contrato mediante GET /api/admin/lista-buena-fe/plantillas/disponibles.
> En adelante, cualquier ampliación de contrato que no esté expresamente autorizada deberá presentarse antes de implementarse.
> Autorizo integrar mediante merge commit los PR en el siguiente orden: #202 → #203 → #204 → #205 → #206 → #209.
> Autorizo corregir la observación de RDD mediante un PR independiente después de integrar #209.
> Autorizo publicar el PR independiente de conexión, pero esperá mi aprobación para integrarlo.
> No implementes M17 ni comiences U11.4 todavía. No avances con la adecuación reglamentaria 2027, Fase 9-TER ni Fase 10. No actives banderas ni despliegues.

**Integración.** Los seis en el orden pedido, cada uno con 18/18, redirigiendo #206 y #209 a `main`. Cada árbol de `main` coincidió con el ensayo local
de los seis merges (frontend 2773/2773 y backend compilado). CI de `main` 9/9 después de cada uno: `eb0cf7c`, `48d59e2`, `97c48fb`, `64a255e`, `b3ae07e`
y `076a950`. Sin commits nuevos en las ramas revisadas, sin banderas ni despliegue.
Estado consolidado y plan de U11.4 a U11.6 presentados en `docs/9bis/12-estado-y-plan-u11.md`, sin implementar. Hallazgo nuevo: sin conexión, las otras
11 pantallas de ADMIN también quedan cargando.
