import { z } from 'zod';

export const PROCEDURES = ['EMPADRONAMIENTO', 'APTO'] as const;
export type Procedure = (typeof PROCEDURES)[number];

const text = z.string().nullish();

const fileSchema = z.object({ documentoId: z.string(), deportistaId: text, tutorId: text, version: z.string() });
export type FieldFile = z.infer<typeof fileSchema>;

const fieldSchema = z.object({ codigo: z.string(), rotulo: z.string(), valor: text, obligatorio: z.boolean(), archivo: fileSchema.nullish() });
export type Field = z.infer<typeof fieldSchema>;

export const SUBMISSION_STATES = ['EN_ENVIO', 'CONFIRMADO', 'INCIERTO', 'ANULADO'] as const;

const submissionSchema = z.object({
  id: z.string(),
  estado: z.enum(SUBMISSION_STATES),
  /** A decimal string: sent back untouched as `versionEsperada`. */
  version: z.string().regex(/^(0|[1-9][0-9]{0,17})$/),
  iniciadoEn: z.string(),
  actualizadoEn: z.string(),
  observacionInicio: text,
  observacionResolucion: text,
  datosCambiados: z.boolean(),
});
export type Submission = z.infer<typeof submissionSchema>;
export type Result = 'CONFIRMADO' | 'INCIERTO' | 'ANULADO';

/** The official form is opened as it is (no parameters): only an https address is accepted. */
export const preparationSchema = z.object({
  tramite: z.enum(PROCEDURES),
  anio: z.number().int(),
  formulario: z.string(),
  url: z.string().regex(/^https:\/\/[A-Za-z0-9./_-]+$/),
  estadoTramite: text,
  secciones: z.array(z.object({ titulo: z.string(), campos: z.array(fieldSchema) })),
  requisitosIncumplidos: z.array(z.string()),
  camposFaltantes: z.array(z.string()),
  casos: z.array(z.string()),
  responsables: z.array(z.object({ tutorId: z.string(), tipo: text, nombreCompleto: z.string(), dni: text, verificacion: z.string() })),
  avisos: z.array(z.string()),
  huella: z.string(),
  listo: z.boolean(),
  envio: submissionSchema.nullish(),
});
export type Preparation = z.infer<typeof preparationSchema>;
