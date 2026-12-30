import { TOUCH_TARGET } from '@/lib/touch';
import { ReadFailure } from '@/components/ui/read-failure';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, NavigationType, useLocation, useNavigationType, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { schoolTimeWithSeconds } from '@/lib/school-time';
import { AUDIT_PAGE_SIZE, EMPTY_CRITERIA, fetchAuditEvents, fetchAuditFilters, type AuditCriteria } from './api';
import { groupByDay, lastDays, readable, readAddress, resourcePath, writeAddress } from './presentation';

const FIELD = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm';
const COLUMNS = 'md:grid-cols-[7rem_minmax(0,1.2fr)_minmax(0,1fr)_minmax(0,1.3fr)]';
const RANGES = [
  { label: 'Hoy', days: 1 },
  { label: 'Últimos 7 días', days: 7 },
  { label: 'Últimos 30 días', days: 30 },
];

/** A value that came in the address and the club does not list (any more) still shows as chosen, never as a blank select. */
const withChosen = (options: string[], chosen: string) => (chosen === '' || options.includes(chosen) ? options : [...options, chosen]);

export function AuditoriaPage() {
  const [params, setParams] = useSearchParams();
  const { criteria, page, anchor } = readAddress(params);
  const applied = writeAddress(criteria, 0, null).toString();
  const [draft, setDraft] = useState<AuditCriteria>(criteria);
  const [seen, setSeen] = useState(applied);
  const state = useLocation().state as { fromForm?: unknown } | null;
  const fromForm = useNavigationType() === NavigationType.Push && state?.fromForm === true;
  // «Atrás», «Adelante» and links may change what is applied: the form follows it. A change of page leaves the form alone, and so
  // does what the form itself applied: the address arrives later, and by then something else may have been chosen.
  if (seen !== applied) {
    setSeen(applied);
    if (!fromForm) setDraft(criteria);
  }
  const filters = useQuery({ queryKey: ['admin', 'audit', 'filters'], queryFn: fetchAuditFilters });
  // Every request is itself audited: no automatic refetch on focus.
  const events = useQuery({
    queryKey: ['admin', 'audit', criteria, page, anchor],
    queryFn: () => fetchAuditEvents(criteria, page, anchor),
    placeholderData: keepPreviousData,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
  const data = events.data;
  const invalidRange = draft.desde !== '' && draft.hasta !== '' && draft.desde > draft.hasta;
  const active = Object.values(criteria).filter((value) => value !== '').length;
  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / AUDIT_PAGE_SIZE)) : 1;

  const set = (key: keyof AuditCriteria) => (value: string) => setDraft((current) => ({ ...current, [key]: value }));
  const apply = (next: AuditCriteria) => {
    // Only what the address accepts is applied, and only that stays in the form.
    const { criteria: accepted } = readAddress(writeAddress(next, 0, null));
    setDraft(accepted);
    setParams(writeAddress(accepted, 0, null), { state: { fromForm: true } });
  };
  const goToPage = (next: number, nextAnchor: number | null) => setParams(writeAddress(criteria, next, nextAnchor));
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!invalidRange) apply(draft);
  };

  return (
    <div className="max-w-5xl space-y-6">
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración</p>
        <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Auditoría</h1>
        <p className="mt-2 text-muted">Acciones sensibles registradas en tu escuela. Esta consulta también queda registrada. Los horarios son de Argentina.</p>
      </header>

      <form onSubmit={submit}>
        <FilterPanel
          label="Filtros de auditoría"
          active={active}
          columns="lg:grid-cols-3"
          search={
            <div role="group" aria-label="Períodos rápidos" className="flex flex-wrap gap-2">
              {RANGES.map(({ label, days }) => {
                const range = lastDays(days);
                return (
                  <Button key={label} type="button" variant="outline" aria-pressed={criteria.desde === range.desde && criteria.hasta === range.hasta} className="aria-pressed:border-accent aria-pressed:bg-accent-soft aria-pressed:text-accent-strong" onClick={() => apply({ ...draft, ...range })}>
                    {label}
                  </Button>
                );
              })}
            </div>
          }
        >
          <label className="min-w-0 text-sm font-semibold">
            <span className="mb-1 block">Desde</span>
            <input type="date" className={FIELD} value={draft.desde} onChange={(event) => set('desde')(event.target.value)} />
          </label>
          <label className="min-w-0 text-sm font-semibold">
            <span className="mb-1 block">Hasta</span>
            <input type="date" className={FIELD} value={draft.hasta} onChange={(event) => set('hasta')(event.target.value)} />
          </label>
          <FilterSelect id="audit-action" label="Acción" value={draft.accion} onChange={set('accion')}>
            <option value="">Todas</option>
            {withChosen(filters.data?.acciones ?? [], draft.accion).map((value) => (
              <option key={value} value={value}>
                {readable(value)}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect id="audit-resource" label="Recurso" value={draft.recurso} onChange={set('recurso')}>
            <option value="">Todos</option>
            {withChosen(filters.data?.recursos ?? [], draft.recurso).map((value) => (
              <option key={value} value={value}>
                {readable(value)}
              </option>
            ))}
          </FilterSelect>
          <FilterSelect id="audit-user" label="Usuario" value={draft.usuarioId} onChange={set('usuarioId')}>
            <option value="">Todos</option>
            {withChosen((filters.data?.usuarios ?? []).map((user) => user.id), draft.usuarioId).map((id) => (
              <option key={id} value={id}>
                {filters.data?.usuarios.find((user) => user.id === id)?.nombre ?? 'Usuario elegido'}
              </option>
            ))}
          </FilterSelect>
          <div className="flex flex-wrap items-end gap-2">
            <Button type="submit" disabled={invalidRange}>
              Filtrar
            </Button>
            <Button type="button" variant="outline" onClick={() => apply(EMPTY_CRITERIA)}>
              Limpiar
            </Button>
          </div>
          {invalidRange ? (
            <p role="alert" className="text-sm font-semibold text-red-800 sm:col-span-2 lg:col-span-3">
              «Desde» no puede ser posterior a «Hasta».
            </p>
          ) : null}
        </FilterPanel>
      </form>

      {filters.isError && !filters.data ? <ReadFailure error={filters.error} message="No pudimos cargar las opciones de los filtros." fallback="No pudimos cargar las opciones de los filtros." onRetry={() => void filters.refetch()} /> : null}

      {events.isPending ? <LoadingBlock label="Cargando los eventos…" /> : null}
      {events.isError ? (
        <ReadFailure error={events.error} fallback="No pudimos cargar la auditoría." onRetry={() => void events.refetch()} />
      ) : null}
      {data ? (
        <section aria-label="Eventos" aria-busy={events.isFetching} className="space-y-5">
          <p role="status" className="text-sm text-muted">
            {data.totalElementos === 0 ? 'No hay eventos con esos filtros.' : `${data.totalElementos} ${data.totalElementos === 1 ? 'evento' : 'eventos'}`}
          </p>
          {data.contenido.length === 0 && data.totalElementos > 0 ? (
            <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
              <p>Esa página ya no existe.</p>
              <Button variant="outline" onClick={() => goToPage(0, null)}>Volver a la primera página</Button>
            </div>
          ) : null}
          {groupByDay(data.contenido).map(({ day, label, rows }) => (
            <section key={day} aria-labelledby={`day-${day}`} className="space-y-2">
              <h2 id={`day-${day}`} className="text-base font-bold">{label}</h2>
              <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
                {rows.map((row) => {
                  const path = resourcePath(row.recursoTipo, row.recursoId);
                  return (
                    <li key={row.id} className={`grid grid-cols-[6.5rem_minmax(0,1fr)] gap-x-3 gap-y-1 px-4 py-3 text-sm md:gap-4 ${COLUMNS}`}>
                      <time dateTime={row.fecha} className="row-span-3 text-muted md:row-span-1">{schoolTimeWithSeconds(new Date(row.fecha))}</time>
                      <span className="min-w-0 break-words font-semibold">{readable(row.accion)}</span>
                      <span className="min-w-0 break-words">{row.usuario ?? 'Sin usuario'}</span>
                      <span className="min-w-0">
                        {path ? (
                          <Link to={path} className={`${TOUCH_TARGET} font-semibold text-accent-fg underline underline-offset-4`}>{readable(row.recursoTipo)}</Link>
                        ) : (
                          readable(row.recursoTipo)
                        )}
                        {row.recursoId ? (
                          <details className={path ? 'mt-3 text-xs text-muted' : 'text-xs text-muted'}>
                            <summary className="min-h-11 cursor-pointer content-center">Ver identificador</summary>
                            <span className="block break-all">{row.recursoId}</span>
                          </details>
                        ) : null}
                      </span>
                    </li>
                  );
                })}
              </ul>
            </section>
          ))}
          {data.totalElementos > AUDIT_PAGE_SIZE ? (
            <Pagination
              page={page}
              totalPages={totalPages}
              total={data.totalElementos}
              busy={events.isPlaceholderData}
              onPrevious={() => goToPage(page - 1, anchor)}
              onNext={() => {
                // While the previous list is still on screen its first event is not the anchor of this one.
                if (!events.isPlaceholderData) goToPage(page + 1, anchor ?? data.contenido[0]?.id ?? null);
              }}
            />
          ) : null}
        </section>
      ) : null}
    </div>
  );
}
