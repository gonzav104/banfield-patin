import { zodResolver } from '@hookform/resolvers/zod';
import { useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Field } from '@/components/ui/field';
import { AthleteFields } from '@/features/admin-deportistas/AthleteFields';
import { EMPTY, FIELDS, toInput, validate, type Errors, type FieldName } from '@/features/admin-deportistas/athlete-form';
import type { DetalleSolicitud } from './lectura';

const datos = Object.fromEntries(FIELDS.map((campo) => [campo, z.string()])) as Record<FieldName, z.ZodString>;
const esquema = z.object({
  ...datos,
  relacionDeclarada: z.string().trim().min(1, 'Contanos cuál es tu relación con el deportista.').max(100, 'Usá hasta 100 caracteres.'),
}).superRefine((valor, contexto) => {
  const errores = validate(valor);
  for (const campo of FIELDS) {
    const message = errores[campo];
    if (message) contexto.addIssue({ code: 'custom', path: [campo], message });
  }
});

export type BorradorSolicitud = z.infer<typeof esquema>;

export function datosParaSolicitud(borrador: BorradorSolicitud) {
  return { datos: toInput(borrador), relacionDeclarada: borrador.relacionDeclarada };
}

export function useDatosSolicitud(detalle?: DetalleSolicitud) {
  const valores: BorradorSolicitud = { ...EMPTY, relacionDeclarada: detalle?.relacionDeclarada ?? '' };
  if (detalle) {
    for (const campo of FIELDS) {
      if (campo !== 'dni' && campo !== 'cuil') valores[campo] = detalle[campo] ?? '';
    }
  }
  return useForm<BorradorSolicitud>({ resolver: zodResolver(esquema), defaultValues: valores });
}

export function CamposDatosSolicitud({ form, bloqueado }: { form: ReturnType<typeof useDatosSolicitud>; bloqueado: boolean }) {
  const { control, register, setValue, formState } = form;
  const valores = useWatch({ control });
  const errores: Errors = {};
  for (const campo of FIELDS) {
    const mensaje = formState.errors[campo]?.message;
    if (mensaje) errores[campo] = mensaje;
  }
  return (
    <fieldset disabled={bloqueado} className="space-y-5">
      <AthleteFields values={{ ...EMPTY, ...valores }} errors={errores} onChange={(campo, valor) =>
        setValue(campo, valor, { shouldDirty: true, shouldValidate: formState.isSubmitted })} />
      <Field {...register('relacionDeclarada')} label="Relación con el deportista" required maxLength={100}
        hint="Por ejemplo: madre, padre o tutor." error={formState.errors.relacionDeclarada?.message} />
    </fieldset>
  );
}
