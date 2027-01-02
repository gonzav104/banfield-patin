import { leaving, useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ReadFailure } from '@/components/ui/read-failure';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Button } from '@/components/ui/button';
import { FilterSelect } from '@/components/ui/filter-panel';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { StatusBadge } from '@/features/familia/StatusBadge';
import { ApiError, readLost } from '@/lib/api-error';
import { BATCH_MAX, familyTutorPath, listPendingTutors, PAGE_SIZE, resolveTutor, verificationFilterSchema, verifyBatch, type BatchResult, type Decision, type PendingTutor, type VerificationFilter } from './api';
import { batchResultOk, batchResultText, classify, DNI_IMAGE_NOTE, documentState, failureText, LIST_ERROR_TEXT, OBSERVE_MAX, OBSERVE_WARNING } from './messages';

const DEFAULT_FILTER: VerificationFilter = 'DECLARADO';
const FILTER_OPTIONS: { value: VerificationFilter; label: string }[] = [
  { value: 'DECLARADO', label: 'Pendientes de verificar' },
  { value: 'OBSERVADO', label: 'Observados, esperan a la familia' },
];
const listKey = (estado: VerificationFilter, page: number) => ['admin', 'tutores-por-verificar', { estado, page }] as const;

function readFilter(value: string | null): VerificationFilter {
  const parsed = verificationFilterSchema.safeParse(value);
  return parsed.success ? parsed.data : DEFAULT_FILTER;
}

/** The address counts pages from 1; anything that is not a positive integer means the first page. */
function readPage(value: string | null): number {
  return value !== null && /^[1-9][0-9]{0,5}$/.test(value) ? Number(value) - 1 : 0;
}

type Notice = { tone: 'error' | 'success'; text: string };
type BatchOutcome = { name: string; result: string }[];

function Fact({ label, children, breakAll = false }: { label: string; children: string; breakAll?: boolean }) {
  return (
    <div className="min-w-0">
      <dt className="text-muted">{label}</dt>
      <dd className={breakAll ? 'break-all font-medium' : 'break-words font-medium'}>{children}</dd>
    </div>
  );
}

function ObservePanel({ id, name, busy, sent, onSend, onCancel }: { id: string; name: string; busy: boolean; sent: boolean; onSend: (reason: string) => void; onCancel: () => void }) {
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const trimmed = reason.trim();
  const guard = useUnsavedChangesGuard(trimmed !== '' && !sent, { insideView: true });

  function submit(event: React.FormEvent) {
    event.preventDefault();
    if (trimmed === '') return setError('Escribí qué tiene que corregir la familia.');
    if (trimmed.length > OBSERVE_MAX) return setError(`El motivo puede tener hasta ${OBSERVE_MAX} caracteres.`);
    setError(null);
    onSend(trimmed);
  }

  return (
    <form onSubmit={submit} noValidate aria-label={`Observar los datos de ${name}`} className="space-y-3 rounded-xl border border-amber-300 bg-amber-50 p-4">
      <label htmlFor={`reason-${id}`} className="block text-sm font-semibold">Qué tiene que corregir la familia</label>
      {guard.panel}
      <p className="text-sm text-muted">{OBSERVE_WARNING}</p>
      <textarea
        id={`reason-${id}`}
        value={reason}
        maxLength={OBSERVE_MAX}
        rows={3}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `reason-error-${id}` : undefined}
        onChange={(event) => {
          setReason(event.target.value);
          setError(null);
        }}
        className="block w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-base"
      />
      {error ? <p id={`reason-error-${id}`} className="text-sm text-red-800">{error}</p> : null}
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={busy}>Enviar observación</Button>
        <Button type="button" variant="ghost" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  );
}

function TutorRow({ tutor, search, selected, busy, sent, onSelect, onVerify, onObserve }: { tutor: PendingTutor; search: string; selected: boolean; busy: boolean; sent: boolean; onSelect: (on: boolean) => void; onVerify: () => void; onObserve: (reason: string) => void }) {
  const [observing, setObserving] = useState(false);
  const name = `${tutor.nombre} ${tutor.apellido}`;
  const declared = tutor.estado === 'DECLARADO';
  return (
    <li className="space-y-3 px-4 py-4">
      <div className="flex flex-wrap items-start gap-3">
        {declared ? (
          <label className="-mx-3 -mb-3 -mt-2 flex size-11 shrink-0 items-center justify-center">
            <input type="checkbox" className="size-5" checked={selected} disabled={busy} aria-label={`Seleccionar a ${name}`} onChange={(event) => onSelect(event.target.checked)} />
          </label>
        ) : null}
        <div className="min-w-0 flex-1 space-y-1">
          <p className="break-words font-semibold">
            {name}
            {tutor.parentesco ? <span className="font-normal text-muted"> · {tutor.parentesco}</span> : null}
          </p>
          <p className="text-sm text-muted">
            Familia:{' '}
            <Link to={familyTutorPath(tutor)} state={{ reviewQueue: { name: 'tutores', search } }} aria-label={`${tutor.familiaNombre ?? 'Ver la familia'}: ver la ficha de ${name}`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
              {tutor.familiaNombre ?? 'Ver la familia'}
            </Link>
          </p>
        </div>
        <StatusBadge tone={declared ? 'info' : 'warning'} srLabel="Estado: ">{declared ? 'Pendiente de verificar' : 'Observado'}</StatusBadge>
      </div>
      <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
        <Fact label="DNI">{tutor.dni ?? 'no informado'}</Fact>
        <Fact label="Teléfono">{tutor.telefono ?? 'no informado'}</Fact>
        <Fact label="Correo" breakAll>{tutor.email ?? 'no informado'}</Fact>
        <Fact label="Cargado por">{tutor.origen === 'ADMIN' ? 'el club' : 'la familia'}</Fact>
        <Fact label="DNI frente">{documentState(tutor.dniFrente)}</Fact>
        <Fact label="DNI dorso">{documentState(tutor.dniDorso)}</Fact>
      </dl>
      {tutor.coincidenciasEnOtrasFamilias > 0 ? (
        <Alert tone="warning">
          {tutor.coincidenciasEnOtrasFamilias === 1
            ? 'Hay 1 adulto de otra familia con el mismo DNI.'
            : `Hay ${tutor.coincidenciasEnOtrasFamilias} adultos de otra familia con el mismo DNI.`}
        </Alert>
      ) : null}
      {tutor.estado === 'OBSERVADO' && tutor.motivoObservacion ? <p className="text-sm text-muted">Motivo que ve la familia: {tutor.motivoObservacion}</p> : null}
      {observing ? (
        <ObservePanel id={tutor.tutorId} name={name} busy={busy} sent={sent} onSend={onObserve} onCancel={() => setObserving(false)} />
      ) : (
        <div className="flex flex-wrap gap-3">
          <Button type="button" disabled={busy} aria-label={`Verificar a ${name}`} onClick={onVerify}>Verificar</Button>
          <Button type="button" variant="outline" disabled={busy} aria-label={`Observar a ${name}`} onClick={() => setObserving(true)}>Observar</Button>
        </div>
      )}
    </li>
  );
}

function BatchResults({ outcome, onClose }: { outcome: BatchOutcome; onClose: () => void }) {
  const done = outcome.filter((item) => batchResultOk(item.result)).length;
  return (
    <section aria-label="Resultado de la verificación en lote" aria-live="polite" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <h2 className="text-base font-bold">Resultado de cada persona</h2>
      <p className="text-sm text-muted">{done} de {outcome.length} quedaron verificadas.</p>
      <ul className="divide-y divide-line text-sm">
        {outcome.map((item, index) => (
          <li key={index} className="flex flex-wrap justify-between gap-2 py-2">
            <span className="break-words font-semibold">{item.name}</span>
            <span className={batchResultOk(item.result) ? 'text-accent-strong' : 'text-red-800'}>{batchResultText(item.result)}</span>
          </li>
        ))}
      </ul>
      <Button type="button" variant="outline" onClick={onClose}>Cerrar</Button>
    </section>
  );
}

function PendingList() {
  const [params, setParams] = useSearchParams();
  const estado = readFilter(params.get('estado'));
  const page = readPage(params.get('pagina'));
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: listKey(estado, page), queryFn: () => listPendingTutors({ estado, page }), placeholderData: keepPreviousData });
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [notice, setNotice] = useState<Notice | null>(null);
  const [outcome, setOutcome] = useState<BatchOutcome | null>(null);
  const sending = useRef(false);
  const data = query.data;

  // The tutor's detail page also shows the verification state: refresh both after any decision.
  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: ['admin', 'tutores-por-verificar'] }),
      queryClient.invalidateQueries({ queryKey: ['admin', 'tutor-detail'] }),
    ]);
  const decide = useMutation<void, ApiError, { tutorId: string; decision: Decision }>({ mutationFn: ({ tutorId, decision }) => resolveTutor(tutorId, decision) });
  const batch = useMutation<BatchResult[], ApiError, { tutorId: string; versionEsperada: string }[]>({ mutationFn: verifyBatch });
  const busy = decide.isPending || batch.isPending;

  function go(next: { estado?: VerificationFilter; page?: number }) {
    const nextFilter = next.estado ?? estado;
    const nextPage = next.page ?? 0;
    const search = new URLSearchParams();
    if (nextFilter !== DEFAULT_FILTER) search.set('estado', nextFilter);
    if (nextPage > 0) search.set('pagina', String(nextPage + 1));
    // The rows of another filter or page are other rows, and the selection does not travel with them.
    leaving(() => {
      setSelected(new Set());
      setNotice(null);
      setParams(search);
    });
  }

  function resolve(tutor: PendingTutor, decision: Decision, success: string) {
    if (sending.current) return;
    sending.current = true;
    setNotice(null);
    setOutcome(null);
    decide.mutate({ tutorId: tutor.tutorId, decision }, {
      onSuccess: () => {
        setNotice({ tone: 'success', text: success });
        setSelected((current) => new Set([...current].filter((id) => id !== tutor.tutorId)));
        void refresh();
      },
      onError: (failure) => {
        const error = ApiError.from(failure);
        setNotice({ tone: 'error', text: failureText(classify(error), error) });
        // Whatever the cause, the row on screen may be out of date: show what is stored now.
        void refresh();
      },
      onSettled: () => {
        sending.current = false;
      },
    });
  }

  const rows = data?.contenido ?? [];
  const selectable = rows.filter((row) => row.estado === 'DECLARADO');
  const chosen = selectable.filter((row) => selected.has(row.tutorId));
  const selectionGuard = useUnsavedChangesGuard(chosen.length > 0, { insideView: true });

  function verifySelected() {
    if (sending.current || chosen.length === 0 || chosen.length > BATCH_MAX) return;
    sending.current = true;
    setNotice(null);
    const names = new Map(chosen.map((row) => [row.tutorId, `${row.nombre} ${row.apellido}`]));
    batch.mutate(chosen.map((row) => ({ tutorId: row.tutorId, versionEsperada: row.version })), {
      onSuccess: (results) => {
        setOutcome(results.map((item) => ({ name: names.get(item.tutorId) ?? 'Persona', result: item.resultado })));
        setSelected(new Set());
        void refresh();
      },
      onError: (failure) => {
        const error = ApiError.from(failure);
        setNotice({ tone: 'error', text: failureText(classify(error), error) });
        void refresh();
      },
      onSettled: () => {
        sending.current = false;
      },
    });
  }

  function toggle(tutorId: string, on: boolean) {
    setSelected((current) => {
      const next = new Set(current);
      if (on) next.add(tutorId);
      else next.delete(tutorId);
      return next;
    });
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / PAGE_SIZE)) : 1;

  return (
    <div className="max-w-5xl space-y-6">
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración</p>
        <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">Tutores por verificar</h1>
        <p className="mt-2 text-muted">Datos que las familias declararon sobre otros adultos, del más antiguo al más reciente. Verificalos o pedí una corrección: no hace falta volver a escribirlos.</p>
        <p className="mt-2 text-sm text-muted">{DNI_IMAGE_NOTE}</p>
      </header>

      <section aria-label="Filtros" className="rounded-2xl border border-line bg-surface p-4">
        <div className="sm:max-w-xs">
          <FilterSelect id="verification-filter" label="Mostrar" value={estado} onChange={(value) => go({ estado: readFilter(value) })}>
            {FILTER_OPTIONS.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
          </FilterSelect>
        </div>
      </section>

      {/* A rejection takes the person to its reason: it shows far from the button that caused it (A3). */}
      {notice?.tone === 'error' ? <ErrorNotice>{notice.text}</ErrorNotice> : null}
      {notice?.tone === 'success' ? <Alert tone="success" role="status">{notice.text}</Alert> : null}
      {selectionGuard.panel}
      {outcome ? <BatchResults outcome={outcome} onClose={() => setOutcome(null)} /> : null}

      <section aria-label="Resultados" aria-busy={query.isFetching} className="space-y-3">
        {readLost(query) ? (
          <div className="space-y-3">
            <ReadFailure error={query.error} fallback={ApiError.from(query.error).kind === 'forbidden' ? 'No tenés permiso para ver los tutores por verificar.' : LIST_ERROR_TEXT} onRetry={() => void query.refetch()} />
          </div>
        ) : query.isPending || !data ? (
          <LoadingBlock label="Cargando los tutores por verificar…" />
        ) : data.contenido.length === 0 && data.totalElementos > 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>Esa página ya no existe.</p>
            <Button variant="outline" onClick={() => go({ page: 0 })}>Volver a la primera página</Button>
          </div>
        ) : data.contenido.length === 0 ? (
          <p role="status" className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            {estado === 'DECLARADO' ? 'No hay tutores pendientes de verificar.' : 'No hay tutores observados esperando a la familia.'}
          </p>
        ) : (
          <>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <p role="status" className="text-sm text-muted">{data.totalElementos} {data.totalElementos === 1 ? 'tutor' : 'tutores'}</p>
              {selectable.length > 0 ? (
                <div className="flex flex-wrap items-center gap-3">
                  <Button type="button" variant="outline" disabled={busy} onClick={() => setSelected(new Set(chosen.length === selectable.length ? [] : selectable.map((row) => row.tutorId)))}>
                    {chosen.length === selectable.length ? 'Quitar la selección' : 'Seleccionar los de esta página'}
                  </Button>
                  <Button type="button" disabled={busy || chosen.length === 0} onClick={verifySelected}>
                    Verificar seleccionados{chosen.length > 0 ? ` (${chosen.length})` : ''}
                  </Button>
                </div>
              ) : null}
            </div>
            <ul aria-label="Tutores por verificar" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {data.contenido.map((tutor) => (
                <TutorRow
                  key={`${tutor.tutorId}:${tutor.version}`}
                  tutor={tutor}
                  search={params.toString()}
                  selected={selected.has(tutor.tutorId)}
                  busy={busy}
                  sent={decide.isSuccess && decide.variables.tutorId === tutor.tutorId}
                  onSelect={(on) => toggle(tutor.tutorId, on)}
                  onVerify={() => resolve(tutor, { decision: 'VERIFICAR', versionEsperada: tutor.version }, 'Listo: los datos quedaron verificados.')}
                  onObserve={(motivo) => resolve(tutor, { decision: 'OBSERVAR', motivo, versionEsperada: tutor.version }, 'Listo: la familia va a ver tu observación.')}
                />
              ))}
            </ul>
            {totalPages > 1 ? <Pagination page={page} totalPages={totalPages} total={data.totalElementos} onPrevious={() => go({ page: page - 1 })} onNext={() => go({ page: page + 1 })} /> : null}
          </>
        )}
      </section>
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing, as every other administrative list does. */
export function AdminTutoresPorVerificarPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <PendingList key={identity} />;
}
