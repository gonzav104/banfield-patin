import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useEffect, useId, useRef } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Button } from '@/components/ui/button';
import { Alert } from '@/components/ui/alert';
import { Field } from '@/components/ui/field';
import { schoolToday } from '@/features/apto-fisico/form';
import { needsWadaDates, WADA_ALREADY_EXPIRED, WADA_DATES_HELP, WADA_ISSUED_MIN, wadaDatesSchema, type WadaDates } from '@/features/documentos-federativos/federation-documents';
import type { DocumentReviewAction } from './api';
import { documentTypeLabel } from './messages';
import type { AdminDocument } from './schemas';

const NO_DATES: WadaDates = { fechaEmision: '', fechaVencimiento: '' };

export function DocumentReviewDialog({ document, action, draft = '', draftDates = NO_DATES, pending, onCancel, onConfirm }: {
  document: AdminDocument;
  action: DocumentReviewAction;
  /** The reason written in an attempt on this document that could not be confirmed. */
  draft?: string;
  /** The same for the dates of a WADA certificate. */
  draftDates?: WadaDates | undefined;
  pending: boolean;
  onCancel: () => void;
  onConfirm: (reason: string, dates?: WadaDates) => Promise<void>;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const title = useId();
  const reason = useId();
  const hint = useId();
  const error = useId();
  const observing = action === 'OBSERVADO';
  const withDates = needsWadaDates(document.tipo, action);
  const today = schoolToday();
  const reasonSchema = z.object({
    motivo: z.string().trim().refine((value) => !observing || (value !== '' && [...value].length <= 500),
      'Ingresá un motivo de entre 1 y 500 caracteres.'),
  });
  const anyDates = z.object({ fechaEmision: z.string(), fechaVencimiento: z.string() });
  const { register, handleSubmit, formState, watch } = useForm({
    resolver: zodResolver(reasonSchema.and(withDates ? wadaDatesSchema(today) : anyDates)),
    defaultValues: { motivo: draft, ...draftDates },
  });
  const expiry = watch('fechaVencimiento');
  // A draft handed back by a failed attempt is still unsaved, so this compares with empty and not with the defaults.
  const guard = useUnsavedChangesGuard((observing && watch('motivo') !== '') || (withDates && (watch('fechaEmision') !== '' || expiry !== '')));

  useEffect(() => {
    const element = dialog.current;
    if (!element) return;
    const trigger = element.ownerDocument.activeElement;
    const row = trigger?.closest('[data-review-scope], li');
    if (typeof element.showModal === 'function') element.showModal();
    else element.setAttribute('open', ''); // DOM environments without a modal implementation.
    element.querySelector<HTMLElement>(observing ? 'textarea' : withDates ? 'input' : 'button')?.focus();
    return () => {
      if (typeof element.close === 'function') element.close();
      if (trigger instanceof HTMLElement && trigger.isConnected && !trigger.matches(':disabled')) trigger.focus();
      else if (row?.isConnected) row.querySelector<HTMLElement>('button:not(:disabled)')?.focus();
    };
  }, [observing, withDates]);

  return (
    <dialog ref={dialog} aria-labelledby={title} aria-describedby={hint}
      onCancel={(event) => { event.preventDefault(); if (!pending) onCancel(); }}
      className="m-auto w-[calc(100%_-_2rem)] max-w-lg rounded-2xl border border-line p-5 shadow-lg backdrop:bg-black/35">
      <form noValidate className="space-y-4" onSubmit={(event) => {
        void handleSubmit(({ motivo, fechaEmision, fechaVencimiento }) => onConfirm(motivo, withDates ? { fechaEmision, fechaVencimiento } : undefined))(event);
      }}>
        <h3 id={title} className="font-bold">{observing ? 'Observar' : 'Aprobar'} documento: {documentTypeLabel(document.tipo)}</h3>
        <p id={hint} className="text-sm">
          {observing && document.estado === 'APROBADO' ? 'Esta decisión revoca la aprobación del documento. ' : null}
          {observing ? 'La familia podrá leer el motivo de la observación.' : withDates ? WADA_DATES_HELP : 'Confirmá que el documento cumple los requisitos.'}
        </p>
        {guard.panel}
        {observing ? (
          <div className="space-y-1">
            <label htmlFor={reason} className="block text-sm font-semibold">Motivo de la observación</label>
            <textarea id={reason} rows={4} disabled={pending} aria-required="true"
              aria-invalid={!!formState.errors.motivo} aria-describedby={formState.errors.motivo ? error : hint}
              className="w-full rounded-md border border-line p-2 focus-visible:outline-2 focus-visible:outline-accent"
              {...register('motivo')} />
            {formState.errors.motivo ? <p id={error} role="alert" className="text-sm">{formState.errors.motivo.message}</p> : null}
          </div>
        ) : null}
        {withDates ? (
          <div className="space-y-4">
            <Field label="Fecha de emisión" type="date" min={WADA_ISSUED_MIN} max={today} disabled={pending} required error={formState.errors.fechaEmision?.message} {...register('fechaEmision')} />
            <Field label="Fecha de vencimiento" type="date" disabled={pending} required error={formState.errors.fechaVencimiento?.message} {...register('fechaVencimiento')} />
            {expiry !== '' && expiry < today && !formState.errors.fechaVencimiento ? <Alert tone="warning">{WADA_ALREADY_EXPIRED}</Alert> : null}
          </div>
        ) : null}
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variant="outline" disabled={pending} onClick={onCancel}>Cancelar</Button>
          <Button type="submit" disabled={pending || formState.isSubmitting}>
            {pending ? 'Guardando…' : observing ? 'Confirmar observación' : 'Confirmar aprobación'}
          </Button>
        </div>
      </form>
    </dialog>
  );
}
