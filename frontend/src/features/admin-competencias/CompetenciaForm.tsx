import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { zodResolver } from '@hookform/resolvers/zod';
import { useId, type ReactNode } from 'react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { FormSection } from '@/components/ui/form-section';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import type { CompetitionInput } from './api';
import { fromSchoolInput, toSchoolInput } from './datetime';
import { TYPE_LABELS } from './messages';
import { COMPETITION_TYPES, type Competition } from './schemas';
import { selectClass, textareaClass } from './ui';

/** No control characters (line breaks are allowed only in multi-line texts, as the backend does). */
const oneLine = (max: number, required: string) =>
  z.string().trim().min(1, required).max(max, `Como máximo ${max} caracteres.`);

const formSchema = z
  .object({
    temporadaId: z.string().min(1, 'Elegí la temporada.'),
    nombre: oneLine(180, 'Ingresá el nombre.'),
    tipo: z.string().min(1, 'Elegí el tipo.'),
    lugar: oneLine(180, 'Ingresá el lugar.'),
    fecha: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, 'Ingresá la fecha.').refine((v) => v >= '2020-01-01' && v <= '2100-12-31', 'La fecha debe estar entre 2020 y 2100.'),
    limite: z.string().regex(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/, 'Ingresá la fecha y hora límite.').refine((v) => v >= '2020-01-01', 'La fecha límite debe ser de 2020 o posterior.'),
    descripcion: z.string().max(2000, 'Como máximo 2000 caracteres.'),
    motivoCambio: z.string().max(500, 'Como máximo 500 caracteres.'),
  })
  // Both are calendar values of the school's zone, so the text comparison is the calendar comparison.
  .refine((v) => v.limite.slice(0, 10) <= v.fecha, { path: ['limite'], message: 'La fecha límite no puede ser posterior a la fecha de la competencia.' });

type Values = z.infer<typeof formSchema>;

export type CompetitionSubmit = CompetitionInput & { motivoCambio?: string };

function Labelled({ label, error, hint, children }: { label: string; error?: string | undefined; hint?: string; children: (ids: { id: string; 'aria-invalid': true | undefined; 'aria-describedby': string | undefined }) => ReactNode }) {
  const id = useId();
  const described = [hint ? `${id}-hint` : null, error ? `${id}-error` : null].filter(Boolean).join(' ') || undefined;
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block text-sm font-semibold">{label}</label>
      {children({ id, 'aria-invalid': error ? true : undefined, 'aria-describedby': described })}
      {hint ? <p id={`${id}-hint`} className="text-sm text-muted">{hint}</p> : null}
      {error ? <p id={`${id}-error`} className="text-sm font-medium text-red-800">{error}</p> : null}
    </div>
  );
}

/**
 * Creation and edition. `competition` is the snapshot the administrator is editing: a published one keeps its type and season and
 * accepts a reason of the change.
 */
export function CompetenciaForm({ seasons, competition, busy, blocked = false, submitLabel, reasonError, onSubmit, onCancel }: {
  seasons: Season[];
  competition?: Competition;
  busy: boolean;
  /** Nothing is being sent, but sending again could create it twice. */
  blocked?: boolean;
  submitLabel: string;
  reasonError?: string | undefined;
  onSubmit: (input: CompetitionSubmit) => void;
  onCancel?: () => void;
}) {
  const published = competition?.estado === 'ABIERTA';
  const { register, handleSubmit, formState: { errors, isDirty } } = useForm<Values>({
    resolver: zodResolver(formSchema),
    defaultValues: {
      temporadaId: competition?.temporadaId ?? seasons.find((s) => s.activa)?.id ?? '',
      nombre: competition?.nombre ?? '',
      tipo: competition?.tipo ?? '',
      lugar: competition?.lugar ?? '',
      fecha: competition?.fecha ?? '',
      limite: competition ? toSchoolInput(competition.fechaLimiteConfirmacion) : '',
      descripcion: competition?.descripcion ?? '',
      motivoCambio: '',
    },
  });

  const guard = useUnsavedChangesGuard(isDirty);

  function submit(values: Values) {
    // An untouched deadline is sent exactly as stored (it may carry seconds the input cannot show).
    const unchanged = competition && values.limite === toSchoolInput(competition.fechaLimiteConfirmacion);
    const input: CompetitionSubmit = {
      temporadaId: values.temporadaId,
      nombre: values.nombre,
      tipo: values.tipo,
      lugar: values.lugar,
      fecha: values.fecha,
      fechaLimiteConfirmacion: unchanged ? competition.fechaLimiteConfirmacion : fromSchoolInput(values.limite),
    };
    if (values.descripcion.trim() !== '') input.descripcion = values.descripcion.trim();
    if (published && values.motivoCambio.trim() !== '') input.motivoCambio = values.motivoCambio.trim();
    onSubmit(input);
  }

  return (
    <form noValidate onSubmit={(event) => void handleSubmit(submit)(event)} className="space-y-8 rounded-2xl border border-line bg-surface p-5">
      {guard.panel}
      {published ? <p className="text-sm text-muted">La competencia está publicada: las familias verán lo que cambies. El tipo y la temporada no se modifican y las respuestas se conservan.</p> : null}
      <FormSection title="Datos de la competencia" plain>
        <div className="grid gap-4 sm:grid-cols-2">
          <Labelled label="Nombre" error={errors.nombre?.message}>
            {(ids) => <Input {...ids} {...register('nombre')} maxLength={180} autoComplete="off" />}
          </Labelled>
          <Labelled label="Tipo" error={errors.tipo?.message}>
            {(ids) => (
              <select {...ids} {...register('tipo')} disabled={published} className={selectClass}>
                <option value="">Elegí un tipo</option>
                {COMPETITION_TYPES.map((t) => <option key={t} value={t}>{TYPE_LABELS[t]}</option>)}
              </select>
            )}
          </Labelled>
          <Labelled label="Temporada" error={errors.temporadaId?.message}>
            {(ids) => (
              <select {...ids} {...register('temporadaId')} disabled={published} className={selectClass}>
                <option value="">Elegí una temporada</option>
                {[...seasons].sort((a, b) => b.anio - a.anio).map((s) => <option key={s.id} value={s.id}>{s.anio}{s.activa ? ' (activa)' : ''}</option>)}
              </select>
            )}
          </Labelled>
        </div>
        <Labelled label="Descripción (opcional)" error={errors.descripcion?.message}>
          {(ids) => <textarea {...ids} {...register('descripcion')} rows={3} maxLength={2000} className={textareaClass} />}
        </Labelled>
      </FormSection>
      <FormSection title="Fecha y lugar" plain>
        <div className="grid gap-4 sm:grid-cols-2">
          <Labelled label="Lugar" error={errors.lugar?.message}>
            {(ids) => <Input {...ids} {...register('lugar')} maxLength={180} autoComplete="off" />}
          </Labelled>
          <Labelled label="Fecha de la competencia" error={errors.fecha?.message}>
            {(ids) => <Input {...ids} {...register('fecha')} type="date" />}
          </Labelled>
          <Labelled label="Límite de confirmación" hint="Fecha y hora de Argentina." error={errors.limite?.message}>
            {(ids) => <Input {...ids} {...register('limite')} type="datetime-local" />}
          </Labelled>
        </div>
      </FormSection>
      {published ? (
        <Labelled label="Motivo del cambio (opcional)" hint="Queda en el historial; las familias no lo ven." error={reasonError ?? errors.motivoCambio?.message}>
          {(ids) => <textarea {...ids} {...register('motivoCambio')} rows={2} maxLength={500} className={textareaClass} />}
        </Labelled>
      ) : null}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={busy || blocked}>{busy ? 'Guardando…' : submitLabel}</Button>
        {onCancel ? <Button type="button" variant="outline" disabled={busy} onClick={() => guard.ask(onCancel)}>Cancelar edición</Button> : null}
      </div>
    </form>
  );
}
