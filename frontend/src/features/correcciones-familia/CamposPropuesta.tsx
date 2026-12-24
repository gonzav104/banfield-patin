import type { UseFormReturn } from 'react-hook-form';
import { Field } from '@/components/ui/field';
import { FIRST_BIRTH_DATE, MAX_LENGTH, schoolToday } from '@/features/admin-deportistas/athlete-form';
import { CONTACT_FIELDS } from '@/features/familia/contact-form';
import type { TipoCorreccion } from './lectura';
import type { Propuesta } from './propuesta';

/** What an open identity request had proposed and is never shown back in clear. */
export interface YaPropuesto {
  dniEnmascarado?: string | null | undefined;
  cuilPropuesto?: boolean | null | undefined;
}

export function CamposPropuesta({ tipo, form, bloqueado, propuesto }: {
  tipo: TipoCorreccion; form: UseFormReturn<Propuesta>; bloqueado: boolean; propuesto?: YaPropuesto | undefined;
}) {
  const { register, formState: { errors } } = form;
  const campo = (name: string, label: string, max: number, extra: { hint?: string | undefined; type?: string; inputMode?: 'numeric' | 'tel'; min?: string; max?: string } = {}) => {
    const { hint, ...rest } = extra;
    return (
      <Field key={name} label={`${label} (opcional)`} maxLength={max} autoComplete="off" error={errors[name]?.message}
        {...(hint ? { hint } : {})} {...rest} {...register(name)} />
    );
  };
  return (
    <fieldset disabled={bloqueado} className="grid min-w-0 gap-5 sm:grid-cols-2">
      {tipo === 'CORRECCION_CONTACTO'
        ? CONTACT_FIELDS.map((f) => campo(f.name, f.term, f.maxLength, f.name === 'telefonoContacto' ? { type: 'tel' } : {}))
        : (
          <>
            {campo('nombre', 'Nombre', MAX_LENGTH.nombre)}
            {campo('apellido', 'Apellido', MAX_LENGTH.apellido)}
            {campo('dni', 'DNI', MAX_LENGTH.dni, {
              inputMode: 'numeric',
              hint: propuesto?.dniEnmascarado ? `Habías propuesto ${propuesto.dniEnmascarado}. Si lo dejás vacío, se quita del pedido.` : 'Entre 7 y 9 dígitos.',
            })}
            {tipo === 'CORRECCION_IDENTIDAD' && campo('cuil', 'CUIL', MAX_LENGTH.cuil, {
              inputMode: 'numeric',
              hint: propuesto?.cuilPropuesto ? 'Habías propuesto un CUIL. Si lo dejás vacío, se quita del pedido.' : 'Once dígitos.',
            })}
            {tipo === 'CORRECCION_IDENTIDAD'
              && campo('fechaNacimiento', 'Fecha de nacimiento', MAX_LENGTH.fechaNacimiento, { type: 'date', min: FIRST_BIRTH_DATE, max: schoolToday() })}
          </>
        )}
    </fieldset>
  );
}
