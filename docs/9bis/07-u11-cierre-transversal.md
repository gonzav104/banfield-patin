# Fase 9-BIS · 07 · U11: cierre transversal

**Estado (02/01/2027):** U11.0 a U11.3 integradas; los hallazgos están en [`08-u11-hallazgos.md`](08-u11-hallazgos.md) y el plan de U11.4 a U11.6 en [`12-estado-y-plan-u11.md`](12-estado-y-plan-u11.md). Es la última unidad de la Fase 9-BIS.

## Qué se busca
Comprobar la aplicación completa, corregir lo que impida cerrarla y dejar escrito lo que queda pendiente. U1 a U10-BIS se revisaron pantalla por pantalla; falta mirarlas juntas, con el backend y PostgreSQL reales y durante una temporada entera.

**Fuera de alcance:** funciones nuevas, cambios de reglas o permisos, banderas en producción, despliegue, Fase 9-TER, Fase 10 y R1.

## Decisiones aprobadas (27/12/2026)
| Tema | Decisión |
| --- | --- |
| Pruebas que dependen del año | U11.0 con prioridad inmediata: revisar toda la suite, con relojes controlados y datos deterministas, sin debilitar la cobertura ni cambiar reglas |
| Landing pública (RF-01) | Fase propia, **9-TER**, después de U11 y antes de la Fase 10, con su diseño, prototipo y aprobación visual (`ROADMAP.md`) |
| Navegadores | Chromium, Firefox y WebKit, con las diferencias entre motores y los límites frente a dispositivos físicos y Safari real por escrito |
| Defectos bloqueantes y altos | Se corrigen en U11, de frontend y de backend, en PR independientes |
| Contratos, permisos, migraciones y reglas | Requieren aprobación previa |
| Defectos medios y bajos | Se clasifican y documentan; el responsable decide |

## 1. Inventario de pantallas y funcionalidades
54 pantallas: 34 de ADMIN, 12 de FAMILIA, 4 de acceso y 4 de estado general. La API tiene 184 operaciones.

**Módulo** es la bandera que la enciende; sin bandera, está siempre disponible. **Real** indica si las pruebas con backend y PostgreSQL ya miden accesibilidad (A) y desborde (D) con las comprobaciones comunes en alguna pantalla del grupo. Lo demás se verificó con datos simulados al rediseñar cada pantalla.

### Acceso
| Pantalla | Ruta | Qué permite | Real |
| --- | --- | --- | --- |
| Ingreso familiar | `/login` | Entrar y ver por qué terminó la sesión | — |
| Registro | `/registro`, `/registro/invitacion/…` | Crear la cuenta con una invitación | — |
| Ingreso de administración | `/admin/login` | Primer paso | — |
| Segundo factor | `/admin/mfa` | Configurar y verificar | — |
| Cargando, sin conexión, servicio no disponible, dirección inexistente | todas | Estados generales | — |

### ADMIN
| Grupo | Pantallas | Qué permite | Módulo | Real |
| --- | --- | --- | --- | --- |
| Inicio | Inicio | Tareas por atender y resumen de temporada | — | A D |
| Deportistas | Listado, alta, ficha, edición | Buscar, filtrar, crear, editar, activar y dar de baja | — | Ficha: A D |
| Deportistas | Vínculos, responsables | Vincular familias; altas y vigencias de responsables | Altas de responsables | — |
| Datos deportivos | Historial, alta, detalle, edición | Categoría, rama, divisional y número por temporada | — | — |
| Familias | Listado, alta, detalle | Gestionar familias, cuentas y vínculos | Gestión de cuentas | — |
| Tutores | Alta, detalle, edición, por verificar | Datos, documentos y verificación, también por lote | — | — |
| Solicitudes | Bandeja y detalle | Resolver altas, responsabilidades y correcciones | Solicitudes, responsabilidades, correcciones | A |
| Invitaciones | Invitaciones | Emitir, copiar y revocar | — | — |
| Documentación | Documentos y aptos pendientes | Revisar, aprobar, observar y descargar | Almacenamiento | — |
| Temporadas | Listado, aranceles, transferencias | Crear, activar, fijar importes y registrar transferencias | Empadronamiento | A D |
| Empadronamiento | Panel, trámite, licencias, presentación | Checklist, licencias, pagos, presentación y envío asistido | Empadronamiento | A D |
| Competencias | Listado, alta, detalle | Convocar, publicar, corregir, cerrar, finalizar, cancelar y generar la lista | Competencias | A D |
| Plantillas | Plantillas de listas | Cargar, probar, activar, reemplazar y retirar | Plantillas y carga documental | A D |
| Sistema | Auditoría | Consultar y filtrar | — | A D |

### FAMILIA
| Pantalla | Qué permite | Módulo | Real |
| --- | --- | --- | --- |
| Inicio | Tareas por deportista y accesos | — | A D |
| Deportistas y ficha | Datos, documentos, apto, empadronamiento y contacto | Carga documental, contacto | Empadronamiento y federativos: A D |
| Documentos de un tutor | Cargar y reemplazar | Carga documental | — |
| Competencias | Responder y ver el historial | Competencias | A D |
| Solicitudes de deportistas | Pedir un alta, corregirla o cancelarla | Solicitudes | A |
| Mis datos, otros adultos | Perfil propio y adultos de la familia | Perfil, tutores | — |
| Responsabilidades | Pedir cambios de responsable | Responsabilidades | — |
| Correcciones: lista, deportista y adulto | Pedir y seguir una corrección | Correcciones | — |

De los 46 archivos de pruebas reales, 8 miden accesibilidad y desborde con las comprobaciones comunes; otros miden solo el desborde, cada uno a su manera y en uno o dos anchos. U11.1 completa el inventario con las 184 operaciones, para saber cuáles no tienen pantalla ni prueba real.

## 2. Auditoría de UX y UI
Se recorre cada pantalla con el backend real, todos los módulos encendidos en una base descartable y datos sintéticos difíciles: nombres largos, listas vacías, una y muchas filas, y errores del servidor. Se repite con los módulos apagados, como están hoy en producción.

| Eje | Qué se mira |
| --- | --- |
| Tarea | Se entiende qué hacer primero y se termina sin ayuda |
| Estados | Cargando, vacío, error, sin permiso, módulo apagado, guardando, éxito y resultado incierto |
| Consistencia | Mismo nombre, color, ícono y ubicación para lo mismo |
| Textos | Claros, sin códigos internos; el error dice qué pasó y qué hacer |
| Formularios y filtros | Validación, foco en el error, datos conservados al fallar, aviso de cambios sin guardar; los filtros se conservan al volver, cuando corresponda |
| Recuperación | Después de un error se puede reintentar o volver sin recargar ni perder lo hecho |
| Confirmaciones | Toda acción sensible explica su efecto y no se envía dos veces |
| Fidelidad | Coincide con el prototipo y el sistema de diseño aprobados |

**Ya encontrado al preparar este plan, leyendo el código:**
- Todas las pantallas comparten el mismo título de pestaña. No cumple WCAG 2.4.2 y complica trabajar con varias pestañas.
- No hay pantalla para un error inesperado del navegador: quedaría en blanco.
- Hay seis variantes del error de lectura y ninguna pieza común para «no hay datos», que se resuelve en cada pantalla.

**Gravedad:** *bloqueante*, impide una tarea, pierde o expone datos; *alta*, la dificulta mucho o incumple WCAG AA; *media*, confunde pero se resuelve; *baja*, detalle visual.

**Entrega:** lista de hallazgos con captura, gravedad y propuesta, para que la revises antes de corregir.

## 3. Responsive
| Qué | Alcance |
| --- | --- |
| Tamaños | 320×568, 360×800, 375×812, 390×844, 412×915, 430×932, 768×1024, 1024×768, 1280×720, 1366×768, 1440×900, 1920×1080 y 2560×1440 |
| Intermedios | 600, 820, 1023, 1100 y 1200 de ancho, y celular apaisado (844×390 y 667×375) |
| Temas | Claro y oscuro |
| Orientación | Vertical y horizontal en celular y tablet, también al girar con un formulario empezado |
| Navegadores | Chromium en toda la matriz; Firefox y WebKit en 360, 768 y 1440. Se documentan las diferencias |
| Se comprueba | Sin desborde horizontal, textos cortados ni superposiciones; objetivos de 44 px; nada fijo tapa el foco; diálogos utilizables con poca altura |

Son 2.160 combinaciones por estado: 54 pantallas, 20 tamaños y 2 temas. Se corren en la computadora, repartidas. A la CI va un conjunto reducido: 360 y 1280 en cada pantalla.

**Dispositivos reales:** el teclado en pantalla, las áreas seguras y la cámara no se pueden simular bien. Te dejo una lista corta para probar en un Android y un iPhone.

## 4. Accesibilidad y zoom al 200 %
| Qué | Cómo |
| --- | --- |
| Reglas automáticas | axe, WCAG 2.1 A y AA, en cada pantalla, estado y tema |
| Teclado | Cada circuito completo sin mouse: orden, foco visible, Escape y retorno del foco |
| **Zoom real** | Chromium completo con su propio nivel de zoom al 200 %, en ventanas de 1280×720, 1366×768 y 1920×1080. No es una ventana más chica: ya se comprobó que la página pasa a ver 640 px en una de 1280. El navegador reducido que usan hoy las pruebas ignora el zoom |
| Reajuste | 320 px de ancho, equivalente a 400 % en 1280 |
| Preferencias | Movimiento reducido y contraste alto del sistema |
| Lector de pantalla | Se revisan nombres, roles y anuncios de forma automática. La lectura con NVDA la hace una persona: te preparo una guía de los cuatro circuitos principales |

## 5. Circuitos completos
Cada uno se hace desde la interfaz, sin atajos por la API, y se comprueba también lo que ve el otro rol.

| N.º | Circuito | Quiénes |
| --- | --- | --- |
| C1 | Invitación, registro, ingreso, sesión vencida, cuenta quitada y devuelta | ADMIN y FAMILIA |
| C2 | Alta de un deportista por ADMIN y por solicitud familiar, vínculo, responsables y tutor verificado | ADMIN y FAMILIA |
| C3 | Documentos: carga desde el celular, observación, reemplazo, aprobación, descarga y ZIP | ADMIN y FAMILIA |
| C4 | Apto físico: carga, corrección de datos, aprobación, presentación y vencimiento | ADMIN y FAMILIA |
| C5 | Empadronamiento: licencia, arancel, pago, transferencia, checklist, presentación y resultado; cambio de Federativa a Nacional | ADMIN y FAMILIA |
| C6 | Correcciones, responsabilidades y otros adultos | ADMIN y FAMILIA |
| C7 | Competencia APM: convocatoria, respuestas, cierre, lista de buena fe y Excel | ADMIN y FAMILIA |
| C8 | Competencia Nacional: lo mismo, con corrección de una respuesta y una desconvocatoria | ADMIN y FAMILIA |
| C9 | Plantillas: cargar, probar, activar, reemplazar y retirar, para los dos tipos | ADMIN |
| C10 | Segundo ADMIN trabajando a la vez: cambio concurrente, doble envío y auditoría | ADMIN |

En todos se prueba además: otra familia no ve ni adivina nada ajeno, un módulo apagado no aparece ni responde (en un entorno aparte, con cada bandera apagada), y un corte de red no pierde lo escrito ni duplica.

## 6. Pruebas integrales
| Pieza | Cómo es |
| --- | --- |
| Backend y PostgreSQL | Reales, con las migraciones y el rol restringido que usaría producción |
| Almacenamiento y antivirus | Dobles locales, como en la CI. Los servicios reales son un pendiente de producción |
| Datos | Solo sintéticos: 34 deportistas (el club tiene entre 20 y 25, pero una lista debe probarse con 30), 24 familias, 2 ADMIN y una segunda escuela para comprobar el aislamiento. Nombres inventados, documentos fuera de los rangos reales y correos `example.test` |
| Base | Descartable: se crea y se borra en cada corrida |
| En la CI | C1 a C10 como pruebas permanentes, dentro de los tres grupos actuales. Si alguno se alarga demasiado, se agrega un cuarto |

## 7. Simulación de una temporada
Se simula 2027 completa, con 2026 como antecedente, porque es la primera temporada que usará el club.

| Momento | Qué pasa |
| --- | --- |
| Diciembre de 2026 | Crear 2027, aranceles, plantillas nuevas (la copia incluida solo vale para 2026) |
| Enero | Activar 2027. Los aptos de 2026 vencen y se piden de nuevo |
| Febrero y marzo | Altas y bajas, documentos, licencias, pagos y empadronamientos, con observados y rechazados |
| Abril | Primera APM: 12 deportistas, uno sin responder al cierre |
| Junio | Primera Nacional: 30 participantes, con técnico y dos delegados |
| Agosto | Cambios de Federativa a Nacional, un cumpleaños que cambia la edad, un responsable que deja de serlo y una mudanza |
| Septiembre | La LBF cambia una plantilla: se reemplaza; las listas confirmadas no cambian |
| Octubre | Competencia cancelada, otra con todos los que faltan responder y un WADA vencido |
| Diciembre | Transferencias al día, cierre y consulta de todo el historial |
| Enero de 2028 | Activar la siguiente. 2027 queda para consulta, sin cambios |

**Cómo se avanza en el tiempo.** Cambiar solo el reloj del backend no alcanza: varias reglas usan la fecha de PostgreSQL. Se corre el reloj del sistema para los procesos de la prueba (PostgreSQL, backend, Vite y navegador) con una biblioteca propia de pocas líneas, solo en la base descartable y sin tocar la aplicación. `libfaketime` no sirve: con ella no se cumplen los límites de espera de PostgreSQL. Ya se probó en U11.0 con fechas entre 2026 y 2031. La biblioteca y sus scripts se suman al repositorio con U11.5, que depende de ellos.

**Se comprueba en cada etapa:** los números del inicio, los listados y las fichas coinciden entre sí; nada de una temporada aparece en otra; cada Excel abre y es correcto, y la auditoría registra lo que pasó.

**Límite conocido:** el envío asistido a Google Forms solo tiene los formularios de 2026. En 2027 la presentación se registra a mano hasta que la federación publique los nuevos.

## 8. Errores y deuda técnica
Consolidado de todos los documentos de la fase. U11.1 volvió a comprobar los marcados con (?): el resultado y la gravedad vigente están en [`08-u11-hallazgos.md`](08-u11-hallazgos.md).

### A resolver en U11
| N.º | Qué | Gravedad |
| --- | --- | --- |
| E1 | `documentos-apto-fisico.real.spec.ts` espera, fuera de 2026, un aviso que ya no corresponde: el sistema confirma 2026 y 2027. **Falla desde el 1/1/2027** | Bloqueante. **Corregido en U11.0** |
| E2 | `presentacion-federativa.real.spec.ts` se omite sola fuera de 2026: cinco pruebas dejarían de correr sin aviso | Alta. **Corregido en U11.0** con una copia de prueba; el formulario oficial de 2027 sigue pendiente |
| E3 | Título de pestaña único | Alta |
| E4 | Sin pantalla para un error inesperado | Alta |
| E5 | Variantes del error de lectura y del estado vacío | Media |
| E6 | Pruebas intermitentes: `SupabaseAlmacenLecturaTest` (longitud ilegible; falló una de dos corridas del mismo commit) y conexión en `V5OperacionDbTest` (?) | Media |
| E7 | La ficha muestra la temporada anterior mientras carga la nueva, y sus bloques no se actualizan con acciones de la misma pantalla (?) | Media |
| E8 | «Ver apto» no conserva la temporada elegida; «Está todo al día» aparece sin deportistas activos (?) | Media |
| E9 | Auditoría: página posterior vacía en blanco, «Siguiente» activo mientras carga, sin aviso si fallan las opciones del filtro (?) | Media |
| E10 | Con las plantillas encendidas y el almacenamiento caído, el mensaje al confirmar ofrece el borrador, que también puede fallar | Baja |
| E11 | Al responder la última competencia desde el inicio, por un instante se ve un aviso equivocado | Baja |
| E12 | Plantilla sin las columnas que distinguen el tipo, cargada en el otro: pide el título de ese tipo. No se admite, pero puede orientar mal | Baja |
| E13 | «Hoy» de PostgreSQL usa la zona horaria con la que corre el backend. Si es UTC, entre las 21 y las 24 de Argentina la base ya está en el día siguiente: admitiría un pago, una transferencia o un WADA con fecha de mañana, y una licencia pedida el 31/12 a la noche quedaría con fecha del 1/1. La pantalla no deja elegir una fecha futura | Media. Se puede resolver con la zona horaria de la conexión o con una migración: requiere aprobación |

### Deuda aceptada
| Qué | Cuándo |
| --- | --- |
| Nueve observaciones de legibilidad de APM (`06-apm-c1-diseno.md`) | Al tocar ese código |
| Límites conocidos de las plantillas (`05` y `06`) | Sin fecha |
| Mezcla de familias de colores en los avisos | Al tocar ese código |
| Pruebas que faltan de la Fase 9: exclusiones de pendientes, aislamiento en auditoría, aptos pendientes (?) | U11.4 si siguen faltando |
| Paginación con una página enorme podría dar 500 (?) | Fase 10, A4 |
| RF-13: nombres del ZIP sin deportista ni temporada, y tiempo sin medir. RF-10: `VENCIDO` no se asigna a mano | Decisión tuya (`ROADMAP.md` §1.2) |

### Antes de producción, fuera de U11
R1 (restaurar archivos perdidos) · landing (Fase 9-TER) · logs del hosting sin datos sensibles · almacenamiento y antivirus reales, con XLSX admitido · permisos de base por etapa · MFA de ADMIN · correo federativo del servidor · retención de datos · formularios 2027 · respaldo y restauración probados · rendimiento. El detalle sigue en `ROADMAP.md` §1.3 y `FASE-10-AUDITORIA.md`.

## 9. Criterios de aceptación y cierre
### De U11
1. Las 54 pantallas auditadas en la matriz de §3, en ambos temas: 0 desbordes, 0 objetivos chicos y 0 textos cortados.
2. axe: 0 incumplimientos A y AA en todas las pantallas y estados.
3. Zoom real al 200 %: C1 a C9 se completan sin perder contenido ni desplazarse en horizontal.
4. C1 a C9 se completan solo con teclado.
5. C1 a C10 en verde con backend y PostgreSQL reales, y permanentes en la CI.
6. Temporada 2027 simulada de punta a punta, sin diferencias entre pantallas ni mezcla de temporadas.
7. Firefox y WebKit completan C1, C3 y C7.
8. 0 hallazgos bloqueantes y altos abiertos. Los medios, corregidos o aceptados por vos por escrito. Los bajos, registrados.
9. Ninguna prueba depende del año en curso: la suite pasa también con fecha de 2027.
10. Ningún dato personal real en pruebas, capturas ni registros.

### De la Fase 9-BIS
1. U1 a U11 integradas, con la CI de `main` en verde.
2. Verificación independiente final sin bloqueantes, y RDD donde la evaluación lo pida.
3. Pase con lector de pantalla y con teléfonos reales hecho, o registrado como pendiente de producción por decisión tuya.
4. Inventario, sistema de diseño, ROADMAP y Engram al día; toda la deuda con destino.
5. Banderas apagadas y nada desplegado.
6. **Tu aprobación visual final.**

El cierre no autoriza producción ni inicia la Fase 9-TER o la Fase 10.

## 10. Entregas
| Unidad | Contenido | Riesgo | Depende de |
| --- | --- | --- | --- |
| U11.0 | E1, E2, dependencias de fecha en toda la suite, cambio de temporada y las dos pruebas trabadas en 2027 | Bajo: solo pruebas | — |
| U11.1 | Entorno, datos sintéticos, auditoría completa y lista de hallazgos. **Revisión tuya** | Bajo: no cambia la aplicación | U11.0 |
| U11.2 | Estados comunes, títulos de pestaña y error inesperado | Medio: piezas compartidas, con verificador independiente | U11.1 |
| U11.3 | Correcciones de responsive y accesibilidad. **Revisión visual** | Medio | U11.2 |
| U11.4 | C1 a C10 en la CI, Firefox y WebKit | Medio: cambia la CI, con verificador independiente | U11.3 |
| U11.5 | Simulación de la temporada y corrección de lo que aparezca | Medio | U11.4 |
| U11.6 | Repetición de la matriz, verificación final, documentación y demo. **Aprobación final** | Bajo | Todas |

Cada unidad es un PR (o más, si supera unas 400 líneas), con pruebas, CI y RDD según la evaluación. U11.0 está autorizada; las demás se integran con tu autorización.
