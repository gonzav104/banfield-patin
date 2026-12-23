# Fase 9-BIS · Rediseño integral UX/UI — primera entrega (auditoría, sistema de diseño, prototipo)
Worktree `~/worktrees/banfield-9bis` (detached, `origin/main` 3afba2d) · sin commits ni publicación hasta aprobación visual · prototipo aislado en puerto propio · ruta de ejecución: inline.

## Specs
- S1 · Logo oficial: «Es el escudo circular verde y blanco con los dos patines, la inscripción PATÍN CARRERA y SAN PEDRO. Conservá sus proporciones, colores y transparencia. Reemplazá el escudo BP provisional en toda la aplicación, incluyendo el favicon.» Archivo: `Escudo circular de patinaje Banfield San Pedro.png`. «No generar otro escudo ni reinterpretar el proporcionado.» «Eliminar únicamente el fondo exterior del círculo si resulta necesario» · «Conservar las áreas blancas internas.» · «Extraer la paleta institucional del propio logo.» · «Garantizar su correcta visualización en modo claro y oscuro.» · «Preparar un favicon legible.»
- S2 · «Auditoría UX/UI del sistema actual.» Playwright sobre la demo actual (ADMIN y FAMILIA): usabilidad, navegación, jerarquía visual, accesibilidad y consistencia.
- S3 · «Propuesta de arquitectura de navegación.» Escritorio: sidebar expandible/colapsable, modo compacto con iconos y tooltips, secciones agrupadas y desplegables (acordeón), persistencia, sección activa clara, encabezado superior con navegación contextual, perfil y selector de tema, acceso a todas las opciones con poca altura. Tablet adaptable. Móvil: hamburguesa + panel lateral, cierre por botón, clic exterior, Escape o navegación, gestión de foco, bloqueo de scroll, «Navegación inferior optimizada para familias», «Ningún elemento fijo debe tapar contenido o controles.» Organización propuesta: PRINCIPAL (Inicio) · GESTIÓN DE PERSONAS (Deportistas, Familias, Solicitudes familiares, Tutores por verificar, Invitaciones) · DOCUMENTACIÓN (Documentos pendientes, Aptos físicos) · GESTIÓN DEPORTIVA (Temporadas, Empadronamiento, Competencias) · SISTEMA (Auditoría) · CUENTA (Perfil, Preferencias visuales, Cerrar sesión). «Evaluá esta organización según las rutas existentes, sin inventar funcionalidades ni eliminar accesos.»
- S4 · «Sistema de diseño.» Verde institucional y blanco; modo claro y oscuro con selector persistente; tipografía moderna y legible; iconografía consistente; espaciados, bordes, sombras y estados unificados; animaciones sutiles y funcionales; `prefers-reduced-motion`. «Evitá interfaces genéricas, tarjetas innecesarias y elementos decorativos excesivos.»
- S5 · «Un prototipo navegable y aislado con datos sintéticos que incluya login, dashboard ADMIN, listado de deportistas, ficha individual y dashboard FAMILIA.» En un puerto independiente; navegación desplegable, ambos temas y comportamiento responsive. «Priorizá la calidad visual y la facilidad de uso para personas con poca experiencia tecnológica.»
- S6 · Responsive obligatorio, viewports mínimos 320×568, 360×800, 375×812, 390×844, 412×915, 430, 768×1024, 1024×768, 1280×720, 1366×768, 1440×900, 1920×1080, 2560×1440 y anchos intermedios; orientación horizontal, zoom, teclado virtual, nombres largos. «Sin desbordes horizontales de página, textos cortados, controles inaccesibles ni superposiciones.» Botones táctiles ≥44×44, safe areas. WCAG 2.1 AA, teclado, foco visible, axe, «Comprobar que ningún elemento fijo tape controles enfocados». «Presentá capturas comparativas del diseño actual y el propuesto en escritorio y móvil» (y tablet, claro y oscuro).
- S7 · «Plan de implementación dividido en unidades ODD.»
- S8 · Restricciones: worktree independiente desde origin/main; no tocar el checkout principal ni la demo actual (`~/banfield-patin-evidencias/demo-f9`); no modificar backend, contratos API, permisos, reglas de negocio ni seguridad; no eliminar funcionalidades; no reincorporar rifas; no Fase 10; no banderas ni deploy; «No avances con la implementación masiva, commits, publicación ni integración hasta que apruebe visualmente el prototipo.»
- S9 · (2026-12-20, aprobación del prototipo y autorización de U1) «Apruebo el prototipo actualizado de la Fase 9-BIS y autorizo comenzar U1. El prototipo aprobado será la referencia visual y funcional para todo el rediseño de la aplicación.» Condiciones: «Respetar el diseño aprobado, incluyendo identidad visual, logo, tipografía, colores, espaciados y componentes.» · «Mantener la navegación unificada de ADMIN y FAMILIA.» · «Garantizar responsive integral en ambos portales.» · «Mantener los modos claro, oscuro y sistema.» · «Preservar todas las funcionalidades, permisos, contratos API y reglas de negocio existentes.» · «Evitar duplicación de componentes y estilos.» · «No incorporar datos ficticios ni elementos exclusivos del prototipo a la aplicación real.» · «Mantener el prototipo disponible para comparaciones visuales durante toda la fase.» · «Preservar la demo F9 y el checkout principal.» «Seguí el plan de las 11 unidades ODD definido en docs/9bis.» «En cada unidad, verificá la fidelidad visual respecto del prototipo, accesibilidad, responsive, regresiones funcionales y rendimiento.» «Incluí en la validación final el zoom real del navegador al 200 %.» «Cumplí ODD, verificación independiente, RDD y CI según corresponda. No debilites las pruebas existentes.» «Autorizo implementar U1, realizar commits y publicar su PR cuando estén superados los controles correspondientes. […] Antes de integrar U1, presentame el resultado, las capturas comparativas y los posibles desvíos respecto del diseño aprobado. No avances con U2 todavía. No actives banderas, no despliegues y no inicies Fase 10.»

### S10 — U4-BIS: contador de solicitudes familiares (pedido del usuario)

«Contabilizar exclusivamente solicitudes que requieren intervención administrativa.» «Respetar permisos, aislamiento por escuela y feature flags.» «Ocultar el contador cuando sea cero o el módulo esté deshabilitado.» «Evitar consultas HTTP adicionales y problemas de rendimiento.» «Actualizar el contador después de las operaciones que modifican los pendientes.» «Mantener compatibilidad con los contratos existentes.» «Incorporar pruebas de backend, frontend, aislamiento y accesibilidad.»

### S11 — U4-TER: coherencia de bandeja y contadores compactos (pedido del usuario)

Bandeja: «Incorporar una opción «Todas las solicitudes».» «Mostrar inicialmente todas las solicitudes pendientes de los tipos habilitados.» «Mantener los filtros individuales existentes.» «Respetar filtros explícitos, permisos, aislamiento por escuela y feature flags.» «Garantizar coherencia entre contador, listado y paginación.» «Evitar múltiples consultas HTTP innecesarias.» «Si requiere modificar el contrato backend, presentame primero la propuesta técnica y su impacto.»

Contadores: «Garantizar que los pendientes sean identificables también en dispositivos táctiles.» «No depender exclusivamente del hover.» «Mantener accesibilidad, legibilidad y coherencia visual.»

Actualización: «Acepto la estrategia actual de actualización de 60 segundos, sin incorporar sondeo periódico.»

### S12 — U5: accesos (pedido del usuario)

«Login administrativo y familiar.» «Autenticación de doble factor.» «Registro mediante invitación.» «Fidelidad al prototipo aprobado.» «Logo oficial y temas claro, oscuro y automático.» «Formularios responsive, accesibles y compatibles con gestores de contraseñas.» «Estados de carga, validación, error y éxito.» «Preservación íntegra de los mecanismos de autenticación y seguridad.» Restricciones: «No avances con U6, no actives banderas, no despliegues ni inicies Fase 10.» Revisión visual antes de integrar.

### S13 — U6: inicios de administración y familias (pedido del usuario)

ADMIN: «Priorizar las tareas que requieren intervención.» «Indicadores claros, accionables y vinculados a sus respectivos listados.» «Documentos, solicitudes familiares, aptos y empadronamientos pendientes.» «Resumen de temporada.» «Próximas competencias y respuestas pendientes.» FAMILIA: «Saludo personalizado.» «Tareas pendientes agrupadas por deportista.» «Acceso rápido a las fichas.» «Estados de documentación, apto y empadronamiento.» «Competencias pendientes de confirmación.» «Mensajes claros cuando no existan pendientes o deportistas vinculados.» Generales: «Utilizar exclusivamente datos reales disponibles en la aplicación.» «Si alguna funcionalidad requiere modificar contratos backend, presentame primero la propuesta y su impacto.» «No integres U6 sin mi aprobación.» «No avances con U7.»

### S14 — U6: todos los deportistas desde el inicio (pedido del usuario)

«Permitir consultar desde el inicio todos los deportistas vinculados y sus estados, sin limitar permanentemente la visualización a tres. Podés utilizar «Ver todos» o expansión progresiva si mejora la experiencia.»

### S15 — U6: responder la competencia pedida (pedido del usuario)

«El botón «Responder» debe dirigir a la competencia correspondiente independientemente de su posición en la paginación, respetando los permisos existentes.»

### S16 — U6: documentación con la carga apagada (pedido del usuario)

«Cuando la carga esté deshabilitada, diferenciar claramente el estado documental de las tareas que la familia puede realizar. Evitar mensajes que generen confusión o acciones imposibles.»

### S17 — U6: privacidad de `estadoDni` (pedido del usuario)

«Confirmá que estadoDni contiene exclusivamente el estado documental permitido y que el cambio de nombre no oculta ningún dato personal en la respuesta.»

### S18 — U6: identificador de la competencia en la tarea (pedido del usuario)

«Incorporar el identificador de la competencia en la tarea pendiente correspondiente.» «Reutilizar el identificador público existente, si está disponible.»

### S19 — U6: navegación directa (pedido del usuario)

«Garantizar navegación directa independientemente del nombre, cantidad de competencias y paginación.» «Eliminar la dependencia de buscar por nombre entre las primeras 50 competencias.»

### S20 — U6: aislamiento y autorización (pedido del usuario)

«Mantener el aislamiento entre escuelas, familias y deportistas.» «Validar siempre la autorización en el servidor.» «Evitar exponer identificadores internos innecesarios.»

### S21 — U6: compatibilidad y pruebas (pedido del usuario)

«Mantener compatibilidad con respuestas anteriores.» «Actualizar OpenAPI y las pruebas correspondientes.» «Incluir pruebas con competencias de nombre idéntico, más de 50 competencias y pérdida de autorización.»

### S22 — U7: listado y ficha integral de deportistas (pedido del usuario)

«Comenzá U7 — Listado y ficha integral de deportistas.» Prioridades: «Fidelidad visual al prototipo aprobado. Listado profesional con búsqueda, filtros plegables y paginación. Visualización de categoría, divisional, documentación, apto y empadronamiento. Estados identificables mediante texto, colores e iconos. Ficha organizada mediante pestañas y resumen general. Preservar la temporada seleccionada y los filtros al navegar. Mejorar los formularios de creación y edición. Mantener el DNI enmascarado en los listados. Respetar permisos, privacidad y feature flags. Evitar consultas N+1. Garantizar responsive integral, accesibilidad y ambos temas.»

«No eliminar funcionalidades existentes ni modificar reglas de negocio.» «Si necesitás ampliar contratos backend, presentame previamente la propuesta y su impacto.» «Dejá una versión navegable y comparativas visuales para mi revisión antes de integrar.»

### S23 — U7.4: listado, contrato e información (pedido del usuario)

«Apruebo la ampliación del contrato backend para completar U7. Ampliar GET /api/admin/deportistas». Información: «Nombre y apellido», «DNI enmascarado», «Categoría», «Rama», «Divisional», «Número de corredor», «Estado del DNI», «Estado del apto físico», «Estado del empadronamiento», «Estado activo/inactivo». «Mientras el indicador documental evalúe únicamente el DNI, utilizar «DNI» como encabezado». «La edad permanecerá exclusivamente en la ficha individual. No incorporar la fecha de nacimiento al contrato del listado.»

### S24 — U7.4: filtros (pedido del usuario)

«Temporada», «Categoría», «Divisional», «Estado activo/inactivo», «Mantener la búsqueda existente». «Los filtros deben aplicarse en backend antes de paginar y conservarse al navegar entre listado, ficha y edición. Acepto que el texto buscado no se conserve por privacidad. La temporada activa será la predeterminada. No ocultar deportistas sin datos de temporada cuando no exista un filtro que los excluya expresamente.»

### S25 — U7.4: experiencia visual (pedido del usuario)

«Mantener fidelidad al prototipo aprobado.» «Agrupar información relacionada para evitar una tabla excesivamente ancha.» «Priorizar legibilidad y jerarquía visual.» «Adaptar el listado a tarjetas o filas reorganizadas en celular.» «Evitar desplazamiento horizontal involuntario.» «Diferenciar claramente los estados mediante texto, iconos y colores.» «Corregir el desplazamiento de «Ver apto» durante la carga de documentos.»

### S26 — U7.4: backend y seguridad (pedido del usuario)

«Mantener compatibilidad con los consumidores existentes.» «Garantizar una cantidad fija de consultas, sin N+1.» «Reutilizar las reglas de negocio existentes.» «Garantizar coherencia entre los estados del listado y la ficha.» «Evitar mezclar información de distintas temporadas.» «Respetar permisos, aislamiento por escuela y feature flags.» «Diferenciar módulos deshabilitados, información inexistente y requisitos pendientes.» «Actualizar OpenAPI y documentación.»

### S27 — U7.4: verificación y entrega (pedido del usuario)

«Incluir pruebas de filtros combinados, paginación, aislamiento, rendimiento, privacidad, accesibilidad y responsive. Cumplí ODD, verificación independiente, RDD y CI según corresponda.» «Autorizo implementar los cambios, realizar commits, actualizar el PR #163 y publicar un PR independiente de backend si corresponde. Dejá disponible una versión navegable con datos sintéticos que permita comprobar todos los estados, filtros y temporadas. Presentame los resultados y comparativas visuales antes de integrar. No integres U7 todavía. No avances con U8. No actives banderas, no despliegues ni inicies Fase 10.»

### S28 — U7: privacidad del listado (pedido del usuario)

«Auditá todos los consumidores de fechaNacimiento en GET /api/admin/deportistas. Si ningún consumidor necesita ese dato y es compatible retirarlo, eliminá el campo del listado. La fecha de nacimiento debe seguir disponible en la ficha individual. Si existe una incompatibilidad contractual, presentame el impacto antes de eliminarlo.»

### S29 — U7: rendimiento (pedido del usuario)

«Autorizo incorporar un parámetro opcional incluirEstados=true, o una solución equivalente técnicamente justificada. El listado integral de deportistas debe solicitar los estados deportivos y documentales. Las pantallas de vínculos y alta deben evitar consultas adicionales que no necesitan. Mantener compatibilidad con los consumidores existentes y garantizar ausencia de N+1.»

### S30 — U7: opciones de los filtros (pedido del usuario)

«Las opciones de categoría y divisional deben ser coherentes con la temporada y el estado seleccionado. Evitar ofrecer opciones que correspondan exclusivamente a deportistas inactivos cuando se filtra por activos. Conservar la coherencia de filtros y paginación.»

### S31 — U7: diseño y entrega (pedido del usuario)

«Acepto los tres estados apilados en una columna y la posición de «Ver apto», siempre que mantengan buena legibilidad y accesibilidad. Actualizá las pruebas, OpenAPI y documentación correspondientes. Autorizo actualizar los PR #164 y #163. Cumplí ODD, verificación independiente, RDD y CI según corresponda. Esperá también la CI de los commits documentales definitivos. Dejá disponible la demo actualizada para mi revisión visual final. No integres todavía. No avances con U8. No actives banderas ni despliegues.»

### S32 — U8: alcance y prioridades (pedido del usuario)

«U8 — Familias, tutores, solicitudes, invitaciones y auditoría.» «Mantener la identidad visual y consistencia con U7.» «Rediseñar listados, fichas y formularios.» «Incorporar filtros plegables y preservar el contexto de navegación.» «Incluí las pantallas de ADMIN y FAMILIA correspondientes al alcance de U8.»

### S33 — U8: familias y vínculos (pedido del usuario)

«Facilitar la identificación de integrantes y vínculos familiares.»

### S34 — U8: solicitudes (pedido del usuario)

«Diferenciar claramente solicitudes pendientes, observadas, aprobadas y rechazadas.» «Presentar las comparaciones entre datos actuales y propuestos de manera clara.»

### S35 — U8: invitaciones y auditoría (pedido del usuario)

«Mejorar la visualización de invitaciones y sus estados.» «Facilitar la lectura y utilización de los filtros de auditoría.» Sigue vigente la decisión de U6 de mantener intacta la política de auditoría.

### S36 — U8: garantías (pedido del usuario)

«Mantener las confirmaciones de acciones sensibles.» «Preservar permisos, privacidad, aislamiento y reglas de negocio.» «Evitar consultas N+1.» «Garantizar responsive integral, accesibilidad y ambos temas.» «Si necesitás ampliar contratos backend, presentame previamente la propuesta y su impacto.»

### S37 — U8: entrega (pedido del usuario)

«Podés dividir U8 en entregas y PR independientes según su complejidad.» «Cumplí ODD, verificación independiente, RDD y CI según corresponda.» «Autorizo implementación, commits y publicación de los PR de U8.» «Dejá una versión navegable con datos sintéticos y comparativas visuales para mi revisión antes de integrar.» «No integres U8 sin mi aprobación.» «No avances con U9.» «No actives banderas, no despliegues ni inicies Fase 10.»

### S38 — U8.4: integrantes y búsqueda (pedido del usuario)

«Mostrar nombre y apellido de los tutores y deportistas activos vinculados.» «Diferenciar visualmente tutores y deportistas.» «Permitir buscar por nombre de familia, nombre o apellido de sus integrantes.» «Admitir búsquedas parciales, sin distinguir mayúsculas, minúsculas ni acentos.» «Evitar familias duplicadas cuando coincidan varios integrantes.» «Aplicar la búsqueda antes de paginar.» «Mantener los filtros existentes.» «Contemplar familias sin deportistas o sin tutores activos.»

### S39 — U8.4: diseño (pedido del usuario)

«Mantener la coherencia visual con U7.» «Mostrar los integrantes directamente en el listado.» «En familias numerosas, utilizar una expansión progresiva mediante «Ver más».» «Adaptar la presentación a tarjetas en celular cuando corresponda.» «Evitar desbordes y contemplar nombres largos.» «Mantener ambos temas y accesibilidad.»

### S40 — U8.4: privacidad y rendimiento (pedido del usuario)

«No incorporar DNI, fechas de nacimiento, correos, teléfonos ni domicilios.» «Respetar estrictamente el aislamiento por escuela y los permisos administrativos.» «No persistir búsquedas que contengan datos personales.» «Evitar registrar términos de búsqueda sensibles en logs.» «Mantener compatibilidad cuando se omite incluirIntegrantes.» «Utilizar consultas agrupadas, sin N+1.» «No incorporar migraciones sin autorización previa.»

### S41 — U8.4: entrega (pedido del usuario)

«Autorizo implementar la ampliación mediante los dos PR adicionales propuestos, backend y frontend.» «Actualizar OpenAPI, documentación y ODD.» «Incorporar pruebas de búsqueda, coincidencias múltiples, paginación, aislamiento, privacidad y rendimiento.» «Cumplí verificación independiente, RDD y CI según corresponda.» «Dejá disponible la demo actualizada con diferentes composiciones familiares y comparativas visuales.» «No integres todavía ningún PR de U8.» «No avances con U9, no actives banderas ni despliegues.»

### S42 — U9: objetivos (pedido del usuario)

«U9 — Documentación, aptos físicos, empadronamiento, licencias y pagos. Objetivos: Unificar la identidad visual con las unidades anteriores. Facilitar la carga, consulta y revisión de documentos. Diferenciar documentos pendientes, aprobados, observados y vencidos cuando corresponda. Mejorar la visualización de vigencias y vencimientos de aptos físicos. Presentar el checklist federativo de forma clara y accionable. Facilitar el seguimiento del empadronamiento. Mejorar la gestión de licencias, aranceles, pagos, comprobantes y transferencias. Diferenciar claramente importes recaudados, pendientes de cobro y pendientes de transferir. Preservar todos los mecanismos de confirmación de operaciones sensibles. Mejorar la experiencia tanto de ADMIN como de FAMILIA.»

### S43 — U9: criterios generales (pedido del usuario)

«Respetar estrictamente las reglas de negocio existentes. Mantener permisos, privacidad, aislamiento y feature flags. No introducir nuevas funcionalidades ajenas al rediseño. Garantizar responsive integral, accesibilidad y ambos temas. Evitar consultas redundantes y problemas de rendimiento. Conservar los filtros, la temporada y el contexto de navegación. No perder datos introducidos ante errores recuperables.» «Si necesitás ampliar contratos backend, presentame primero la propuesta y su impacto.»

### S44 — U9: entrega (pedido del usuario)

«Organizá U9 en entregas pequeñas y PR independientes según su complejidad. Optimizá los tiempos de ejecución mediante trabajo en paralelo cuando sea seguro, evitando verificaciones redundantes sin reducir los controles de calidad. Cumplí ODD, verificación independiente, RDD y CI según corresponda. Autorizo implementación, commits y publicación de los PR de U9. Al finalizar, dejá una demo navegable con datos sintéticos y comparativas visuales para mi revisión. No integres U9 sin mi aprobación. No avances con U10. No actives banderas, no despliegues ni inicies Fase 10.»

## Tasks
- [x] T1 · S1 · activos del logo (optimización, favicon, paleta, claro/oscuro) · inline
- [x] T2 · S2 · auditoría con Playwright de la demo actual + capturas «actual» · inline
- [x] T3 · S3 · arquitectura de navegación (doc, contrastada con rutas reales) · inline
- [x] T4 · S4 · sistema de diseño (tokens, tipografía, iconos, componentes, doc) · inline
- [x] T5 · S5 S1 · prototipo navegable aislado (puerto 5190) · inline
- [x] T6 · S6 · verificación de viewports, axe, teclado, foco + capturas comparativas · inline
- [x] T7 · S7 · plan de unidades ODD · inline
- [x] T8 · cierre, reporte y mirror Engram · inline
- [x] U1.1 · S9 S1 S4 · activos del logo oficial, favicon y Figtree en `frontend/public` · inline
- [x] U1.2 · S9 S4 · tokens de diseño claro/oscuro (Tailwind `@theme`), ThemeProvider (`bp-tema`), `/theme-init.js` sin inline script, ThemeSelect + Menu + Icon · inline
- [x] U1.3 · S9 · migración mecánica de clases de color a tokens semánticos y selector en AuthShell/AdminLayout/FamiliaLayout (la navegación unificada llega en U3/U4) · inline
- [x] U1.4 · S9 · verificación: tests unitarios, tsc, eslint, build, axe/overflow claro+oscuro en 390/820/1440 y zoom 200 % (equivalente), capturas comparativas · inline
- [x] U1.5 · S9 · commits, CI, assess RDD, PR (sin integrar hasta confirmación) · inline
- [x] U2.1 · S9 · Button (danger, soft, icon, loading) y Textarea compatibles; Status (insignia icono + texto) · inline
- [x] U2.2 · S9 · Tabs ARIA con flechas/Home/End; Tooltip (portal, hover+foco, Escape) · inline
- [x] U2.3 · S9 · Dialog sobre `<dialog>` nativo (foco, Escape, devolución de foco) y Toast (`role=status`) · inline
- [x] U2.4 · S9 · verificación: suite, diferencial de pantallas actuales (antes/después), arnés visual vs prototipo (claro/oscuro, 3 anchos), axe · inline
- [x] U2.5 · S9 · RDD, PR y CI · inline (PR #152 integrado)

- [x] U3.1 · S9 · `layouts/shell` (AppShell, NavList, Breadcrumbs, AccountMenu, hooks) con config por rol; escritorio plegable, riel en tablet, drawer en móvil · inline
- [x] U3.2 · S9 · `admin-nav.ts` (conserva `isCurrent`/`ENROLLMENT_SUBPAGES`, suma «Aptos físicos») y `AdminLayout` como envoltorio fino; sin contadores (U4) ni FamiliaLayout (U4) · inline
- [x] U3.3 · S9 · tests y e2e acoplados al cierre de sesión del sidebar pasan al menú de cuenta (mismas aserciones); fix del locator `Activa` · inline
- [x] U3.4 · S9 · verificación: suite, tsc, eslint, build, auditoría 96 casos (8 viewports × 2 temas × estados), comparativas vs prototipo · inline
- [x] U3.5 · S9 · verificador independiente, PR #153, CI y versión navegable · inline (integrado `3abd874`)

- [x] U4.1 · S9 · `FamiliaLayout` sobre `AppShell` (`familia-nav.ts`, `contentWidth="readable"`); se eliminan barra inferior, cabecera propia y pie · inline
- [x] U4.2 · S9 · contadores reales (`nav-counters.ts`): ADMIN Documentos pendientes y Aptos físicos desde `/admin/inicio`; FAMILIA Competencias desde `/familia/pendientes`; ocultos en cero/módulo apagado, sin sondeo · inline
- [x] U4.3 · S9 · tests y e2e acoplados (cierre de sesión al menú de cuenta, `SHELL_READS`, foco bajo cabecera fija, panel móvil) con las mismas aserciones · inline
- [x] U4.4 · S9 · verificación: suite, tsc, eslint, build, auditoría 212 casos (2 roles × 8 viewports × 2 temas × estados) · inline
- [x] U4.5 · S9 · verificador independiente, PR, CI y versión navegable de ambos portales (sin integrar hasta aprobación) · inline

- [x] U4B.1 · S9 S10 · backend: `solicitudesFamiliaresPendientes` en `GET /admin/inicio` (`PendientesSolicitudesAdmin`, solo `PENDIENTE`, por escuela y por bandera; `null` con todo apagado) con tests unitarios y de base · inline
- [x] U4B.2 · S9 S10 · frontend: contador en «Solicitudes familiares», relectura al resolver, tests y e2e con axe · inline
- [x] U4B.3 · S10 · verificador independiente, assess RDD, PR y CI (sin integrar hasta aprobación) · inline

- [x] U4T.1 · S11 · contadores visibles sin hover (riel compacto, grupo cerrado, botón del menú en móvil) · inline
- [x] U4T.2 · S11 · bandeja «Todas las solicitudes» (`tipo=TODAS`), contrato aprobado · inline
- [x] U4T.3 · S11 · verificador independiente, assess RDD, PR #156 y CI 18/18 (`b23e082`) · inline



- [x] U5.1 · S12 · marco de acceso, logins, MFA y registro (solo presentación) · inline
- [x] U5.2 · S12 · verificador independiente, assess RDD, PR #158 y CI · inline



- [x] U6.1 · S13 · inicios con los datos existentes · inline
- [x] U6.2 · S13 · contrato ampliado (PR #161) y su uso en los inicios (PR #160) · inline
- [x] U6.3 · S13 · verificador independiente, assess RDD y CI · inline
- [x] U6.4 · S14–S16 · expansión en el inicio, competencia por `id` y acciones según `disponibilidad` (inicio y ficha), sin cambio de contrato · inline · f8f089c y el `fix(familia)` siguiente
- [x] U6.5 · S17 · contrato cerrado sin datos personales en `PendientesFamiliaDbTest` · inline · d68e613
- [x] U6.6 · S18–S21 · `competenciaId` en la tarea (contrato aditivo, PR #161) y enlace directo (PR #160) · inline
- [x] U7.1 · S22 · ficha con resumen general y pestañas; pestaña y temporada en la URL · inline · d7e9c87, fdb67a7
- [x] U7.2 · S22 · listado: filtros plegables, estados con texto, color e icono, regreso con los filtros · inline · 1f1d492
- [x] U7.3 · S22 · formularios de alta y edición · inline · 1f1d492
- [x] U7.4 · S22 · propuesta de contrato presentada y aprobada (L24)
- [x] U7.5 · S23, S24, S26 · contrato aditivo del listado, pruebas y documentación (PR #164) · inline · 0766859, b87fa4d
- [x] U7.6 · S23–S25 · listado con columnas, filtros en la URL y «Ver apto» estable (PR #163) · inline · 655baa8, e5caf2d
- [x] U7.7 · S27 · verificación independiente, CI, versión navegable y comparativas
- [x] U7.8 · S28–S30 · contrato: sin `fechaNacimiento`, `incluirEstados` y opciones por estado (PR #164) · inline · 5f44dc9
- [x] U7.9 · S29–S31 · frontend: estados a pedido, filtros coherentes, demo (PR #163) · inline · 332af6b, 018c559 y el arreglo del aviso
- [x] U7.10 · S31 · verificación independiente y revisión nativa; la CI del commit definitivo se informa en el PR
- [x] U8.1 · S32 S34 S36 · solicitudes de ADMIN y FAMILIA: estados, bandeja con filtros plegables y comparaciones · inline
- [x] U8.2 · S32 S35 S36 · invitaciones, tutores por verificar y auditoría · inline
- [x] U8.3 · S32 S33 S36 · familias, tutores y vínculos; adultos y datos propios en FAMILIA · inline
- [x] U8.4 · S33 S36 · propuesta de contrato para el listado de familias (aprobada el 2026-12-23)
- [x] U8.4-A · S38 S40 S41 · backend: `incluirIntegrantes`, búsqueda sin acentos, logs, OpenAPI y docs · inline
- [x] U8.4-B · S38 S39 S40 S41 · frontend: integrantes en el listado, «Ver más», demo y comparativas · inline
- [x] U9.1 · S42 S43 S44 · documentos y aptos, ADMIN y FAMILIA: estados con un solo vocabulario, vigencias, revisión junto al archivo · inline
- [x] U9.2 · S42 S43 S44 · empadronamiento: panel, checklist accionable, trámite, presentaciones y sección de FAMILIA · inline
- [x] U9.3 · S42 S43 S44 · licencias, pagos, aranceles y transferencias, ADMIN y FAMILIA · inline
- [x] U8.5 · S37 · verificación independiente, RDD, CI, versión navegable y comparativas

### L1 — 2026-12-18 (pedido original, tal como llegó)
Fase 9-BIS completa: «Quiero una renovación visual y funcional de la experiencia de usuario de toda la aplicación, antes de comenzar la Fase 10. Busco una plataforma de gestión deportiva profesional, moderna, intuitiva y con identidad propia de Banfield San Pedro.» (Descubrimiento, identidad visual, navegación prioridad alta, rediseño de pantallas, responsive obligatorio, restricciones y «Primera entrega autorizada» según S1–S8.) Decisiones adicionales: identidad visual del logo, navegación administrativa con acordeón, responsive integral y validación según S1, S3, S6.
Nota de contexto: `PRODUCT.md` del checkout principal (sin versionar) menciona rifas, retiradas del alcance (Fase 8); no se reincorporan.

### L2 — 2026-12-18 (cierre de la primera entrega; sin commits)
- Evidencia: `verificar-prototipo.mjs` → 18 viewports × 8 rutas × 2 temas: desbordamiento 0; objetivos < 44 px 0; axe WCAG 2.1 AA 0 (390/820/1440, claro y oscuro); navegación/teclado/tema/movimiento reducido 37/37; consola 0 errores. `tsc -p tsconfig.prototipo.json` limpio.
- Errores encontrados y corregidos durante la verificación: riel de tablet desplegado colapsaba la grilla; desborde de 4 px en pestañas a ≤360 px; objetivos < 44 px (grupos del acordeón, migas, enlaces); `label-content-name-mismatch` (avatar y enlaces con aria-label).
- `impeccable detect`: 1 aviso `border-accent-on-rounded` en `.pestana` (subrayado de 3 px de pestaña con radio 0): falso positivo aceptado, patrón estándar de pestañas.
- Docs: `docs/9bis/01..04`. Capturas: `~/banfield-patin-evidencias/9bis/comparativas/` (18 tableros actual vs propuesto claro/oscuro; escritorio, tablet, celular) y `propuesta/` (incl. estados de navegación).
- Pendiente (decisión del usuario): aprobación visual; «Perfil» (sin ruta hoy); contadores en el menú. No se avanza a implementación.

### L3 — 2026-12-18 (aprobación visual con un cambio)
Usuario: «Apruebo la propuesta visual de la Fase 9-BIS. […] Tengo un único cambio visual importante antes de comenzar la implementación. 1. Unificar la navegación de ADMIN y FAMILIA […] Eliminar la navegación horizontal actual del portal familiar. […] Eliminar la navegación inferior exclusiva de FAMILIA […] Compartir los componentes de navegación entre ambos roles, evitando duplicación de código.» Aprobó: menú de perfil solo lectura, contadores (datos reales, permisos y flags, ocultos en cero, sin consultas innecesarias), Aptos físicos en el menú, tres modos de apariencia. «Dejame el prototipo actualizado disponible en el puerto 5190 para una última revisión visual. […] no implementes todavía U1, no hagas commits, push ni PR hasta mi confirmación.»
- Hecho: `shell/AppShell.tsx` único para ambos roles + `CONFIG` por rol; eliminados `AdminShell`/`FamiliaShell` y el CSS de barra inferior/cabecera familiar. Docs 02/03/04 actualizados (U3 = AppShell compartido; U4 = FamiliaLayout + contadores reales, con ítems de riesgo 2/3).
- Evidencia: verificación de dos roles → NAV 75/75, overflow 0, objetivos < 44 px 0, axe 0, consola 0; incluye viewports equivalentes a zoom 200 %. `tsc` limpio.
- Límite honesto: axe se corrió en 390/820/1440; los viewports de zoom se verificaron por desbordamiento y objetivos, no por axe. El zoom real del navegador no se emuló (equivalencia por tamaño de viewport).

### L4 — 2026-12-20 (U1 implementada)
- Ruta: inline (una unidad coherente; sin motivo de escritor delegado). Rama `feat/9bis-u1-identidad-visual` desde origin/main 3afba2d. El prototipo se movió a `~/worktrees/banfield-9bis-prototipo` (puerto 5190) para no mezclarlo con el candidato.
- Commits: docs; feat(identidad, tokens, tema); 5 refactor por áreas (tokens semánticos); test del selector. Risk: item 3 acotado (clases compartidas, sin cambio de contrato) y hot path `auth` solo en nombres de clase (`AdminMfaPage.tsx`).
- RDD: assess `high` (hot_path auth). Candidato completo excedía el presupuesto de lentes (`lens_context_budget_exceeded`) → se partió el refactor en 5 commits. Revisión nativa del commit 42d5bc8 (14 archivos, 108 líneas) con consentimiento `granted`: lentes readability + reliability, **approved**, autoridad quemada. 6 hallazgos informativos (no bloqueantes): R2-001 mezcla de familias de tokens en `alert.tsx`; R2-002 `accent-accent` (corregido); R2-003 tamaños numéricos de `BrandMark` (documentado en prototipo/doc 03); R2-004 envoltorio del selector distinto por layout (desaparece en U3/U4); R3-001 sin test de ubicación del selector (agregado); R3-002 contraste del formulario familiar en oscuro (axe 0 hallazgos en claro/oscuro).
- Evidencia: vitest 130 archivos / 2290 tests (más los nuevos), tsc, eslint, build; axe + desborde + fuente en 6 pantallas × 3 anchos × 2 temas + equivalentes a zoom 200 % (640×360 y 512×384 a escala 2): 0 hallazgos. Capturas: `~/banfield-patin-evidencias/9bis/u1/comparativas/`.
- Pendiente: CI en el PR (incluye e2e reales, no ejecutados localmente: Docker no disponible), zoom 200 % real en navegador con ventana (se validó por equivalencia de viewport), aprobación del usuario antes de integrar.

### L5 — 2026-12-20 (revisión pedida por el usuario antes de integrar U1)
- Lint: se revierte la exclusión de `public/` (L4 la había introducido para destrabar el CI). Ahora `public/**/*.js` tiene su bloque: script clásico, sin proyecto TypeScript, globals de navegador y análisis estático activo. Verificado con defectos inyectados (`no-undef`, `no-unused-vars`: 3 errores detectados) y revertidos. Detectó un hallazgo real (`catch (e)` sin uso en `theme-init.js`), corregido con `catch {`. Archivos futuros en `public/` quedan cubiertos.
- RDD (evaluación acumulada, `assess --committed-only`):
  - Rama completa `3afba2d..HEAD`: high (hot path auth, 1746 líneas). Excedió el presupuesto de lentes (`lens_context_budget_exceeded`) y el binario indicó dividir; la división respeta el contrato.
  - `bd7f342` (feat identidad/tema, 838 líneas) sola: medium/`under_budget`, no se revisa sola. Quedó **sin revisión nativa**: la revisión cubrió `42d5bc8` con base en `bd7f342`.
  - `42d5bc8` (14 archivos, 108 líneas, high por `AdminMfaPage.tsx`): revisada, aprobada y reconocida; el límite revisado avanza a `42d5bc8`.
  - `42d5bc8..HEAD` (4 commits de refactor, test, docs, lint): medium/`under_budget`, `review_due=false`, pendiente por contrato hasta un commit high-risk o pedido del usuario.
  - Acumulado `bd7f342..HEAD` da high (mismo hot path, ya revisado en `42d5bc8`).

### L6 — 2026-12-20 (revisión nativa de bd7f342, pedida por el usuario)
- Consentimiento `granted` (candidato medium, 25 archivos, 838 líneas; lentes risk, reliability, readability). Resultado **approved**, autoridad quemada. Lente risk (seguridad, CSP de `theme-init.js`, persistencia, auth): sin hallazgos. Con esto `bd7f342` y `42d5bc8` quedan revisados; el resto de la rama es medium/`under_budget`.
- 10 hallazgos informativos; verificados antes de actuar:
  - Corregidos: R2-001/002/003 (comentarios), R2-004 (una sola lectura de almacenamiento), R2-005 (test que ata clave y valores de `theme-init.js` a los del proveedor), R2-007 (excepción de imágenes limitada a `/brand/logo-`), R3-002 (navegadores sin `MediaQueryList.addEventListener`; test RED con `TypeError`, luego verde).
  - Sin cambio: R2-006 (falso: `restoreMocks: true` en `vite.config.ts` restaura los espías); R3-001 (las opciones de aspecto no cierran el menú a propósito, igual que el prototipo aprobado, donde solo «Cerrar sesión» lleva `data-cierra`; ahora documentado); R3-003 (sincronizar pestañas es una mejora, no un defecto).
- Interacción con los commits posteriores: vitest 131 archivos / 2296 tests, lint, tsc, build y la auditoría de 60 casos sobre el HEAD final (axe, desborde, fuente, errores): 0 hallazgos.

### L7 — 2026-12-21 (U1 integrada; U2 implementada)
- U1: PR #151 integrado por merge commit `ffc2989` con 18/18 checks. CI de main: el shard 1 de e2e falló en `npx playwright install --with-deps chromium` (paso de instalación, 9 s, sin relación con el código); se reintentó solo el job fallido y pasó, run en success.
- U2 (ruta inline, rama `feat/9bis-u2-primitivas-ui`): Button (danger, soft, size=icon, loading), Textarea, Status, Tabs, Tooltip, Dialog y Toast en `components/ui`, API previa intacta; ninguna pantalla existente las consume todavía (lo hacen U3+).
- Fidelidad: `danger` y `soft` replican las variantes del prototipo (contorno rojo / texto verde sin relleno). Desvío deliberado: en `loading` el botón conserva la etiqueta visible junto al spinner (el prototipo la oculta) para que la acción siga legible.
- Hallazgos propios: un primer `danger` sólido fallaba contraste en oscuro (2,73:1) → se adoptó la variante del prototipo y no se agregaron tokens; el Tooltip se salía de pantalla en 390 px → se invierte a la izquierda (test).
- Evidencia: tests RED (módulos ausentes / variantes inexistentes) y luego verdes; vitest 138 archivos / 2323 tests, lint, tsc, build. Arnés visual fuera del repo (`~/banfield-patin-evidencias/9bis/u2/`): 4 anchos (1440, 820, 390 y 640×360 a 2x) × claro/oscuro: axe 0, sin desborde, objetivos ≥ 44 px, Escape cierra el diálogo. Diferencial de las 6 pantallas reales × 3 anchos × 2 temas + zoom 200 % (60 capturas) byte a byte contra U1: 0 diferencias.
- Verificación independiente (Risk: item 3 por tocar Button/Field compartidos): 30 240 combinaciones de props sobre ~419 usos reales, HTML viejo vs nuevo: 0 diferencias salvo el orden de `px-4` dentro del atributo `class` (mismo conjunto de clases; twMerge sigue dejando ganar a `px-2`/`px-0`/`p-6`). `asChild` + `disabled`/`type`, ref y `aria-busy` sin fugas. Suite 138/2323 verde. Sin scratch residual. RDD: `assess` medium, `under_budget`, `review_due=false` (pendiente por contrato; se revisa solo si el usuario lo pide).

### L8 — 2026-12-21 (U3 implementada)
- U3 (ruta inline, rama `feat/9bis-u3-appshell`, Risk: item 3, navegación compartida por todas las pantallas ADMIN): AppShell común con 3 modos reales (≥64rem sidebar 17rem⇄4.5rem; 48–64rem riel fijo que se despliega encima; <48rem barra + drawer `dialog` modal con foco atrapado, `inert` cerrado, scroll bloqueado). Preferencias `bp-nav` y `bp-nav-grupos` validadas; grupo de la página actual siempre abierto; migas «Dónde estás»; menú de cuenta (identidad, apariencia, cerrar sesión).
- Desvíos deliberados: landmark de navegación sigue llamándose «Principal» (lo usan tests y e2e; el prototipo usaba «Secciones de administración»); el shell no usa `ul/li` (varias pantallas cuentan roles `list/listitem`); el cierre de sesión ADMIN pasa al menú de cuenta (diseño aprobado), por eso se actualizaron tests/e2e que hacían clic en el botón del sidebar, sin cambiar sus aserciones; `scroll-padding-top: 5rem` por la cabecera fija.
- Hallazgos propios: axe marcó el subtítulo de marca (tono claro sobre sidebar claro) → `tone="dark"`; `menuitemradio` del drawer sin padre `menu` → `role=menu`. Latente en main: `getByText('Activa')` ambiguo en `auth.real.spec.ts` (strict mode) → `exact: true`, commit aparte.
- Evidencia: vitest 140 archivos / 2340 tests, tsc, eslint, build; auditoría real-app con /api simulado: 96 casos, 0 hallazgos (axe, desborde, objetivos ≥44px, errores de consola, drawer con foco interno y cierre de sesión alcanzable) en 1440, 1280×540, 820, 1000×640, 390, 740×360, 640×360 y 512×384 (equivalentes de zoom 200 %). Los e2e `*.real` sólo corren en CI. RDD: assess medium / `under_budget`, sin revisión debida.

### L9 — 2026-12-21 (U3 integrada; U4 implementada)
- U3 aprobada visualmente e integrada (PR #153, merge `3abd874`, CI 18/18 tras relanzar un shard con 1 fallo aislado en `vinculos-vinculacion.real.spec.ts:105`, que pasó al reintentar).
- U4 (ruta inline, rama `feat/9bis-u4-familia-contadores`, Risk: item 2 e item 3, sólo lecturas: aislamiento entre familias, banderas, navegación compartida). Pedido del usuario: «Migrar FamiliaLayout al AppShell compartido», «Implementar los contadores con datos reales, ocultándolos cuando sean cero», «Evitar consultas innecesarias», «Respetar las feature flags y el aislamiento entre familias», «No modificar reglas de negocio».
- Decisiones: sin backend nuevo. ADMIN reutiliza `GET /admin/inicio` (misma clave que el panel; `null` = módulo apagado) para Documentos pendientes y Aptos físicos. FAMILIA reutiliza `GET /familia/pendientes` (misma clave que el panel de inicio, ahora `familyPendingKey` con `identityKey`, mismo patrón de aislamiento que el resto) sólo si «Competencias» está visible. `staleTime` 60 s, `gcTime` 0, sin sondeo. **No se cablea el contador de «Solicitudes familiares»** (el prototipo mostraba 2): no hay lectura agregada; la bandeja admin devuelve `pendientes` pero con la bandera apagada responde 503 en cada página. Queda propuesto, no implementado.
- Menú FAMILIA con los grupos aprobados (docs/9bis/02); las entradas nuevas llevan a rutas existentes que ya explican su estado si el módulo está apagado; «Competencias» conserva su regla de visibilidad.
- Cambios de accesibilidad: el salto al contenido pasa a ser el primer foco de la página (antes quedaba tras el menú); los títulos de grupo son `<p>` y no encabezados (contaminaban el esquema de la página).
- Tests/e2e adaptados: cierre de sesión y identidad en el menú de cuenta; las pruebas que listan peticiones excluyen las del shell (`SHELL_READS`: sesión y `/admin/inicio`); `tutores-por-verificar` ya aserta el orden dentro del grupo; el e2e que comprobaba que la barra inferior no tapaba el foco pasa a comprobar la cabecera fija; el e2e móvil de 360 px se reescribió para el panel. Los `*.real` sólo corren en CI.
- Evidencia: vitest 142 archivos / 2355 tests, tsc, eslint, build; auditoría real-app con /api simulado: 212 casos, 0 hallazgos (axe, desborde, objetivos ≥44px, consola, drawer). RDD: assess medium / `under_budget`.

### L10 — 2026-12-21

El usuario: «Apruebo visualmente U4. Autorizo integrar el PR #154 mediante merge commit y verificar la CI posterior de main. Cuando esté en verde, comenzá U4-BIS. […] Presentame los resultados antes de integrar U4-BIS. No avances con U5, no actives banderas, no despliegues ni inicies Fase 10.»

U4 integrada (`285c4c8`); CI de `main` en verde. U4-BIS en la rama `feat/9bis-u4bis-contador-solicitudes`.

Decisiones: «requiere intervención administrativa» = estado `PENDIENTE` (una observada espera a la familia). Se suman solo los tipos cuyo módulo está encendido (alta, responsabilidad, correcciones). Campo nuevo y opcional en el contrato. La relectura ocurre al resolver (con éxito o error); los cambios hechos por las familias se ven al vencer los 60 s y volver a la ventana o recargar, sin sondeo.

Evidencia (PR #155, sin integrar): backend `3d57684` + `07f4670`, frontend `554a4ee` + `ee54fc1` + `8eb37f3`. RED: 2 tests de contador fallaban antes de implementar; el test del 409 falla si se quita la relectura. Verificador independiente: encontró que el test de base cambiaba el estado por SQL (lo rechaza el trigger), corregido. Revisión nativa (riesgo y confiabilidad) aprobada y reconocida. CI 18/18.

### L11 — 2026-12-22

El usuario autorizó integrar el PR #155 (hecho: `678ad8d`) y la unidad U4-TER antes de U5; presentar el resultado antes de integrarla. La CI del cierre documental tuvo un fallo intermitente en `link-athletes.test.tsx` («Página 2 de 2»), verde al reejecutar el job.

U4T.1: auditoría en Chromium (6 vistas × 2 temas, axe, recorte y desborde) sin hallazgos; las capturas mostraron que el número tapaba el icono y que «99+» se recortaba, corregido antes del commit.

U4T.2: requiere un valor nuevo `tipo=TODAS` en `GET /admin/solicitudes-familiares`; propuesta presentada, sin código.

Aprobación del contrato (2026-12-22, literal): «Apruebo el cambio de contrato con tipo=TODAS para completar U4-TER.» Condiciones: «Mantener la compatibilidad del endpoint cuando se omite tipo.» «Mostrar únicamente solicitudes de módulos habilitados.» «Mantener permisos y aislamiento por escuela.» «Utilizar una única consulta paginada con orden determinista.» «Garantizar coherencia entre el contador y la bandeja.» «Mostrar el tipo de solicitud en cada fila.» «Actualizar OpenAPI y la documentación correspondiente.» Navegación: «Al ingresar desde el menú, abrir explícitamente con tipo=TODAS y estado=PENDIENTE.» «Conservar el comportamiento anterior de los enlaces guardados que tengan únicamente tipo=X, mostrando todos los estados.» «Respetar los filtros explícitos de la URL.» «Mantener los filtros al regresar desde el detalle de una solicitud.» «Documentá el orden de despliegue, primero backend y después frontend.»

Verificador independiente U4-TER (2026-12-22): tres bloqueos, corregidos en una tanda: la limpieza de dos tests de base de datos no borraba las tablas de corrección, y la miga de pan perdía el filtro «incorporación, todos los estados». Frontend 2369 tests; `./mvnw verify` verde; tests `db` y Playwright solo en CI.

RDD U4-TER (2026-12-22): revisión riesgo + confiabilidad aprobada y confirmada (linaje review-2f04320a6e5b2856). Un aviso no bloqueante (R3-001, tope «99+» en el menú abierto) corregido después: número exacto donde hay lugar, «99+» solo sobre un icono. La CI tuvo un fallo intermitente ajeno en `correcciones-adulto.test.tsx` (el UUID aleatorio contenía «999»).

Cierre U4-TER (2026-12-22): el usuario la aprobó («Apruebo U4-TER.») y autorizó integrar el PR #156 con merge commit tras el cierre ODD y la CI en verde. Pendiente aparte: corregir las pruebas intermitentes `link-athletes` y `correcciones-adulto` en un PR propio, antes de U5.

### L12 — 2026-12-22

El usuario: «Apruebo U4-TER. Publicá el cierre ODD […] integrá el PR #156 […] corregí en un PR independiente las pruebas intermitentes link-athletes y correcciones-adulto […] Una vez verificado main, comenzá U5 según el plan ODD aprobado.» Hecho: #156 (`faaf99f`) y #157 (`65b7541`) integrados con `main` en verde. Causas: el selector de deportistas volvía a la página 1 a los 300 ms de abrirse; una prueba buscaba «999» y el UUID aleatorio podía contenerlo. Queda una tercera igual, sin tocar: `ContactoDeportistaHttpDbTest` busca «5555».

U5: el prototipo enlaza el acceso administrativo desde el login familiar; la aplicación no lo hace por decisión previa (`docs/REQUERIMIENTOS.md`, prueba en `auth-flows.test.tsx`). Se mantiene el comportamiento actual y se consulta en la revisión. Auditoría en Chromium: 11 estados × 4 anchos × 2 temas, sin hallazgos (axe, desborde, objetivos táctiles).

### L13 — 2026-12-22

El usuario aprobó U5 con dos decisiones: «Mantener separado el acceso administrativo del login familiar.» y «Reemplazar la frase sobre la carga de documentos por «Gestioná la información de tus deportistas desde cualquier dispositivo».» Autorizó integrar el PR #158 con la CI en verde, corregir `ContactoDeportistaHttpDbTest` en un PR propio y comenzar U6.

### L14 — 2026-12-22

El usuario autorizó U6 (implementación, commits y PR; sin integrar; sin U7). PR #158 integrado (`dd1e3af`). La prueba intermitente quedó en el PR #159 (CI 18/18), sin autorización para integrarlo. U6.1 implementado con datos existentes; lo que falta del pedido y del prototipo (estados por deportista, familias, desglose de empadronamiento) necesita ampliar contratos y se presentó como propuesta. El verificador y la revisión nativa se harán con el alcance ya decidido.

### L15 — 2026-12-22

El usuario: «Apruebo la ampliación del contrato backend propuesta para completar U6.» Además: integrar el #159 (hecho, `c85cc93`); quitar «Tu sesión» si el menú de cuenta ya la informa; evaluar «Actividad reciente» presentando antes su impacto técnico y de privacidad; confirmar participación dentro de Competencias con acceso directo desde el inicio; no integrar U6 sin aprobación; no avanzar con U7. Backend y frontend van en PR separados (autorizado): #161 se integra y despliega primero.

### L16 — 2026-12-22

Verificador independiente: tres bloqueos en especificaciones E2E que esperaban el inicio anterior, corregidos. RDD: #161 y #160 revisados (`approved` y confirmados), solo avisos; se aplicaron los de cobertura y un comentario. Pendiente: CI, propuesta de «Actividad reciente» y aprobación visual.

### L17 — 2026-12-22

La CI (shard 1) rechazó la clave `dni` en `/api/familia/pendientes`: las pruebas de privacidad del portal la prohíben. El campo pasa a llamarse `estadoDni`; las pruebas de privacidad no se modifican.

### L18 — 2026-12-22

El usuario acepta dejar «Actividad reciente» fuera de U6 («Mantengamos intacta la política de auditoría existente») y pide S14–S17 antes de aprobar, sin integrar, sin U7, sin banderas ni despliegues. No hizo falta ampliar el contrato: ya existían `GET /api/familia/competencias/{id}` y `GET /api/familia/documentos/disponibilidad`.

Verificador independiente: un bloqueo (la ficha seguía ofreciendo cargas con la carga apagada), corregido junto con sus observaciones baratas. RDD: assess `medium`, `under_budget`, sin revisión nueva. Vitest 2387, tsc, eslint y build en verde; Chromium 100 combinaciones sin hallazgos. Los tests de base corren solo en CI.

S17: `estadoDni` es el enum `EstadoRequisito` (`CUMPLIDO`, `EN_REVISION`, `OBSERVADO`, `FALTA`) calculado solo con los dos lados del DNI del deportista. La respuesta lleva además `nombre` y `apellido` de los deportistas propios, como antes de U6.

Límites conocidos: la tarea «Responder la convocatoria» de «Tus pendientes» solo trae el nombre; abre esa competencia cuando el nombre la identifica y si no va al listado. La expansión muestra hasta 100 deportistas.

Pendiente: CI sobre los commits definitivos y aprobación visual del usuario. No integrar antes.

### L19 — 2026-12-22

El usuario aprueba los cuatro ajustes (S14–S17) y autoriza una última ampliación focalizada del contrato para S18–S21, en ambos PR, que quedan abiertos para la aprobación visual definitiva. Sin U7, banderas ni despliegue.

`Tarea.competenciaId` es el id público de `/api/familia/competencias/{id}`; se omite en las demás tareas. El portal ya no busca por nombre; contra un backend anterior enlaza al listado. Reemplaza el límite anotado en L18.

Verificador independiente: sin bloqueos. RDD: assess `medium`, `under_budget`, en las dos ramas. Vitest 2388, tsc, eslint, build y `./mvnw verify` en verde; las pruebas de base (nombres idénticos, 53 competencias, pérdida de acceso) corren solo en CI.

Observado: la tarjeta «Competencias» del inicio sigue contando y listando las primeras 50 (anterior a U6.6, no afecta el enlace). La prueba `deportista-documentos` «HTTP 502 INTEGRIDAD_FALLIDA» falló una de cuatro corridas locales; U6 no toca esa área.

Pendiente: CI de los commits definitivos y aprobación visual del usuario.

### L20 — 2026-12-22

El usuario aprueba U6 y autoriza integrar con merge commit #161 y después #160, verificando los controles antes de cada integración y la CI de `main` antes de continuar. #161 integrado con 18/18. Después: corregir en un PR independiente la prueba intermitente «HTTP 502 INTEGRIDAD_FALLIDA» (se integra con todos los controles aprobados) y comenzar U7, sin integrarlo antes de su revisión. Sin U8, banderas, despliegue ni Fase 10; las notificaciones siguen en el backlog futuro.

Pendiente para U10 (pedido del usuario): «resolver el límite de 50 competencias y garantizar la coherencia entre los contadores y «Tus pendientes»».

### L21 — 2026-12-22

#160 integrado. La prueba intermitente se corrige en el PR #162 (solo la prueba: el foco se mueve en un efecto y se afirmaba sin esperarlo). Comienza U7 en `feat/9bis-u7-ficha`. Relevamiento: el listado no puede mostrar categoría, divisional, documentación, apto ni empadronamiento sin ampliar el contrato (hoy sería una consulta por fila).

### L22 — 2026-12-22

#162 integrado tras 18/18 y `main` en verde. U7.1–U7.3: ficha con cinco pestañas (`pestana` y `temporada` en la URL, estados en la cabecera desde el resumen existente), los enlaces de revisión abren «Documentación», listado con filtros plegables y estados con icono, formularios agrupados. Sin cambios de contrato. Se conservan dos decisiones de privacidad previas: el término de búsqueda no viaja en la URL ni en el estado de navegación, y el listado no lee la fecha de nacimiento (el prototipo muestra la edad: decisión pendiente del usuario). vitest 2388/2388, tsc, lint y build en verde; las E2E se ajustaron a las pestañas y se comprueban en CI (sin Docker local).

### L23 — 2026-12-22

Verificador independiente (solo lectura): 2 bloqueantes (editar y los enlaces del resumen perdían pestaña, temporada y filtros) y 5 menores. Corregidos en ff05b53: los dos bloqueantes, estados de cabecera tras revisar o corregir un apto, estado del deportista fuera de las pestañas, aviso con el empadronamiento deshabilitado y foco de las pestañas. Queda un menor: «Ver apto» puede quedar desplazado mientras cargan los documentos de arriba. RDD assess: riesgo medio, `under_budget`, sin revisión nativa. CI del PR #163 en 9b7def3: 18/18. Demostración (backend simulado de las pruebas, datos sintéticos) y comparativas fuera del repositorio; 80 combinaciones de pantalla, ancho y tema sin desbordes ni infracciones axe. #163 queda sin integrar.

U7.4, propuesta pendiente de aprobación: ampliar de forma aditiva `GET /api/admin/deportistas` con los filtros opcionales `temporadaId` (por omisión la activa) y `categoria`, y con datos por fila de esa temporada: categoría, rama, divisional y número de corredor, estado del DNI, del apto y del empadronamiento (nulos con su módulo deshabilitado). Consultas por lotes en número fijo, sin migración ni cambios de reglas; el DNI sigue enmascarado.

### L24 — 2026-12-22

Pedido del usuario (verbatim en S23–S27): aprueba la ampliación del contrato del listado. Decisiones: respuesta aditiva; `fechaNacimiento` ya existía en la fila antes de U7, se conserva por compatibilidad, no se usa para la edad y el frontend no la lee (se informa al usuario). Las opciones de categoría y divisional viajan en la misma respuesta. Riesgo: ítem 2 (aislamiento por escuela en consultas nuevas), así que lleva verificador independiente.

### L25 — 2026-12-22

U7.5 y U7.6 implementadas. Verificador independiente del contrato: sin defectos de producción; bloqueó por dos pruebas de base de datos con número de corredor repetido y faltaba el `404` en OpenAPI, corregidos en b87fa4d (también el colapso de espacios del filtro). Quedan como observaciones: las opciones de categoría y divisional incluyen las de deportistas inactivos; `LinkAthletes` y la comprobación de alta pagan las consultas de estados; una página enorme podría dar 500 (anterior a U7). Local: backend `./mvnw test` 1706, frontend 2395 pruebas, tsc, lint y build; 80 capturas con axe sin problemas. Pendiente: CI, revisión nativa del backend y aprobación visual. No se integra.

### L26 — 2026-12-22

CI de #164 (b87fa4d) y #163 en 18/18. Revisión nativa de #164 consentida por el usuario («Revisar este cambio»), lentes riesgo y confiabilidad: aprobada y reconocida (linaje review-c7edf78cdd58da69). Una sugerencia no bloqueante (R3-001, `ListadoDeportistasDbTest.java:161-165`, prueba de aislamiento). El frontend quedó en riesgo medio bajo presupuesto: sin revisión nativa. Pendiente: aprobación visual del usuario. No integrar U7 ni empezar U8.

### L27 — 2026-12-23

Pedido del usuario (verbatim en S28–S31). Auditoría de S28: piden el listado `AdminDeportistasPage`, `LinkAthletes`, la verificación del alta (`AdminDeportistaNuevoPage`) y el auxiliar de `deportistas-consulta-alta.real.spec.ts`; ninguno lee `fechaNacimiento` (el esquema del frontend, también el de `main`, lo descarta). La extensión y los scripts no usan el endpoint. No hay incompatibilidad: se retira.

### L28 — 2026-12-23

`fechaNacimiento` retirada del listado (sigue en el detalle). `incluirEstados` es `false` por omisión: vínculos y verificación del alta no hacen consultas de estados; el listado integral lo pide. Las opciones salen de la temporada y el estado elegidos; un filtro que nadie tiene se retira de la dirección con un aviso. Además se corrigió la pérdida del primero de dos cambios de filtro muy seguidos, detectada con la demo.

Verificador independiente: un bloqueo (una respuesta en caché podía retirar un filtro vigente), corregido en 018c559 con prueba que falla sin el arreglo; recomprobado. Notas del aviso (anuncio y persistencia), corregidas. Revisión nativa de 5f44dc9 consentida («Revisar este cambio»), riesgo y confiabilidad: aprobada y reconocida (linaje review-8772474f954c9834). R1-001, informativa: sin `incluirEstados` los campos nuevos van nulos; sin impacto, nunca estuvieron en `main`. Integración pendiente de la aprobación visual: #164 y después #163.

### L29 — 2026-12-23

El usuario aprueba U7 y autoriza integrar #164 y después #163 con merge commit, verificando los controles antes de cada integración y la CI de `main` después. #164 integrado (`ce4ff77`) y #163 integrado (`899f294`), 18/18 antes de cada uno y `main` en verde después de cada uno. Autoriza U8 (S32–S37).

Relevamiento: solicitudes, invitaciones, verificación de tutores y auditoría se rediseñan con los contratos actuales. La bandeja de solicitudes no trae datos declarados por diseño (`docs/FAMILIAS-DEPORTISTAS.md`) y no se amplía. El listado de familias solo trae cantidades: mostrar los nombres de los integrantes requiere ampliar su contrato (U8.4). Entregas encadenadas: U8.1, U8.2 y U8.3.

### L30 · 2026-12-23 · U8.1 implementada

Solicitudes de ADMIN y FAMILIA con estados diferenciados por palabra, color e icono; bandeja con filtros plegables, «Limpiar filtros» y familia identificada al abrir por URL sin pedidos extra; comparación única para correcciones y coincidencias por DNI. `FilterPanel` se extrae del listado de deportistas y `Comparison` queda compartido. Confirmaciones y contratos sin cambios.

Evidencia: vitest 2403/2403, tsc, eslint y build en verde; 120 capturas (320, 390, 820 y 1280 px, ambos temas) sin desborde horizontal ni fallas de axe. E2E en CI. Verificador independiente y RDD: pendientes en U8.5.

Risk: none (presentación; el listado de deportistas comparte `FilterPanel` y conserva sus pruebas).

### L31 · 2026-12-23 · U8.2 implementada

Invitaciones: estados con palabra, color e icono; filtros por estado y por familia (`familiaId`, ya admitido por el backend) en la URL; enlace a la familia. El enlace de un solo uso sigue solo en memoria. Tutores por verificar: datos en grilla y estados unificados; se corrige un enlace cuyo nombre accesible no incluía el texto visible. Auditoría: eventos agrupados por día, períodos rápidos, filtros plegables, URL con filtros, página y ancla, y enlace a los recursos con pantalla propia. Cada consulta sigue siendo un único pedido y no se agregan relecturas automáticas; la política de auditoría no cambia.

`StatusBadge` pasa a usar `Status`, con lo que todas las pantallas que ya lo usaban ganan icono.

Evidencia: vitest 2412/2412, tsc, eslint y build en verde; 24 capturas sin desborde ni fallas de axe. E2E en CI.

Risk: none (presentación y lectura; sin cambios de contratos ni confirmaciones).

### L32 · 2026-12-23 · U8.3 implementada

Listado de familias con filtros plegables y cantidades en columnas. La ficha muestra primero a los integrantes (tutores y deportistas), después las cuentas y al final el estado, con su confirmación intacta. Los filtros y la página del listado acompañan a la ficha, al tutor y a sus formularios, incluso al salir con cambios sin guardar; el texto buscado nunca viaja. Formularios de tutores, adultos y datos propios agrupados por sección. En FAMILIA, adultos en tarjetas y estado visible en «Mis datos». Las etiquetas que no son estados (`Tag`) dejan de tener icono y color de estado.

Evidencia: suite completa 2414 de 2415; la restante esperaba el motivo de observación en un solo texto, se corrigió y se repitieron las carpetas afectadas en verde. tsc, eslint y build en verde; 64 capturas sin desborde ni fallas de axe. E2E ajustado: en teléfonos los filtros se abren antes de medirlos.

Risk: none (presentación y navegación; sin cambios de contratos, permisos ni confirmaciones).

### L33 · 2026-12-23 · Verificación independiente de U8 y propuesta de contrato

La verificación encontró dos e2e que el cambio dejaba obsoletos (auditoría en teléfono con filtros plegados; texto ahora repetido en datos declarados y comparación) y un defecto: la coincidencia por DNI marcaba «Distinto» lo que la familia no declaró. Corregido: esos datos dicen «No declarado» y no cuentan como diferencia. También: volver a la primera página de auditoría muestra lo más nuevo, una página sin ancla se ignora, paginar conserva los filtros sin aplicar y el aviso de activar o desactivar aparece junto al control. La CI de #165 y #166 había fallado solo por el segundo e2e.

RDD: riesgo medio, `under_budget`; no corresponde revisión nativa.

U8.4, propuesta sin implementar, a la espera de decisión: `GET /api/admin/familias/listado?incluirIntegrantes=true` agrega a cada fila los nombres y apellidos de tutores y deportistas activos vinculados, sin DNI ni contacto, y permite buscar por ellos solo con ese parámetro. Alcance por escuela, dos consultas agrupadas por página, sin N+1; sin el parámetro, la respuesta y la búsqueda no cambian.

Evidencia: vitest 2415/2415, tsc y eslint en verde.

### L34 · 2026-12-23 · U8.4 aprobada; backend implementado

Pedido del usuario: «Apruebo la ampliación del contrato para completar U8 mediante incluirIntegrantes=true.» Requisitos funcionales: «Mostrar nombre y apellido de los tutores y deportistas activos vinculados.» «Diferenciar visualmente tutores y deportistas.» «Permitir buscar por nombre de familia, nombre o apellido de sus integrantes.» «Admitir búsquedas parciales, sin distinguir mayúsculas, minúsculas ni acentos.» «Evitar familias duplicadas cuando coincidan varios integrantes.» «Aplicar la búsqueda antes de paginar.» «Mantener los filtros existentes.» «Contemplar familias sin deportistas o sin tutores activos.» Diseño: «Mantener la coherencia visual con U7.» «Mostrar los integrantes directamente en el listado.» «En familias numerosas, utilizar una expansión progresiva mediante «Ver más».» «Adaptar la presentación a tarjetas en celular cuando corresponda.» «Evitar desbordes y contemplar nombres largos.» «Mantener ambos temas y accesibilidad.» Privacidad y rendimiento: «No incorporar DNI, fechas de nacimiento, correos, teléfonos ni domicilios.» «Respetar estrictamente el aislamiento por escuela y los permisos administrativos.» «No persistir búsquedas que contengan datos personales.» «Evitar registrar términos de búsqueda sensibles en logs.» «Mantener compatibilidad cuando se omite incluirIntegrantes.» «Utilizar consultas agrupadas, sin N+1.» «No incorporar migraciones sin autorización previa.» Entrega: «Autorizo implementar la ampliación mediante los dos PR adicionales propuestos, backend y frontend.» «Actualizar OpenAPI, documentación y ODD.» «Incorporar pruebas de búsqueda, coincidencias múltiples, paginación, aislamiento, privacidad y rendimiento.» «Cumplí verificación independiente, RDD y CI según corresponda.» «Dejá disponible la demo actualizada con diferentes composiciones familiares y comparativas visuales.» «No integres todavía ningún PR de U8.» «No avances con U9, no actives banderas ni despliegues.»

Decisiones: la búsqueda alcanza solo a quienes la fila muestra; las filas no llevan ids de integrantes; `cantidadTutores` no cambia de significado; los acentos se quitan con `normalize` en la consulta, sin extensión ni migración. Dos consultas de nombres reemplazan a los dos conteos: siguen siendo 4 sentencias. La prueba de logs encontró que, con la raíz en `DEBUG`, Spring escribía la URL completa de cualquier listado; se fijaron en INFO los dos loggers que lo hacían.

### L35 · 2026-12-23 · U8.4-B implementada

El listado muestra tutores y deportistas en columnas separadas, con encabezado e ícono propios; en celular cada familia es una tarjeta con sus dos grupos. Se ven hasta tres nombres por grupo y «Ver más» despliega el resto en el lugar. Lo que coincide con la búsqueda se resalta y, si estaba plegado, la familia aparece desplegada. El texto buscado sigue sin llegar a la dirección ni al almacenamiento. El filtro de familia de otras pantallas usa el contrato sin integrantes.

Evidencia: vitest 2421/2421, tsc, eslint y build en verde; 32 capturas del listado (320, 390, 820 y 1280 px, ambos temas; normal, desplegado, con búsqueda y sin resultados) sin desborde ni fallas de axe. En la demo hay familias numerosas, sin deportistas, sin tutores activos y con nombres largos.

### L36 · 2026-12-23 · Verificación independiente de U8.4

Tres hallazgos, corregidos en una tanda y con prueba: los nombres de los integrantes tapaban el enlace de la fila (bloqueante); un nombre guardado con espacios de más no se encontraba (ahora la consulta también los junta); «Ver menos» impedía desplegar la familia en una búsqueda posterior. Privacidad, permisos, aislamiento, compatibilidad y cantidad de sentencias, sin observaciones; en un servidor real con la raíz en `DEBUG`, lo buscado no apareció en los logs.

RDD: riesgo medio en ambos PR, `under_budget`; no corresponde revisión nativa.

### L37 · 2026-12-23 · Filtro de auditoría pisado en equipos lentos

Los E2E de #168 fallaron en las dos corridas en la prueba de auditoría de F9, ajena a ese PR. Era un error real de U8.2 (#166): la dirección se aplica en una transición y, al llegar, el formulario volvía al filtro anterior aunque ya se hubiera elegido otro. Con el procesador limitado se reproducía en 7 y 10 de cada 10 intentos. Ahora el formulario solo sigue a la dirección cuando el cambio no salió de él; corregido en #166 con prueba (rojo y verde) y propagado a la pila. Las dos pruebas largas de contexto de #167 tienen más tiempo, porque con la máquina cargada pasaban de 5 s.

### L38 · 2026-12-23 · U8 aprobada

El usuario: «Apruebo U8. Autorizo integrar mediante merge commit los siguientes PR en orden: #165 → #166 → #167 → #168 → #169. Antes de integrar, realizá una verificación independiente focalizada del último arreglo de los filtros de Auditoría del #166. Verificá los controles obligatorios de cada PR y la CI posterior de main antes de continuar con el siguiente.» «Registrá como requisito obligatorio previo a producción en Fase 10 la configuración de los logs del hosting para evitar registrar parámetros sensibles.»

- Verificación focalizada del arreglo de Auditoría: apto para integrar, sin bloqueantes. Un hallazgo menor: una fecha con un año de seis dígitos seguía a la vista aunque no se aplicaba. Corregido con prueba (rojo y verde) en #169.
- El requisito de los logs quedó en `docs/ROADMAP.md` §1.3 y `docs/SEGURIDAD.md` §6.

### L39 — 2026-12-23 — U8 integrada y comienzo de U9

- #165 a #169 integrados en orden con merge commit; CI de `main` en verde después de cada uno. `main` en 740018e.
- U9 en tres entregas. No hace falta ampliar contratos: el checklist, los totales y los estados que se muestran ya vienen del backend.
- Problemas encontrados en las pantallas actuales: el checklist federativo muestra códigos internos (`codigoPostal`, `SIN_LICENCIA`) y no lleva a donde se resuelve; un apto que falta dice «Vigente hasta…»; el mismo documento figura «Cargado» en una lista y «En revisión» en otra; los diálogos de transferencias, licencias y trámite se cierran al fallar y pierden lo escrito; volver al panel pierde la temporada y los filtros.

### L40 — 2026-12-23 — U9.1: documentos y aptos

- Un solo vocabulario de estados: Falta, En revisión, Aprobado, Observado y Vencido, cada uno con su color e ícono. Antes el mismo documento decía «Cargado» o «En revisión» y un apto aprobado decía «Cumplido».
- Vigencia del apto: solo un apto aprobado dice «Vigente hasta…», con los días que quedan. Los demás dicen «Una vez aprobado, vale hasta…». Los días son informativos: no crean un estado «por vencer».
- ADMIN decide junto al archivo abierto, con las mismas confirmaciones. Si la revisión no se pudo confirmar, el motivo escrito se conserva.
- Volver desde una ficha abierta en «Documentos pendientes» o «Aptos pendientes» lleva a esa lista con su filtro y página. En el estado de navegación solo viajan el nombre de la lista y los filtros validados.
- FAMILIA: las instrucciones de carga aparecen solo cuando hay algo para cargar.
- RED con 16 fallas y GREEN; tsc y eslint limpios; 56 combinaciones (dos temas, 320 a 1280) sin desborde ni violaciones de axe.
- Risk: none. No cambian contratos, permisos ni reglas.

### L41 — 2026-12-23 — U9.2: empadronamiento

- Checklist federativo: progreso, primero lo que falta, en palabras y con el enlace a la pantalla donde se resuelve. Lo que depende de la familia o del servidor lo dice y no ofrece un enlace inútil. Los códigos internos ya no se muestran.
- Trámite: tres pasos (Preparar, Presentar, Confirmar) y qué sigue en cada estado. Las confirmaciones y las acciones por estado no cambian.
- Contexto: «Volver al panel» conserva temporada, estado y página; una ficha abierta para resolver un requisito vuelve al trámite. En el estado de navegación viajan identificadores y filtros validados, nunca la búsqueda.
- Presentación federativa: si otra sesión cambió el envío, se conservan la explicación escrita y el motivo del rechazo (antes se perdían los dos).
- FAMILIA: mismo orden y mismo vocabulario; «Pendiente» pasa a «Falta».
- RED con 8 fallas contra el código anterior y GREEN; 48 capturas en claro sin desborde ni fallas de axe.
- Hallazgo previo, fuera del rediseño: el backend admite que la familia cargue `SOLICITUD_LICENCIA` y `CERTIFICADO_WADA` y que ADMIN los revise, pero ninguna pantalla lo ofrece. Sin eso el checklist no se completa desde la interfaz. Queda para decisión del usuario.
- Risk: none. No cambian contratos, permisos ni reglas.

### L42 — 2026-12-23 — U9.3: licencias, pagos, aranceles y transferencias

- Totales: dos preguntas, dos bloques. Lo recaudado, dividido en transferido y pendiente de transferir; lo pendiente de cobro, aparte. El cambio a Nacional sin pago sigue separado y no se suma. Los importes son los del servidor; la barra solo ilustra la proporción.
- Transferencias: filas compactas, filtro en la dirección con la cantidad de cada estado, y vuelta a la lista con ese filtro después de abrir una licencia. El diálogo nombra al deportista y el importe, y avisa una fecha anterior al pago antes de enviar.
- Licencias: el trámite ante la federación y el pago son bloques separados. «Hacer efectivo el cambio» enumera todo lo que falta, no solo lo primero. Si falta el arancel, el error lleva a configurarlo.
- Errores: un rechazo definitivo mantiene el diálogo con lo escrito. Una respuesta incierta lo cierra, muestra lo que tiene el servidor y devuelve lo escrito al reabrir. Si además falla la relectura, la pantalla ya no se vacía (antes se perdían la observación y el comprobante elegido).
- La fecha máxima usa el día de Buenos Aires y no el del navegador.
- FAMILIA: los estados de la licencia tienen color e icono; la situación es una etiqueta neutra.
- Las confirmaciones, los permisos y la regla de un solo pago completo no cambian.
- RED con 8 fallas contra U9.2 y GREEN; suite completa 147 archivos, 2447 pruebas; 64 capturas en ambos temas sin desborde ni fallas de axe.
- Risk: none. No cambian contratos, permisos ni reglas.

### L43 — 2026-12-23 — U9: verificación independiente y correcciones

- Verificación independiente de las tres entregas: sin bloqueantes; un hallazgo medio y cuatro bajos, todos corregidos en U9.3.
- Medio: si el servidor rechazaba «Hacer efectivo el cambio» o la cancelación por otra operación en curso, un segundo clic enviaba la versión recién leída, que nadie había visto. Ahora el diálogo confirma solo la versión que mostraba al abrirse; si cambió, lo avisa y se cierra.
- Bajos: guardar una transferencia ya no borra lo escrito para otra; el checklist no promete cargar ni revisar la solicitud de licencia ni el certificado WADA, que no tienen pantalla; si falla la relectura, se avisa que los datos pueden estar desactualizados y no se ofrecen acciones, y si el servidor niega el acceso los importes se retiran; al volver al trámite se recuerda también la bandeja o el listado de origen.
- Transferencias en celular: estado y acción en la misma línea; las filas ocupan menos que antes del rediseño.
- RED con 7 fallas contra 928eabe y GREEN.

### L44 — 2026-12-23 — U9: CI y entrega

- PR apilados: #170 (U9.1), #171 (U9.2) y #172 (U9.3). RDD: riesgo medio y sin revisión nativa pendiente en los tres (`under_budget`).
- Los E2E reales encontraron dos roturas de selectores. Una era de la prueba: buscaba «Aprobado» en cualquier texto y ahora busca el estado del apto. La otra era del marcado: cada total y su aclaración quedaron en una sola descripción.
- Los E2E no pudieron correrse en local porque Docker no está disponible; el resultado válido es el de la CI de cada PR.
- Suite completa tras las correcciones de la verificación: 147 archivos, 2452 pruebas.
- Queda a la espera de la aprobación visual del usuario. No se integra U9 ni se avanza con U10.
