# Retiro de la Fase 8 (rifas)

Cambio documental. Sin código ni migraciones.

## Specs

- S1 «Actualizá ROADMAP, REQUERIMIENTOS, ODD y Engram.»
- S2 «Conservá la numeración de las fases.»
- S3 «Registrá RF-21, RF-22 y RF-23 como fuera de alcance.»
- S4 «Eliminá las referencias funcionales a rifas de RF-24, RNF-11, RNF-15 y demás requisitos afectados.»
- S5 «No elimines tablas existentes ni modifiques migraciones históricas.»
- S6 «Eliminá la dependencia de Fase 9 respecto de Rifas.»

## Tasks

- R8-1 · S1–S6 · inline · documentación.

## Log

- L1 (2026-12-17): «Decisión definitiva de producto: retiro la Fase 8 (Gestión de rifas) del alcance del proyecto. El club continuará utilizando su metodología manual.» El PR documental y su integración quedan autorizados cuando pasen los controles obligatorios.
- L2 (2026-12-17): las menciones en documentos ODD anteriores son historial y no se reescriben. El texto de `frontend/src/features/auth/HomePages.tsx` que anuncia rifas es código y se corrige con la Fase 9.
