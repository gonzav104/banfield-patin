import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { schoolToday } from '@/features/apto-fisico/form';
import { prepareDocument, type PreparedDocument } from '@/features/familia/image-normalization';
import { uploadFailure } from '@/features/familia/upload-outcome';
import { newIdempotencyKey } from '@/features/familia/use-document-upload';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { uploadReceipt } from './api';
import { formatMoney } from './format';
import { useRegisterPayment } from './hooks';
import {
  PAYMENT_ACTION, PAYMENT_DATE_LABEL, PAYMENT_FILE_LABEL, PAYMENT_FUTURE_DATE, PAYMENT_NEEDS_DATE, PAYMENT_NEEDS_FILE, PAYMENT_PICK, PAYMENT_PICK_OTHER, PAYMENT_PREPARE_MESSAGES, PAYMENT_TEXT,
  PAYMENT_TITLE, paymentErrorMessage,
} from './messages';
import type { License } from './schemas';

/** The backend's default (`documentos.carga.max-bytes`); the server stays the authority and answers 413 above its own limit. */
const RECEIPT_MAX_BYTES = 5_000_000;

const PICKER = 'inline-flex min-h-11 items-center justify-center rounded-lg border border-line bg-surface px-4 text-sm font-semibold text-ink peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-accent';

/**
 * The payment of a license: the receipt is uploaded to the private store (idempotent by key) and then the payment is recorded
 * with its id. The attempt (key, exact bytes, the id already stored) lives only in this component's memory: a retry sends the
 * SAME bytes with the SAME key, and when the upload already succeeded it is not repeated.
 */
export function PaymentForm({ athleteId, seasonId, license, busy, stale, onBusy }: {
  athleteId: string; seasonId: string; license: License; busy: boolean; stale: boolean; onBusy: (value: boolean) => void;
}) {
  const register = useRegisterPayment(athleteId, seasonId);
  const [date, setDate] = useState('');
  const [file, setFile] = useState<{ name: string } | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [progress, setProgress] = useState<number | null>(null);
  const prepared = useRef<PreparedDocument | null>(null);
  const attempt = useRef<{ key: string; receiptId: string | null } | null>(null);
  const sending = useRef(false);
  const mounted = useRef(true);
  const input = useRef<HTMLInputElement>(null);
  const [recorded, setRecorded] = useState(false);
  const guard = useUnsavedChangesGuard(!recorded && (date !== '' || file !== null));
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; prepared.current = null; attempt.current = null; };
  }, []);

  async function choose(selected: File | undefined) {
    prepared.current = null;
    attempt.current = null;
    setFile(null);
    setMessage(null);
    if (!selected) return;
    const result = await prepareDocument(selected, RECEIPT_MAX_BYTES);
    if (!mounted.current) return;
    if (!result.ok) {
      setMessage(PAYMENT_PREPARE_MESSAGES[result.reason]);
      if (input.current) input.current.value = '';
      return;
    }
    prepared.current = result.prepared;
    setFile({ name: selected.name });
  }

  async function submit() {
    if (sending.current) return;
    if (prepared.current === null) return setMessage(PAYMENT_NEEDS_FILE);
    if (date === '') return setMessage(PAYMENT_NEEDS_DATE);
    if (date > schoolToday()) return setMessage(PAYMENT_FUTURE_DATE);
    sending.current = true;
    onBusy(true);
    setMessage(null);
    const bytes = prepared.current;
    if (attempt.current === null) attempt.current = { key: newIdempotencyKey(), receiptId: null };
    const current = attempt.current;
    try {
      if (current.receiptId === null) {
        try {
          current.receiptId = await uploadReceipt({ athleteId, prepared: bytes, idempotencyKey: current.key, onProgress: (fraction) => mounted.current && setProgress(typeof fraction === 'number' ? fraction : null) });
        } catch (error) {
          const failure = uploadFailure(error, RECEIPT_MAX_BYTES);
          if (failure.action === 'choose-other-file' || failure.action === 'refresh') {
            prepared.current = null;
            attempt.current = null;
            if (mounted.current) { setFile(null); if (input.current) input.current.value = ''; }
          }
          if (mounted.current) setMessage(failure.message);
          return;
        }
      }
      try {
        await register.mutateAsync({ licenseId: license.id, paymentDate: date, receiptId: current.receiptId });
        if (mounted.current) setRecorded(true);
      } catch (error) {
        const failure = ApiError.from(error);
        if (failure.code === 'COMPROBANTE_PAGO_INVALIDO') {
          prepared.current = null;
          attempt.current = null;
          if (mounted.current) { setFile(null); if (input.current) input.current.value = ''; }
        }
        if (mounted.current) setMessage(paymentErrorMessage(failure));
      }
    } finally {
      sending.current = false;
      if (mounted.current) setProgress(null);
      onBusy(false);
    }
  }

  const id = `pay-${license.id}`;
  return (
    <section aria-labelledby={`${id}-title`} className="space-y-3 rounded-xl border border-line bg-surface-2 p-4">
      <h4 id={`${id}-title`} className="font-bold">{PAYMENT_TITLE}</h4>
      <p className="text-sm text-muted">{PAYMENT_TEXT}</p>
      <p className="text-sm">Importe a pagar: <strong className="tabular-nums">{formatMoney(license.importe)}</strong></p>
      {guard.panel}
      {message && !stale ? <Alert tone="error">{message}</Alert> : null}
      <div>
        <label htmlFor={`${id}-date`} className="mb-1 block text-sm font-semibold">{PAYMENT_DATE_LABEL}</label>
        <Input id={`${id}-date`} type="date" value={date} max={schoolToday()} disabled={busy} onChange={(e) => setDate(e.target.value)} />
      </div>
      <div>
        <label htmlFor={`${id}-file`} className="mb-1 block text-sm font-semibold">{PAYMENT_FILE_LABEL}</label>
        <div className="flex flex-wrap items-center gap-3">
          <input id={`${id}-file`} ref={input} type="file" accept="image/jpeg,image/png,application/pdf" disabled={busy}
            onChange={(e) => void choose(e.target.files?.[0])} className="peer sr-only" />
          <label htmlFor={`${id}-file`} className={cn(PICKER, busy ? 'opacity-60' : 'cursor-pointer hover:bg-accent-soft')}>{file ? PAYMENT_PICK_OTHER : PAYMENT_PICK}</label>
          {file ? <p className="min-w-0 break-all text-sm text-muted">Archivo elegido: {file.name}</p> : null}
        </div>
      </div>
      {progress !== null ? <p className="text-sm text-muted" role="status">Enviando el comprobante… {Math.round(progress * 100)} %</p> : null}
      <Button type="button" disabled={busy || stale} onClick={() => void submit()}>{PAYMENT_ACTION}</Button>
    </section>
  );
}
