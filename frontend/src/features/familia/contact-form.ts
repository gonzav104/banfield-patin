import { z } from 'zod';
import type { AthleteContactInput } from './api';
import { CONTACT_FIELD_INVALID } from './contact-messages';

// The six contact fields, shared by the direct edit (C5-1) and the correction request (C5-2).
// The limits mirror ContactoActualizacion in the backend, which is the authority.
export const CONTACT_FIELDS = [
  { name: 'domicilio', term: 'Domicilio', maxLength: 180 },
  { name: 'otrosDatosDomicilio', term: 'Piso, departamento u otros datos', maxLength: 250 },
  { name: 'localidad', term: 'Localidad', maxLength: 100 },
  { name: 'partido', term: 'Partido', maxLength: 100 },
  { name: 'codigoPostal', term: 'Código postal', maxLength: 15 },
  { name: 'telefonoContacto', term: 'Teléfono', maxLength: 40 },
] as const;
export type ContactFieldName = (typeof CONTACT_FIELDS)[number]['name'];
export type ContactValues = Record<ContactFieldName, string>;

export const textField = (maxLength: number) =>
  z.string().trim().max(maxLength, `Ingresá como máximo ${maxLength} caracteres.`).regex(/^\P{Cc}*$/u, CONTACT_FIELD_INVALID);
export const contactFormSchema = z.object(
  Object.fromEntries(CONTACT_FIELDS.map((f) => [f.name, textField(f.maxLength)])) as Record<ContactFieldName, ReturnType<typeof textField>>,
);

export const contactValuesOf = (contact: Partial<Record<ContactFieldName, string | null | undefined>>) =>
  Object.fromEntries(CONTACT_FIELDS.map((f) => [f.name, contact[f.name] ?? ''])) as ContactValues;

/** Only the filled fields travel, trimmed: a blank one means «no data». */
export function toContactInput(values: Record<string, string>): AthleteContactInput {
  const input: AthleteContactInput = {};
  for (const { name } of CONTACT_FIELDS) {
    const value = (values[name] ?? '').trim();
    if (value !== '') input[name] = value;
  }
  return input;
}
