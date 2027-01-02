# U11.4 · Conexión, cambios sin guardar, intermitentes, CI y circuitos

Base `origin/main` `65f6e37` · un PR por unidad, publicados y **sin integrar** hasta la aprobación · pruebas: `./mvnw test`, `-Pdb-tests`, `npm test`,
E2E reales con `.github/scripts/frontend-e2e.sh` y CI.

## Specs
- S1 · Conexión en toda la aplicación. «Auditá todas las pantallas de ADMIN y FAMILIA, incluyendo autenticación, formularios y operaciones de carga y
  descarga. Implementá una solución compartida y consistente que contemple: Pérdida de conexión. Servidor inaccesible. Tiempos de espera agotados. Errores
  recuperables. Reconexión automática. Reintento manual. Eliminación de cargas indefinidas. Conservación segura de formularios ante errores recuperables.
  Prevención de envíos duplicados. Operaciones cuyo resultado sea incierto después de un corte. Aislamiento de datos entre sesiones, usuarios y escuelas.»
- S2 · Límites de S1. «No reintentes automáticamente operaciones de escritura que puedan duplicarse.» «Diferenciá los errores de conexión de los errores
  de autenticación, permisos y validación.» «No implementes una aplicación offline completa ni almacenamiento persistente de datos personales en el
  navegador.»
- S3 · M6. «Completá la cobertura de «Mis datos», otros adultos y los formularios pendientes. Contemplá navegación interna, botón Atrás, recarga, cierre de
  pestaña cuando sea técnicamente posible y recuperación ante errores.»
- S4 · M16. «Investigá las causas reales y corregilas. No debilites aserciones, reduzcas cobertura, agregues esperas arbitrarias ni utilices reintentos para
  ocultar defectos.»
- S5 · CI. «Redistribuí los grupos de pruebas para equilibrar los tiempos actuales de 22, 26 y 3 minutos. Registrá mediciones antes y después, manteniendo
  todas las garantías y la cobertura existente.»
- S6 · Circuitos. «Incorporá los circuitos C1 a C10 previstos. Utilizá backend y PostgreSQL reales donde corresponda. Incorporá Firefox y WebKit según el
  plan aprobado. Utilizá exclusivamente datos sintéticos.» Circuitos en `docs/9bis/07-u11-cierre-transversal.md` §5; en todos: otra familia no ve nada
  ajeno, un módulo apagado no aparece ni responde y un corte de red no pierde lo escrito ni duplica. Navegadores: C1, C3 y C7 en Firefox y WebKit.
- S7 · Manual. «Prepará un checklist de pruebas manuales para teléfonos reales, Safari y lectores de pantalla que pueda ejecutar personalmente antes de
  producción. No marques estas comprobaciones como realizadas si solamente fueron emuladas.»
- S8 · Ejecución. «Organizá U11.4 en PR independientes y coherentes. Autorizo los commits, publicaciones y aperturas de PR necesarios para U11.4, pero no su
  integración sin mi aprobación.» «Mantené ODD, RDD, verificación independiente y CI. Todos los mensajes de commit deben estar en español.» «Cualquier
  ampliación de contrato, migración o modificación de reglas de negocio requiere mi aprobación previa.»
- S9 · M17. «Mantener la recuperación del segundo factor fuera de U11, como unidad independiente obligatoria antes de producción.»
- S10 · Cierre. «Al finalizar, presentame los resultados, una demo navegable, los tiempos de CI y los pendientes. No comiences U11.5 ni M17. No avances con la
  adecuación reglamentaria 2027, Fase 9-TER ni Fase 10. No actives banderas ni despliegues.»

## Tasks
- [ ] T1 · S1, S2 · inline · Conexión. Rama `fix/9bis-u11-4-conexion`
- [ ] T2 · S3 · inline · M6. Rama apilada sobre T1 (comparten formularios)
- [ ] T3 · S4 · delegada (paralela a T1, superficie de backend y pruebas) · M16. Rama `test/9bis-u11-4-intermitentes`
- [ ] T4 · S5 · inline · Reparto de grupos de CI. Rama `ci/9bis-u11-4-grupos`
- [ ] T5 · S6 · por definir con la tabla de cobertura · Circuitos C1 a C10, sobre T4
- [ ] T6 · S6 · inline · Firefox y WebKit
- [ ] T7 · S7, S9 · inline · Checklist manual y registro de M17
- [ ] T8 · S10 · inline · Demo, tiempos de CI e informe

## Log
### L1 — 2027-01-02 — Pedido
Textual:
> Apruebo visualmente el PR #210 y autorizo integrarlo mediante merge commit, siempre que conserve los controles en verde. Verificá posteriormente la CI de main.
> No solicito revisión RDD adicional para #210.
> Autorizo comenzar U11.4 con las siguientes condiciones. (Las condiciones están citadas en S1 a S10.)

### L2 — 2027-01-02 — #210 integrado y diagnóstico
#210 integrado con merge commit (`65f6e37`), 18/18, árbol igual al de la rama.
Causas comprobadas en el código:
- `createQueryClient` no fija `networkMode`: queda `online`. Sin red, las lecturas se **pausan** (carga indefinida) y las escrituras se pausan y **se envían
  solas al volver**, contra S2.
- El cliente HTTP ya corta a los 15 s (60 s en archivos), pero un tiempo agotado se informa igual que la falta de red.
- `useUnsavedChangesGuard` usa `BrowserRouter`: no intercepta el botón Atrás. S3 exige pasar al enrutador de datos de la misma librería (`useBlocker`).
- Formularios sin aviso: «Mis datos», otros adultos, tutores por verificar, temporadas, resolución de solicitudes, responsabilidad propia, diálogos de
  corrección y revisión, entre otros.

### L3 — 2027-01-02 — T1, primer corte
- RED: 7 pruebas de `src/app/connection.test.tsx` y, en el barrido, 36 pantallas de ADMIN y 15 de FAMILIA cargando para siempre sin red. GREEN 13/13 en tres
  corridas; con la configuración anterior el barrido vuelve a fallar. Suite 2802/2803: «fifty-athlete selection cap» superó los 5 s con la máquina cargada
  (tarda lo mismo que en `main`, ~2,2 s): candidato para M16.
- Disparadores de escritura: revisados por lectura, todos quedan bloqueados mientras envían.
- Existente actualizada por el cambio de regla: el lote de tutores ahora dice «No pudimos confirmar…» cuando el envío no tiene respuesta.
- Risk: item 3 (configuración de consultas y mensajes compartidos por todas las pantallas), item 4 (recuperación y orden de relecturas).
- `main` tras #210 (`65f6e37`): CI 9/9.
