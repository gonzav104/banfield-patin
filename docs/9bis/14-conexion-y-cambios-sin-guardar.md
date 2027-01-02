# Problemas de conexión (U11.4)

Vale para todas las pantallas de ADMIN y FAMILIA.

| Situación | Qué ve la persona | Qué hace la aplicación |
| --- | --- | --- |
| Sin red o servidor que no responde | Una franja arriba con «Reintentar ahora»; cada pantalla muestra su error con «Reintentar», nunca una carga sin fin | Comprueba sola cada 5, 10, 20 y 30 segundos |
| Vuelve la conexión | La franja se va y los datos se leen de nuevo | Primero confirma la sesión; **no reenvía nada** |
| Lectura lenta | «El servidor tardó demasiado en responder» | Corta a los 15 segundos (60 para archivos) |
| Guardado sin respuesta | «No pudimos confirmar si se llegó a guardar. Revisalo antes de volver a intentar.» | No repite la escritura |
| Error de sesión, permisos o validación | Su mensaje propio, como antes | No se trata como problema de conexión |

Reglas para quien agregue pantallas o peticiones:

- Las lecturas y escrituras usan los valores de `app/providers.tsx`: sin pausa por falta de red y sin reintentos automáticos.
- Ante un error de conexión se conserva lo que ya se mostraba (`readLost` en `lib/api-error.ts`), para no perder un formulario.
- Las escrituras se hacen con `apiWrite`: marca las que quedaron sin confirmar.
- No hay modo sin conexión ni datos personales guardados en el navegador.
