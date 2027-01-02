# Fase 9-BIS · 08 · U11.1: hallazgos de la auditoría

**Estado (29/12/2026):** auditoría aprobada; U11.2 y U11.3 integradas. El estado de cada hallazgo está al final. Las tablas describen lo encontrado el 27/12.

## Resumen
| Gravedad | Cantidad | Qué se propone |
| --- | --- | --- |
| Bloqueante | 0 | — |
| Alta | 4 | Corregirlas en U11.2 y U11.3. Ya están autorizadas |
| Media | 17 | Corregir 13. Cuatro necesitan una decisión |
| Baja | 18 | Corregir 11, que son retoques de texto o de espaciado, y dejar 7 registradas |

Nadie ve datos de otra familia, ninguna pantalla pierde datos ya guardados y ninguna muestra errores técnicos.

## Decisiones pendientes
1. **M7, solicitudes de incorporación.** Para mostrar de qué deportista es cada una, la API tiene que devolver el nombre en la lista. Es un campo nuevo, sin cambios en los que ya existen. **Propuesta:** agregarlo.
2. **M15, fecha de la base.** Entre las 21 y las 24 la base puede estar ya en el día siguiente. **Propuesta:** fijar la zona horaria de Argentina en la conexión, sin migración.
3. **M14, módulos apagados en el menú de FAMILIA.** Hoy se ven y llevan a un aviso. **Propuesta:** ocultarlos, como ya se hace con Competencias. Si hiciera falta un dato nuevo de la API, se consulta antes.
4. **M17, segundo factor de ADMIN.** Si un ADMIN pierde el teléfono, el otro puede reiniciarle el acceso, pero no hay una pantalla para hacerlo. **Propuesta:** agregarla antes de producción, fuera de U11, porque es una función nueva.
5. **Medias y bajas.** Se propone corregir las marcadas con «Sí» en la columna U11.

## Qué se probó
| Prueba | Alcance | Resultado |
| --- | --- | --- |
| Matriz visual en Chromium | 71 vistas (las 54 pantallas, algunas con varios estados), 20 tamaños y 2 temas: 2.840 combinaciones | Sin desborde horizontal. Un caso de textos superpuestos (M1) y la marca cortada (M2) |
| Firefox y WebKit | 71 vistas, 3 tamaños y 2 temas: 426 combinaciones en cada uno | Los mismos hallazgos que en Chromium, sin diferencias propias del motor |
| axe, WCAG 2.1 A y AA | En toda la matriz | Un incumplimiento (A4) |
| Zoom real al 200 % | 71 vistas en 1280×720, 1366×768 y 1920×1080 | Sin desborde ni textos cortados. Lo fijo ocupa como máximo el 19 % del alto |
| Teclado | 71 vistas en 360 y 1280 | Ningún control queda sin foco visible |
| Diálogos | 22, en 667×375 | Entran, reciben el foco, cierran con Escape y lo devuelven |
| Carga, error del servidor, sin conexión, sin permiso e inexistente | 66 vistas con lecturas | Las que dependen de una lectura avisan y se recuperan. Los textos varían (M5) |
| Listas vacías | 21 listas | Todas explican que no hay datos |
| Formularios | 13, con error, corte de red, giro y doble envío | Conservan lo escrito y no se envían dos veces. Fallan el aviso en celular (A3) y el de cambios sin guardar (M6) |
| Filtros | 11 listas: recarga, Atrás y «Volver» | Se conservan. En Familias la búsqueda se descarta a propósito, por privacidad |
| Aislamiento | 10 operaciones con datos de otra familia, y roles cruzados | 404 igual al de un dato inexistente, 403 y 401 según corresponde |
| Módulos apagados | Todos a la vez, como en producción, y seis combinaciones por separado | Ninguna pantalla se rompe (M13 y M14) |
| Contraste alto y movimiento reducido | 71 vistas | Sin animaciones. El contraste alto tiene un problema (M12) |

Entorno: backend y PostgreSQL reales, reloj en abril de 2027 y un club sintético de 34 deportistas y 24 familias, creado con `frontend/e2e/manual/club.seed.ts`. Las capturas y los resultados quedan fuera del repositorio.

## Alta
| N.º | Dónde | Qué pasa | Propuesta |
| --- | --- | --- | --- |
| A1 | Las 71 vistas | La pestaña siempre dice lo mismo. No se distinguen varias pestañas ni se anuncia el cambio de pantalla (WCAG 2.4.2). Es E3 | U11.2: título por pantalla, sin nombres de personas |
| A2 | Toda la aplicación | Si falla un componente, la pantalla queda en blanco, sin mensaje ni forma de seguir. Es E4 | U11.2: pantalla de error con «Volver a cargar» e «Ir al inicio» |
| A3 | Deportista y tutor: alta y edición | En un celular, si el guardado se rechaza, el motivo aparece arriba y fuera de la vista: solo se ve que no pasó nada. Ocurre también con un DNI repetido. Además, al enviar, el foco del teclado se pierde en casi todos los formularios | U11.2: llevar la vista y el foco al aviso |
| A4 | Mis datos (FAMILIA) | En los botones «Soy yo», el nombre que oye el lector de pantalla no contiene el texto visible (WCAG 2.5.3) | U11.3: que el nombre empiece con «Soy yo» |

## Media
| N.º | Dónde | Qué pasa | Propuesta | U11 |
| --- | --- | --- | --- | --- |
| M1 | Empadronamiento, 768 y 1024 | Una categoría larga se superpone con la licencia | Que la columna corte la línea | Sí |
| M2 | Encabezado, 320 y 360 | «Banfield San Pedro» queda cortado | Achicar el texto o el espacio en ese ancho | Sí |
| M3 | Ficha del deportista | Al cambiar la temporada se siguen viendo los datos de la anterior hasta que llegan los nuevos, sin aviso. Es la primera parte de E7 | Mostrar que está cargando | Sí |
| M4 | Auditoría, Deportistas y Competencias | Si falla la lectura de las opciones de un filtro, la lista queda vacía sin explicación. Es parte de E9 | Aviso junto al filtro, con «Reintentar» | Sí |
| M5 | Lecturas en general | Doce textos distintos para el mismo error. Sin conexión, algunas no lo dicen. Sin permiso, varias ofrecen reintentar. En 18 vistas de ADMIN falta el título mientras carga o si falla. Es E5 | Una pieza común de error. Las listas vacías ya se explican: no necesitan otra | Sí |
| M6 | Competencia, familia nueva, invitación, aranceles, contacto, solicitudes, responsabilidades, correcciones y apto | Al salir con datos sin guardar no se avisa. Las altas y ediciones de deportista, tutor y datos deportivos sí avisan, salvo con el botón Atrás del navegador | Usar el mismo aviso en los formularios largos | Sí |
| M7 | Solicitudes de incorporación (FAMILIA) | La lista muestra estado y fecha, pero no de quién es cada solicitud | Mostrar el nombre. **Requiere un campo nuevo en la API** | Decisión 1 |
| M8 | Solicitudes familiares (ADMIN) | Entra mostrando solo incorporaciones: dice «1 pendiente» cuando el menú marca 5 | Entrar con todos los tipos | Sí |
| M9 | Auditoría | Muestra identificadores internos y textos sin traducir, como «Mfa verificado» | Textos claros y el identificador en el detalle | Sí |
| M10 | Ficha del deportista, Familia, Invitaciones, Auditoría, Tutores por verificar y Nueva competencia | Enlaces y casillas de 17 a 24 px de alto, difíciles de tocar | Área táctil de 44 px, sin cambiar el aspecto | Sí |
| M11 | Inicio de FAMILIA | Con todos los deportistas inactivos puede decir «Está todo al día». Es la parte de E8 que sigue abierta. Confirmado en el código | No mostrarlo sin deportistas activos | Sí |
| M12 | Contraste alto del sistema | No se distingue la pestaña elegida y los botones principales pierden el borde | Marcarlos con borde en ese modo | Sí |
| M13 | Empadronamiento y Competencias (ADMIN), módulo apagado | Los botones siguen activos y el aviso aparece recién al usarlos. Nada se guarda | Aviso fijo arriba: «Podés consultar, pero no registrar cambios» | Sí |
| M14 | Menú, inicio y ficha de FAMILIA, módulos apagados | Solicitudes, responsabilidades y correcciones siguen visibles y llevan a «todavía no están disponibles» | Ocultarlas | Decisión 3 |
| M15 | Base de datos | E13: entre las 21 y las 24 admite un pago con fecha de mañana. La pantalla no lo permite | Zona horaria en la conexión | Decisión 2 |
| M16 | Pruebas | E6: `SupabaseAlmacenLecturaTest` y `V5OperacionDbTest` fallan de vez en cuando | Encontrar la causa y corregir la prueba | Sí |
| M17 | Seguridad de ADMIN | No hay pantalla para reiniciar el segundo factor de otro ADMIN. La operación existe, pero solo se puede llamar a mano | Agregar la pantalla antes de producción | Decisión 4 |

## Baja
| N.º | Dónde | Qué pasa | U11 |
| --- | --- | --- | --- |
| B1 | Ficha del deportista | «1 vinculada(s)» | Sí |
| B2 | Consolidado de una competencia | Doble espacio en «Registrar  respuesta» | Sí |
| B3 | Alta y edición de deportista y tutor | Barra de botones con separaciones distintas | Sí |
| B4 | Detalles de solicitudes | El título recibe el foco con un recuadro grande en unas pantallas y en otras no | Sí |
| B5 | Ruta de navegación | Dice «Detalle» o «Ficha» en altas y ediciones. En los documentos de un tutor no hay menú activo | Sí |
| B6 | Enlaces «Volver» | Con flecha en unas pantallas y sin ella en otras. Desde «Tutores por verificar» no se vuelve a esa lista | Sí |
| B7 | FAMILIA | «Tutor» y «adulto» para lo mismo | Sí |
| B8 | Pedir una corrección de contacto | Dice que se cambia desde la ficha, sin enlace | Sí |
| B9 | Competencia cancelada | Sigue contando «Sin responder» | Sí |
| B10 | Pestañas en celular | Se cortan sin indicar que hay más | Sí |
| B11 | Auditoría | «Siguiente» parece activo mientras carga, aunque no actúa | Sí |
| B12 | Listas de ADMIN y de FAMILIA | Un número de página enorme en la dirección da error 500 en 8 listas. No expone nada | Fase 10, A4 |
| B13 | Inicio y Empadronamiento | 33 deportistas activos y 32 en el panel: falta aclarar que uno no tiene datos de la temporada | Sí |
| B14 | Inicio de FAMILIA | La misma competencia pendiente aparece dos veces, y también en el contador del menú | Sí |
| B15 | Trámite de empadronamiento | Queda un 404 en la consola cuando no hay presentación del apto. El usuario no lo ve | No |
| B16 | Correos a 360 px | Se cortan en cualquier letra | No |
| B17 | Menú angosto en 844×390 | Un contador queda en el borde del recorte | No |
| B18 | E10, E11, E12 y una comprobación repetida en `documentos-apto-fisico-carga-deshabilitada.real.spec.ts` | Sin cambios desde el plan | No |

## Pendientes anteriores vueltos a comprobar
| N.º | Resultado |
| --- | --- |
| E7 | La primera parte sigue (M3). La segunda está resuelta: revisar un documento actualiza el resumen |
| E8 | «Ver apto» ya conserva la temporada. Queda el aviso de M11 |
| E9 | La página inexistente ya se explica. Quedan M4 y B11 |
| Pruebas que faltaban de la Fase 9 | Ya existen: `ConsultaAuditoriaRuntimeDbTest`, `InicioAdminDbTest` y `PendientesFamiliaDbTest` |
| Deportista inactivo con convocatoria | No es un defecto: puede responder mientras siga abierta (`F6-COMPETENCIAS.md`) |

## Operaciones de la API
La API tiene 184 operaciones. Se registró cuáles usaron con éxito las 335 pruebas E2E con backend real, y cuáles tienen una llamada en el frontend.

| Situación | Cantidad |
| --- | --- |
| Las usa la suite E2E | 163 |
| Tienen pantalla, pero la suite E2E no las completa | 12 |
| No tienen pantalla ni prueba E2E | 9 |

- **Límite de la medición:** cuenta tanto lo hecho desde la pantalla como lo que las pruebas preparan llamando a la API. Lo hecho desde la pantalla lo cubrirá U11.4.
- **Con pantalla y sin prueba E2E:**
  - Competencias (8): editar, cancelar, convocar a todos, historial de la competencia, historial de una convocatoria, detalle para FAMILIA, cambiar la categoría en la lista y restablecer un responsable.
  - Licencias (1): cancelar.
  - Presentación del apto (3): consultar, abrir y avanzar.
  - U11.4 las agrega a los circuitos C4, C5, C7 y C8.
- **Sin pantalla:**
  - Reiniciar el segundo factor de otro ADMIN: falta la pantalla (M17).
  - Las otras 8 son lecturas que las pantallas obtienen por otra vía: el detalle de una temporada, de una invitación y de una transferencia; los deportistas de una temporada; las convocatorias de una competencia; los responsables habituales de la lista; y, para FAMILIA, el deportista y una de sus temporadas sueltos. Tienen pruebas de backend. No se propone quitarlas: cambiaría el contrato.

## Navegadores: diferencias y límites
- **Entre motores:** no hubo diferencias de contenido, desborde ni accesibilidad. Los campos de fecha y las barras de desplazamiento se ven según cada navegador.
- **WebKit no es Safari.** Se probó el motor en Linux. No cubre Safari real, su teclado en pantalla, el autocompletado ni la cámara.
- **Teléfonos y tablets:** se simularon el tamaño y el toque. No cubre las áreas seguras, el teclado en pantalla ni el rendimiento de un equipo real.
- **Lector de pantalla:** se comprobaron nombres, roles y foco de forma automática. Falta escucharlo con NVDA o VoiceOver.
- **Zoom al 200 %:** se midió con el zoom propio de Chromium. En Firefox y WebKit se comprobó el ancho de 360 px, más exigente que el equivalente al 200 %.

Antes de producción hace falta una pasada en un Android y un iPhone.

## Cómo sigue
| Unidad | Contenido |
| --- | --- |
| U11.2 | A1, A2, A3, M3, M4, M5, M6, M11 y M13 |
| U11.3 | A4, M1, M2, M8, M9, M10, M12, los retoques bajos y lo que se apruebe de M7 y M14 |
| U11.4 | M16, los circuitos C1 a C10 y los tres navegadores en la CI |
| Aparte | M15, si se aprueba, en un PR propio de backend. M17, antes de producción |

## Estado al 02/01/2027
Comprobado contra `main` (`076a950`), con #195 a #201 y #202 a #209 integrados.

| Gravedad | Resueltos (en main) | Parciales | Pendientes | Deuda técnica | Fase 10 |
| --- | --- | --- | --- | --- | --- |
| Alta (4) | A1 a A4 | — | — | — | — |
| Media (17) | M1 a M5, M7 a M15 | M6 | M16 (U11.4), M17 (solo diseño, antes de producción) | — | — |
| Baja (18) | B1 a B11, B13, B14 | — | — | B15 a B18 | B12 |

- **A3** se completó con la corrección del foco tras un ingreso rechazado (#203), **M10** con las áreas táctiles superpuestas (#204) y **M14** con
  FAMILIA (#201) y ADMIN (#205, #206 y #209).
- **M6:** «Mis datos» y el alta de otros adultos de FAMILIA siguen sin el aviso de cambios sin guardar (comprobado en el código).
- **M16:** las pruebas intermitentes no se tocaron salvo por las fechas (U11.0).
- **B12:** las listas siguen recibiendo el número de página sin máximo; no se volvió a provocar el error.
- **B15 a B17:** visuales o de consola; no se volvieron a medir después del 27/12.

### Detectado el 02/01/2027, sin clasificar
- Sin conexión, las 11 pantallas de ADMIN del menú quedan cargando sin explicación (medido en navegador; FAMILIA sin medir). Plantillas se corrige en un PR
  propio; el resto espera decisión (`12-estado-y-plan-u11.md`).

### M6 · Aviso de cambios sin guardar: parcial
| Limitación | Qué hace falta | Recomendación |
| --- | --- | --- |
| El botón Atrás del navegador (y el gesto de volver) no avisa | La aplicación usa `BrowserRouter`; interceptarlo exige migrar a un router con datos | Deuda técnica: cambio transversal de navegación, fuera de esta unidad |
| «Mis datos» y el alta o edición de otros adultos (FAMILIA) no avisan | Usar el mismo aviso que el resto de los formularios | Corrección chica de U11; requiere aprobación |
| Tampoco avisan los formularios de resolución (solicitudes, convocados, revisión de documentos) ni los de datos de la lista | Revisar uno por uno cuáles tienen texto que vale la pena proteger | Decidir junto con la anterior |

### Detectado al integrar (29/12/2026)
- **A3:** tras un ingreso rechazado, al reintentar con un campo inválido el foco iba al aviso anterior. Corregido en su PR, con pruebas
  permanentes para los dos accesos.
- **M10:** áreas táctiles superpuestas, medidas en navegador (escritorio, celular y zoom 200 %): participaciones de la ficha (7 px),
  auditoría (12 px) y vínculos (4 px). Corregidas en su PR; los E2E comprueban que no se crucen a 360, 390, 640 y 1280 px.
