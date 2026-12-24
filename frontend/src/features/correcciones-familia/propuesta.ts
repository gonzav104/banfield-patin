import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { isBirthDate, isValidCuil, MAX_LENGTH, normalizeDni } from '@/features/admin-deportistas/athlete-form';
import { INVALID_BIRTH_DATE, INVALID_CUIL, INVALID_DNI } from '@/features/admin-deportistas/messages';
import { contactFormSchema, toContactInput, textField } from '@/features/familia/contact-form';
import type { TipoCorreccion } from './lectura';

export type Propuesta = Record<string, string>;
export const IDENTITY_FIELDS = ['nombre', 'apellido', 'dni', 'cuil', 'fechaNacimiento'] as const;
export const SIN_DATOS = 'Completá al menos un dato a corregir.';
export const SIN_CAMBIOS = 'Cambiá al menos un dato antes de enviar.';

const optional = (max: number, valid: (value: string) => boolean, message: string) =>
  textField(max).refine((value) => value === '' || valid(value), message);

// The same rules as the athlete's own data (the backend is the authority); every field is optional.
const identitySchema = z.object({
  nombre: textField(MAX_LENGTH.nombre),
  apellido: textField(MAX_LENGTH.apellido),
  dni: optional(MAX_LENGTH.dni, (value) => /^[0-9]{7,9}$/.test(normalizeDni(value)), INVALID_DNI),
  cuil: optional(MAX_LENGTH.cuil, isValidCuil, INVALID_CUIL),
  fechaNacimiento: optional(MAX_LENGTH.fechaNacimiento, isBirthDate, INVALID_BIRTH_DATE),
});

/** An adult's identity is name, surname and DNI. */
const adultSchema = identitySchema.pick({ nombre: true, apellido: true, dni: true });

export const identidadAdultoVacia: Propuesta = { nombre: '', apellido: '', dni: '' };
export const identidadVacia: Propuesta = Object.fromEntries(IDENTITY_FIELDS.map((name) => [name, '']));

export function usePropuesta(tipo: TipoCorreccion, inicial: Propuesta) {
  const schema = { CORRECCION_IDENTIDAD: identitySchema, CORRECCION_IDENTIDAD_ADULTO: adultSchema, CORRECCION_CONTACTO: contactFormSchema }[tipo];
  return useForm<Propuesta>({ resolver: zodResolver(schema as unknown as z.ZodType<Propuesta, Propuesta>), defaultValues: inicial });
}

/** The one block the contract admits for the type: identity carries only what is proposed, contact the full replacement. */
export function bloqueDe(tipo: TipoCorreccion, valores: Propuesta) {
  if (tipo === 'CORRECCION_CONTACTO') return { contacto: toContactInput(valores) };
  const identidad = Object.fromEntries(
    IDENTITY_FIELDS.map((name) => [name, (valores[name] ?? '').trim()] as const).filter(([, value]) => value !== ''),
  );
  return { identidad };
}

export const sinPropuesta = (valores: Propuesta) => IDENTITY_FIELDS.every((name) => (valores[name] ?? '').trim() === '');
