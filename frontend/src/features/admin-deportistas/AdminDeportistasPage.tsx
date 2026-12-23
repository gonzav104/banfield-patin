import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { Status, type StatusTone } from '@/components/ui/status';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { useSession } from '@/features/auth/session';
import { Pagination } from '@/features/familia/Pagination';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { useDebouncedValue } from '@/features/invitations/useDebouncedValue';
import { ApiError } from '@/lib/api-error';
import { ATHLETE_PAGE_SIZE, SEARCH_MAX_LENGTH } from './api';
import { AthleteStatusBadge } from './AthleteStatusBadge';
import { useAthleteList } from './hooks';
import { DEFAULT_STATUS, listQuery, readListFilters, type ListFilters } from './list-params';
import { listErrorMessage } from './messages';
import { athleteStatusFilterSchema, type AthletePage, type AthleteStatusFilter, type AthleteSummary } from './schemas';
import { APTO_STATES, APTO_TONES, DNI_STATES, DNI_TONES, ENROLLMENT_STATES, ENROLLMENT_TONES } from './summary-state';

const SEARCH_DELAY_MS = 300;

const STATUS_OPTIONS: { value: AthleteStatusFilter; label: string }[] = [
  { value: 'ACTIVOS', label: 'Activos' },
  { value: 'INACTIVOS', label: 'Inactivos' },
  { value: 'TODOS', label: 'Todos' },
];

const ROW_COLUMNS = 'md:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)_minmax(0,1.3fr)]';

const SELECT = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm';

function FilterSelect({ id, label, value, onChange, children }: { id: string; label: string; value: string; onChange: (value: string) => void; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <label htmlFor={id} className="mb-1 block text-sm font-semibold">
        {label}
      </label>
      <select id={id} value={value} onChange={(event) => onChange(event.target.value)} className={SELECT}>
        {children}
      </select>
    </div>
  );
}

const sameOption = (a: string, b: string) => a.toLowerCase() === b.toLowerCase();

/** A category or a division, as the backend offers it for the chosen season and status. */
function OptionFilter({ id, label, options, chosen, onChange }: { id: string; label: string; options: string[] | null; chosen: string; onChange: (value: string) => void }) {
  const offered = options?.find((option) => sameOption(option, chosen));
  // Until the options arrive the chosen value is shown on its own, so the screen never hides an active filter.
  const all = chosen === '' || offered !== undefined ? (options ?? []) : [chosen, ...(options ?? [])];
  return (
    <FilterSelect id={id} label={label} value={offered ?? chosen} onChange={onChange}>
      <option value="">Todas</option>
      {all.map((option) => (
        <option key={option} value={option}>
          {option}
        </option>
      ))}
    </FilterSelect>
  );
}

function RowState({ term, value, labels, tones }: { term: string; value: string; labels: Record<string, string>; tones: Record<string, StatusTone> }) {
  return (
    <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
      <dt className="w-32 text-xs font-semibold text-muted">{term}</dt>
      <dd>
        <Status tone={tones[value] ?? 'neutral'}>{labels[value] ?? value}</Status>
      </dd>
    </div>
  );
}

function SportsData({ athlete, hasSeason }: { athlete: AthleteSummary; hasSeason: boolean }) {
  const sports = athlete.deportivo;
  if (!sports) return <p className="text-sm text-muted">{hasSeason ? 'Sin datos deportivos' : 'Sin temporada'}</p>;
  return (
    <div className="min-w-0 break-words text-sm">
      <p className="font-semibold">
        {sports.categoria || 'Sin categoría'} · {sports.divisional || 'Sin divisional'}
      </p>
      <p className="text-muted">
        {sports.rama || 'Sin rama'} · {sports.numeroCorredor ? `N.º ${sports.numeroCorredor}` : 'Sin número'}
      </p>
    </div>
  );
}

function AthleteRow({ athlete, listSearch, season, hasSeason }: { athlete: AthleteSummary; listSearch: string; season: string | null; hasSeason: boolean }) {
  return (
    <li className={`relative grid grid-cols-1 gap-x-4 gap-y-3 px-4 py-4 hover:bg-surface-2 md:items-center ${ROW_COLUMNS}`}>
      <div className="flex min-w-0 items-center gap-3">
        <span aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-full border border-accent-line bg-accent-soft text-sm font-extrabold uppercase text-accent-strong">
          {athlete.nombre.charAt(0)}
          {athlete.apellido.charAt(0)}
        </span>
        <div className="min-w-0 space-y-1">
          <p className="break-words font-semibold">
            {/* The whole row opens the sheet: the link stretches over it, keeping one link and one accessible name. */}
            <Link
              to={`/admin/deportistas/${encodeURIComponent(athlete.id)}${season === null ? '' : `?temporada=${encodeURIComponent(season)}`}`}
              state={{ listSearch }}
              className="text-ink underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline"
            >
              {athlete.apellido}, {athlete.nombre}
            </Link>
          </p>
          <p className="break-all text-sm text-muted">
            DNI: <span>{athlete.dniEnmascarado || 'No informado'}</span>
          </p>
          <AthleteStatusBadge active={athlete.activo} />
        </div>
      </div>
      <SportsData athlete={athlete} hasSeason={hasSeason} />
      <dl className="space-y-1.5">
        {athlete.estadoDni ? <RowState term="DNI" value={athlete.estadoDni} labels={DNI_STATES} tones={DNI_TONES} /> : null}
        {athlete.apto ? <RowState term="Apto físico" value={athlete.apto} labels={APTO_STATES} tones={APTO_TONES} /> : null}
        {athlete.empadronamiento ? <RowState term="Empadronamiento" value={athlete.empadronamiento} labels={ENROLLMENT_STATES} tones={ENROLLMENT_TONES} /> : null}
      </dl>
    </li>
  );
}

/** Says why a state is missing from every row, so that an off module or a missing season never reads as «nothing pending». */
function MissingStates({ data }: { data: AthletePage }) {
  const notes = [
    data.temporadaId === null ? 'No hay una temporada activa: elegí una para ver datos deportivos, apto y empadronamiento.' : null,
    data.modulos?.documentos === false ? 'La documentación no está habilitada: no se muestran los estados de DNI ni de apto.' : null,
    data.modulos?.empadronamiento === false ? 'El empadronamiento no está habilitado.' : null,
  ].filter((note): note is string => note !== null);
  return notes.length === 0 ? null : (
    <div className="space-y-1 rounded-xl border border-line bg-surface-2 px-4 py-3 text-sm text-muted">
      {notes.map((note) => (
        <p key={note}>{note}</p>
      ))}
    </div>
  );
}

function AthleteList() {
  const [params, setParams] = useSearchParams();
  const filters = readListFilters(params);
  const { estado, temporada, categoria, divisional, page } = filters;
  const [search, setSearch] = useState('');
  const [filtersOpen, setFiltersOpen] = useState(false);
  const busqueda = useDebouncedValue(search.trim(), SEARCH_DELAY_MS);

  const athletes = useAthleteList({ estado, busqueda, page, temporadaId: temporada, categoria, divisional, incluirEstados: true });
  const seasons = useAllSeasons(true).data ?? [];
  const data = athletes.data;
  const activeFilters = [estado !== DEFAULT_STATUS, temporada !== null, categoria !== '', divisional !== ''].filter(Boolean).length;
  const filtering = activeFilters > 0 || busqueda !== '';

  const [dropped, setDropped] = useState<{ filters: string; address: string } | null>(null);

  // Two quick changes in a row must add up: the second one may run before the screen has rendered the first.
  const latest = useRef(params);
  useEffect(() => {
    latest.current = params;
  }, [params]);

  /** Any change of a filter goes back to the first page. */
  function go(next: Partial<ListFilters>, replace = false) {
    latest.current = listQuery({ ...readListFilters(latest.current), page: 0, ...next });
    setDropped(null);
    setParams(latest.current, { replace });
  }

  // A category or division that nobody has in the chosen season and status is dropped, and said, instead of leaving a filter
  // on that the options do not offer. An answer kept from other filters, or a cached one being refreshed, decides nothing.
  const settled = data !== undefined && !athletes.isPlaceholderData && !athletes.isFetching && !athletes.isError;
  const missing = (value: string, options: string[] | null | undefined) => settled && value !== '' && !!options && !options.some((o) => sameOption(o, value));
  const lostCategory = missing(categoria, data?.categorias);
  const lostDivision = missing(divisional, data?.divisionales);
  useEffect(() => {
    if (!lostCategory && !lostDivision) return;
    const names = [lostCategory ? `categoría «${categoria}»` : '', lostDivision ? `divisional «${divisional}»` : ''].filter(Boolean);
    go({ ...(lostCategory ? { categoria: '' } : {}), ...(lostDivision ? { divisional: '' } : {}) }, true);
    setDropped({ filters: names.join(' y '), address: latest.current.toString() });
  }, [lostCategory, lostDivision, categoria, divisional]);

  // The notice belongs to the address it left: any other filter or page takes it away, and a step back hides it.
  const notice = dropped !== null && dropped.address === params.toString() ? `Quitamos el filtro de ${dropped.filters}: nadie lo tiene en esta temporada y estado.` : '';

  function clearFilters() {
    setSearch('');
    setDropped(null);
    latest.current = new URLSearchParams();
    setParams(latest.current);
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / ATHLETE_PAGE_SIZE)) : 1;

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Administración</p>
          <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Deportistas</h1>
          <p className="mt-2 text-muted">Consultá los deportistas de la escuela. El DNI se muestra parcialmente: el completo está en el detalle.</p>
        </div>
        <Button asChild>
          <Link to="/admin/deportistas/nuevo">Nuevo deportista</Link>
        </Button>
      </header>

      <section aria-label="Filtros" className="grid gap-3 rounded-2xl border border-line bg-surface p-4">
        <div>
          <label htmlFor="athlete-search" className="mb-1 block text-sm font-semibold">
            Buscar por nombre, apellido o DNI
          </label>
          <Input
            id="athlete-search"
            type="search"
            value={search}
            maxLength={SEARCH_MAX_LENGTH}
            autoComplete="off"
            spellCheck={false}
            onChange={(event) => {
              setSearch(event.target.value);
              setDropped(null);
              if (page > 0) go({});
            }}
          />
        </div>
        {/* On small screens the search stays in sight and the rest folds under «Filtros». */}
        <Button type="button" variant="outline" className="md:hidden" aria-expanded={filtersOpen} aria-controls="athlete-more-filters" onClick={() => setFiltersOpen((open) => !open)}>
          Filtros{activeFilters === 0 ? '' : ` (${activeFilters})`}
        </Button>
        <div id="athlete-more-filters" className={`gap-3 sm:grid-cols-2 md:grid md:grid-cols-4 ${filtersOpen ? 'grid' : 'hidden'}`}>
          {/* The options of category and division belong to a season: changing it clears both. */}
          <FilterSelect
            id="athlete-season-filter"
            label="Temporada"
            value={temporada ?? data?.temporadaId ?? ''}
            onChange={(value) => go({ temporada: value === '' || seasons.some((s) => s.id === value && s.activa) ? null : value, categoria: '', divisional: '' })}
          >
            {(temporada ?? data?.temporadaId ?? null) === null ? <option value="">Sin temporada activa</option> : null}
            {seasons.map((season) => (
              <option key={season.id} value={season.id}>
                {season.anio}
                {season.activa ? ' (actual)' : ''}
              </option>
            ))}
          </FilterSelect>
          <OptionFilter id="athlete-category-filter" label="Categoría" options={data?.categorias ?? null} chosen={categoria} onChange={(value) => go({ categoria: value })} />
          <OptionFilter id="athlete-division-filter" label="Divisional" options={data?.divisionales ?? null} chosen={divisional} onChange={(value) => go({ divisional: value })} />
          <FilterSelect id="athlete-status-filter" label="Estado" value={estado} onChange={(value) => go({ estado: athleteStatusFilterSchema.catch(DEFAULT_STATUS).parse(value) })}>
            {STATUS_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </FilterSelect>
        </div>
{/* Always mounted, so that screen readers announce the text when it arrives. */}
        <p aria-live="polite" className={notice === '' ? 'sr-only' : 'text-sm text-muted'}>
          {notice}
        </p>
      </section>

      <section aria-label="Resultados" aria-busy={athletes.isFetching} className="space-y-3">
        {athletes.isError ? (
          <div className="space-y-3">
            <Alert tone="error">{listErrorMessage(ApiError.from(athletes.error))}</Alert>
            <div className="flex flex-wrap gap-2">
              <Button variant="outline" onClick={() => void athletes.refetch()}>
                Reintentar
              </Button>
              {activeFilters > 0 ? (
                <Button variant="outline" onClick={clearFilters}>
                  Limpiar filtros
                </Button>
              ) : null}
            </div>
          </div>
        ) : athletes.isPending || !data ? (
          <LoadingBlock label="Cargando deportistas…" />
        ) : data.contenido.length === 0 && data.totalElementos > 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>Esa página ya no existe.</p>
            <Button variant="outline" onClick={() => go({})}>
              Volver a la primera página
            </Button>
          </div>
        ) : data.contenido.length === 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>{filtering ? 'No encontramos deportistas con esos criterios.' : 'Todavía no hay deportistas registrados.'}</p>
            {filtering ? (
              <Button variant="outline" onClick={clearFilters}>
                Limpiar filtros
              </Button>
            ) : null}
          </div>
        ) : (
          <>
            <p role="status" className="text-sm text-muted">
              {data.totalElementos} {data.totalElementos === 1 ? 'deportista' : 'deportistas'}
            </p>
            <MissingStates data={data} />
            <div aria-hidden="true" className={`hidden gap-x-4 px-4 text-xs font-bold uppercase tracking-wide text-muted md:grid ${ROW_COLUMNS}`}>
              <span>Deportista</span>
              <span>Temporada</span>
              <span>Estados</span>
            </div>
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {data.contenido.map((athlete) => (
                <AthleteRow key={athlete.id} athlete={athlete} listSearch={params.toString()} season={temporada} hasSeason={data.temporadaId !== null} />
              ))}
            </ul>
            {totalPages > 1 ? (
              <Pagination
                page={page}
                totalPages={totalPages}
                total={data.totalElementos}
                onPrevious={() => go({ page: page - 1 })}
                onNext={() => go({ page: page + 1 })}
              />
            ) : null}
          </>
        )}
      </section>
    </div>
  );
}

/**
 * The list holds, in this component's memory, a search term that can be a name or a DNI, and what the query returned. Keyed by
 * identity, a session that now belongs to someone else starts from nothing (no term, no rows, a new query) instead of keeping
 * what the previous administrator typed; the session code also removes the previous identity's queries, which aborts any
 * response still in flight, so a late answer cannot populate the new screen.
 */
export function AdminDeportistasPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <AthleteList key={identity} />;
}
