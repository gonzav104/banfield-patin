# M17 — Recuperación del segundo factor de ADMIN (diseño de seguridad)

**Estado: propuesta para revisión. No hay nada implementado.** Es una unidad independiente, fuera de U11 y previa a producción.

## Resumen
Un ADMIN que pierde el teléfono pide al otro que le reinicie el acceso desde una pantalla nueva. Quien reinicia verifica la identidad,
vuelve a autenticarse y entrega un **código de un solo uso** para volver a enrolar. El reinicio anula el factor anterior, cierra las
sesiones y queda auditado.

## Qué hay hoy
`POST /api/admin/usuarios/{id}/mfa/reiniciar` borra el secreto de **otro** ADMIN de la misma escuela y registra `MFA_REINICIADO`.

| Falta | Riesgo |
| --- | --- |
| Pantalla | Solo se puede llamar a mano |
| Reautenticar a quien reinicia | Una sesión abierta y desatendida alcanza para anular el factor de otro |
| Cerrar las sesiones del afectado | Un teléfono robado con la sesión abierta sigue adentro hasta 8 horas |
| Proteger el nuevo enrolamiento | Después del reinicio, **quien tenga la contraseña** del afectado enrola su propio teléfono |
| Motivo y forma de verificación | La auditoría dice quién y cuándo, no por qué |

El cuarto punto es el principal: el reinicio deja la cuenta protegida solo por la contraseña hasta que su dueño vuelva a entrar.

## Flujo propuesto
1. **Verificar la identidad fuera del sistema.** En persona o por videollamada. La pantalla pide la forma usada (lista cerrada) y un
   motivo breve, sin datos personales.
2. **Reautenticar a quien reinicia.** Su contraseña y un código TOTP nuevo (no el del inicio de sesión), con el limitador de intentos y
   la protección contra repetición que ya existen.
3. **Reiniciar, en una sola transacción:**
   - borrar el factor anterior;
   - subir `version_sesion` del afectado (cierra sus sesiones);
   - generar un código de enrolamiento aleatorio, guardado solo como hash, de un uso y con vencimiento de 30 minutos.
4. **Entregar el código.** Se muestra una sola vez a quien reinició, que lo pasa por el mismo canal de la verificación.
5. **Volver a entrar.** El afectado usa contraseña **y** código de enrolamiento; recién entonces ve el QR. Sin el código no puede enrolar.
6. **Avisar.** En su siguiente ingreso ve cuándo y quién reinició su segundo factor.

Si el código vence o se pierde, se repite el reinicio.

## Prevención de abusos
| Control | Regla |
| --- | --- |
| Alcance | Solo ADMIN con sesión completa, sobre otro ADMIN de la misma escuela. El autorreinicio sigue prohibido |
| Frecuencia | Máximo 3 reinicios por actor y por afectado en 24 horas |
| Fuerza bruta | El código de enrolamiento usa el limitador por usuario; se invalida tras 5 intentos |
| Respuestas | Un mismo error para código incorrecto, vencido o usado. El motivo real va solo a auditoría |
| Registros | Ni códigos ni secretos en logs o auditoría; `Cache-Control: no-store` |
| Auditoría | Éxitos y fallos, con actor, afectado, forma de verificación y motivo |

## Si ningún ADMIN puede entrar
No habrá recuperación por web: sería una puerta sin segundo factor. Se mantiene el procedimiento manual en la base, escrito como guía
paso a paso, hecho por dos personas y anotado aparte. Requiere acceso al proyecto de la base, que debe quedar en manos del club.

## Cambios que necesitan tu aprobación
| Cambio | Detalle |
| --- | --- |
| Migración | Tabla o columnas para el código de enrolamiento (hash, vencimiento, intentos) y el aviso pendiente |
| Contrato | El reinicio pasa a recibir verificación, motivo, contraseña y código, y devuelve el código de enrolamiento |
| Contrato | Lectura nueva: ADMIN de la escuela con correo y estado del segundo factor |
| Contrato | El enrolamiento pide el código cuando hubo un reinicio |

El contrato de reinicio actual no tiene consumidores en el frontend.

## Pruebas mínimas
Base real: el reinicio anula factor y sesiones en la misma transacción; sin código no se puede enrolar; código vencido, usado o de otro
usuario; límites de frecuencia; aislamiento por escuela; dos reinicios a la vez. E2E: el circuito completo con dos ADMIN sintéticos.
Verificación independiente y revisión de riesgo obligatorias.

## Decisiones pedidas
1. **Código de enrolamiento de un solo uso** (recomendado) o reinicio como hoy, confiando solo en la contraseña. La segunda evita la
   migración y deja abierto el riesgo principal.
2. **Contraseña comprometida.** Hoy no hay pantalla para que un ADMIN cambie su contraseña. Recomiendo agregarla en la misma unidad,
   para el caso de robo (y no simple pérdida) del teléfono.
