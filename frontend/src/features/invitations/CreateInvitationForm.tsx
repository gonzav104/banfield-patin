import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { zodResolver } from '@hookform/resolvers/zod';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { useFamilyDetail } from '@/features/admin-familias/hooks';
import { FamilyPicker } from './FamilyPicker';
import { useCreateInvitation } from './hooks';
import { createInvitationErrorMessage } from './messages';
import type { CreatedInvitation, CreateInvitationInput } from './schemas';

const formSchema = z
  .object({
    mode: z.enum(['existing', 'new']),
    familyId: z.string().optional(),
    /** Optional: invite a person who already figures in the family (their account is then linked and verified). */
    tutorId: z.string().optional(),
    familyName: z.string().optional(),
    email: z.string().optional(),
    days: z.string().optional(),
  })
  .superRefine((value, ctx) => {
    if (value.mode === 'existing' && !value.familyId) {
      ctx.addIssue({ code: 'custom', path: ['familyId'], message: 'Elegí una familia de la lista.' });
    }
    const name = value.familyName?.trim() ?? '';
    if (value.mode === 'new') {
      if (!name) ctx.addIssue({ code: 'custom', path: ['familyName'], message: 'Ingresá un nombre de referencia.' });
      else if (name.length > 150) ctx.addIssue({ code: 'custom', path: ['familyName'], message: 'Máximo 150 caracteres.' });
    }
    const email = value.email?.trim() ?? '';
    if (email && (email.length > 180 || !z.email().safeParse(email).success)) {
      ctx.addIssue({ code: 'custom', path: ['email'], message: 'Ingresá un correo electrónico válido.' });
    }
    const days = value.days?.trim() ?? '';
    if (days && (!/^\d+$/.test(days) || Number(days) < 1)) {
      ctx.addIssue({ code: 'custom', path: ['days'], message: 'Ingresá un número de días entero y mayor a 0.' });
    }
  });

type FormValues = z.infer<typeof formSchema>;

function toInput(values: FormValues): CreateInvitationInput {
  const input: CreateInvitationInput =
    values.mode === 'existing'
      ? { familiaId: values.familyId ?? '', ...(values.tutorId ? { tutorId: values.tutorId } : {}) }
      : { nuevaFamilia: { nombreReferencia: (values.familyName ?? '').trim() } };
  const email = values.email?.trim();
  if (email) input.emailSugerido = email;
  const days = values.days?.trim();
  if (days) input.diasVigencia = Number(days);
  return input;
}

interface CreateInvitationFormProps {
  onCreated: (created: CreatedInvitation) => void;
  onCancel: () => void;
}

export function CreateInvitationForm({ onCreated, onCancel }: CreateInvitationFormProps) {
  const create = useCreateInvitation();
  const {
    register,
    handleSubmit,
    control,
    setValue,
    formState: { errors, isDirty },
  } = useForm<FormValues>({
    resolver: zodResolver(formSchema),
    defaultValues: { mode: 'new', familyId: undefined, tutorId: '', familyName: '', email: '', days: '' },
  });
  const guard = useUnsavedChangesGuard(isDirty);
  const mode = useWatch({ control, name: 'mode' });
  const chosenFamily = useWatch({ control, name: 'familyId' });
  const detail = useFamilyDetail(chosenFamily ?? '', mode === 'existing' && !!chosenFamily);
  const people = (detail.data?.tutores ?? []).filter((tutor) => tutor.activo);

  return (
    <form
      noValidate
      aria-label="Nueva invitación"
      onSubmit={(event) =>
        void handleSubmit((values) => create.mutate(toInput(values), { onSuccess: onCreated }))(event)
      }
      className="space-y-5 rounded-2xl border border-line bg-surface p-5"
    >
      <h2 className="text-lg font-bold">Nueva invitación</h2>
      {guard.panel}
      {create.error ? <Alert tone="error">{createInvitationErrorMessage(create.error)}</Alert> : null}

      <fieldset className="space-y-2">
        <legend className="text-sm font-semibold">¿Para qué familia?</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {(
            [
              ['new', 'Familia nueva'],
              ['existing', 'Familia existente'],
            ] as const
          ).map(([value, label]) => (
            <label
              key={value}
              className="flex min-h-11 cursor-pointer items-center gap-3 rounded-lg border border-line px-3 text-sm font-medium has-[:checked]:border-accent has-[:checked]:bg-accent-soft"
            >
              <input type="radio" value={value} className="size-4" {...register('mode')} />
              {label}
            </label>
          ))}
        </div>
      </fieldset>

      {mode === 'new' ? (
        <Field
          label="Nombre de referencia de la familia"
          required
          maxLength={150}
          hint="Cómo la identificás vos, por ejemplo el apellido."
          error={errors.familyName?.message}
          {...register('familyName')}
        />
      ) : (
        <Controller
          control={control}
          name="familyId"
          render={({ field }) => (
            <FamilyPicker
              value={field.value}
              onChange={(id) => {
                setValue('familyId', id, { shouldValidate: true });
                setValue('tutorId', '');
              }}
              error={errors.familyId?.message}
            />
          )}
        />
      )}

      {mode === 'existing' && chosenFamily && people.length > 0 ? (
        <div className="space-y-1">
          <label htmlFor="invitation-person" className="block text-sm font-semibold">
            ¿Es para alguien que ya figura en la familia? (opcional)
          </label>
          <select
            id="invitation-person"
            className="block min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-base text-ink"
            {...register('tutorId')}
          >
            <option value="">Una persona nueva</option>
            {people.map((tutor) => (
              <option key={tutor.id} value={tutor.id}>
                {tutor.nombre} {tutor.apellido}
                {tutor.parentesco ? ` (${tutor.parentesco})` : ''}
              </option>
            ))}
          </select>
          <p className="text-sm text-muted">
            Si elegís a una persona, su cuenta queda asociada a sus datos y no tiene que cargarlos de nuevo. No le da acceso a nada más.
          </p>
        </div>
      ) : null}

      <Field
        label="Correo sugerido (opcional)"
        type="email"
        inputMode="email"
        autoComplete="off"
        hint="Solo se muestra como sugerencia en el formulario de registro; la persona puede usar otro."
        error={errors.email?.message}
        {...register('email')}
      />
      <Field
        label="Vigencia en días (opcional)"
        inputMode="numeric"
        autoComplete="off"
        hint="Si lo dejás vacío se usa la vigencia por defecto del servidor."
        error={errors.days?.message}
        {...register('days')}
      />

      <div className="flex flex-col gap-2 sm:flex-row sm:justify-end">
        <Button variant="outline" onClick={() => guard.ask(onCancel)} disabled={create.isPending}>
          Cancelar
        </Button>
        <Button type="submit" disabled={create.isPending} aria-busy={create.isPending}>
          {create.isPending ? 'Creando…' : 'Crear invitación'}
        </Button>
      </div>
    </form>
  );
}
