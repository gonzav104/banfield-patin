import { z } from 'zod';

const persona = z.object({ nombre: z.string(), apellido: z.string() });

/**
 * Names of the two people of a responsibility request, as its own read sends them. Only for identification: they never
 * authorize anything, and a missing value is never replaced by reading a family or athlete sheet.
 */
export const referenciasResponsabilidad = z.object({ adulto: persona, deportista: persona });

export const nombreCompletoDe = (p: z.infer<typeof persona>) => `${p.nombre} ${p.apellido}`;
