import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { useDebouncedValue } from '@/features/invitations/useDebouncedValue';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { PANEL_PAGE_SIZE, PANEL_SEARCH_MAX_LENGTH } from './api';
import { usePanel } from './hooks';
import { LICENSE_SITUATION_LABELS, LICENSE_TYPE_LABELS, NO_SEASONS_TEXT, NO_SEASONS_TITLE, panelErrorMessage, STATE_LABELS } from './messages';
import { StateBadge } from './StateBadge';
import { TRAMITE_STATES, tramiteFilterSchema, type PanelRow, type TramiteFilter } from './schemas';

const SEARCH_DELAY_MS = 300;

/** Season, state and page live in the address; the search term never does (it can be a name or a DNI). */
function readState(value: string | null): TramiteFilter {
  const parsed = tramiteFilterSchema.safeParse(value);
  return parsed.success ? parsed.data : 'TODOS';
}

/** The address counts pages from 1; anything that is not a positive integer means the first page. */
function readPage(value: string | null): number {
  return value !== null && /^[1-9][0-9]{0,5}$/.test(value) ? Number(value) - 1 : 0;
}

/** The season asked in the address if it exists, else the active one, else the newest. */
function chooseSeason(seasons: Season[], requested: string | null): Season | undefined {
  return seasons.find((s) => s.id === requested) ?? seasons.find((s) => s.activa) ?? [...seasons].sort((a, b) => b.anio - a.anio)[0];
}

function licenseText(row: PanelRow): string {
  if (row.licenciaTipo === null) return 'Sin licencia vigente';
  const type = LICENSE_TYPE_LABELS[row.licenciaTipo] ?? row.licenciaTipo;
  const situation = row.licenciaSituacion === null ? '' : ` ${LICENSE_SITUATION_LABELS[row.licenciaSituacion] ?? row.licenciaSituacion.toLowerCase()}`;
  return `${type}${situation}`;
}

function Row({ row, seasonId }: { row: PanelRow; seasonId: string }) {
  return (
    <li className="grid gap-3 px-4 py-4 md:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)_minmax(0,1fr)_auto] md:items-center">
      <p className="min-w-0 break-words font-semibold">
        <Link
          to={`/admin/deportistas/${encodeURIComponent(row.deportistaId)}/temporadas/${encodeURIComponent(seasonId)}/empadronamiento`}
          className="text-ink underline-offset-4 hover:underline focus-visible:underline"
        >
          {row.apellido}, {row.nombre}
        </Link>
      </p>
      <dl className="text-sm text-muted">
        <div className="flex gap-1">
          <dt>DNI:</dt>
          <dd className="break-all">{row.dniEnmascarado || 'No informado'}</dd>
        </div>
        <div className="flex gap-1">
          <dt>Categoría:</dt>
          <dd>{row.categoria || 'Sin categoría'}</dd>
        </div>
      </dl>
      <p className="text-sm text-muted">
        {licenseText(row)}
        {row.cambioDeLicenciaEnCurso ? <span className="block font-semibold text-ink">Cambio de licencia en curso</span> : null}
      </p>
      <div className="md:justify-self-end">
        <StateBadge state={row.estadoTramite} />
      </div>
    </li>
  );
}

function Panel() {
  const [params, setParams] = useSearchParams();
  const seasons = useAllSeasons(true);
  const season = seasons.data ? chooseSeason(seasons.data, params.get('temporada')) : undefined;
  const estado = readState(params.get('estado'));
  const page = readPage(params.get('pagina'));
  const [search, setSearch] = useState('');
  const busqueda = useDebouncedValue(search.trim(), SEARCH_DELAY_MS);

  const panel = usePanel(season ? { seasonId: season.id, estado, busqueda, page } : null);
  const data = panel.data;
  const filtering = estado !== 'TODOS' || busqueda !== '';

  function go(next: { season?: string; estado?: TramiteFilter; page?: number }) {
    const query = new URLSearchParams();
    const nextSeason = next.season ?? season?.id;
    const nextState = next.estado ?? estado;
    const nextPage = next.page ?? 0;
    if (nextSeason && nextSeason !== chooseSeason(seasons.data ?? [], null)?.id) query.set('temporada', nextSeason);
    if (nextState !== 'TODOS') query.set('estado', nextState);
    if (nextPage > 0) query.set('pagina', String(nextPage + 1));
    setParams(query);
  }

  function clearFilters() {
    setSearch('');
    go({ estado: 'TODOS', page: 0 });
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.deportistas.totalElementos / PANEL_PAGE_SIZE)) : 1;
  const total = data ? TRAMITE_STATES.reduce((sum, s) => sum + (data.conteos[s] ?? 0), 0) : 0;

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Administración</p>
          <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Empadronamiento</h1>
          <p className="mt-2 text-muted">Seguí el trámite federativo de los deportistas de la temporada. El DNI se muestra parcialmente.</p>
          {season ? (
            <p className="mt-2 text-sm">
              <Link to={`/admin/temporadas/${encodeURIComponent(season.id)}/aranceles`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
                Configurar los aranceles de la temporada
              </Link>
              {' · '}
              <Link to={`/admin/temporadas/${encodeURIComponent(season.id)}/transferencias`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
                Resumen económico y transferencias
              </Link>
            </p>
          ) : null}
        </div>
        {seasons.data && seasons.data.length > 0 ? (
          <div>
            <label htmlFor="panel-season" className="mb-1 block text-sm font-semibold">
              Temporada
            </label>
            <select
              id="panel-season"
              value={season?.id ?? ''}
              onChange={(event) => go({ season: event.target.value, estado: 'TODOS', page: 0 })}
              className="min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm sm:w-40"
            >
              {[...seasons.data].sort((a, b) => b.anio - a.anio).map((s) => (
                <option key={s.id} value={s.id}>
                  {s.anio}
                  {s.activa ? ' (activa)' : ''}
                </option>
              ))}
            </select>
          </div>
        ) : null}
      </header>

      {seasons.isError ? (
        <div className="space-y-3">
          <Alert tone="error">{panelErrorMessage(ApiError.from(seasons.error))}</Alert>
          <Button variant="outline" onClick={() => void seasons.refetch()}>
            Reintentar
          </Button>
        </div>
      ) : seasons.isPending ? (
        <LoadingBlock label="Cargando temporadas…" />
      ) : !season ? (
        <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
          <p className="font-semibold text-ink">{NO_SEASONS_TITLE}</p>
          <p>{NO_SEASONS_TEXT}</p>
          <Button asChild variant="outline">
            <Link to="/admin/temporadas">Ir a temporadas</Link>
          </Button>
        </div>
      ) : (
        <>
          <section aria-label="Estado del trámite" className="flex flex-wrap gap-2">
            <Button variant={estado === 'TODOS' ? 'primary' : 'outline'} aria-pressed={estado === 'TODOS'} onClick={() => go({ estado: 'TODOS', page: 0 })}>
              Todos{data ? ` (${total})` : ''}
            </Button>
            <Button variant={estado === 'SIN_TERMINAR' ? 'primary' : 'outline'} aria-pressed={estado === 'SIN_TERMINAR'} onClick={() => go({ estado: 'SIN_TERMINAR', page: 0 })}>
              Sin terminar{data ? ` (${total - (data.conteos.EMPADRONADO ?? 0)})` : ''}
            </Button>
            {TRAMITE_STATES.map((state) => (
              <Button
                key={state}
                variant={estado === state ? 'primary' : 'outline'}
                aria-pressed={estado === state}
                className={cn(data && (data.conteos[state] ?? 0) === 0 && estado !== state && 'text-muted')}
                onClick={() => go({ estado: state, page: 0 })}
              >
                {STATE_LABELS[state]}
                {data ? ` (${data.conteos[state] ?? 0})` : ''}
              </Button>
            ))}
          </section>

          <section aria-label="Búsqueda">
            <label htmlFor="panel-search" className="mb-1 block text-sm font-semibold">
              Buscar por nombre, apellido o DNI
            </label>
            <Input
              id="panel-search"
              type="search"
              value={search}
              maxLength={PANEL_SEARCH_MAX_LENGTH}
              autoComplete="off"
              spellCheck={false}
              className="sm:max-w-md"
              onChange={(event) => {
                setSearch(event.target.value);
                if (page > 0) go({ page: 0 });
              }}
            />
          </section>

          <section aria-label="Resultados" aria-busy={panel.isFetching} className="space-y-3">
            {panel.isError ? (
              <div className="space-y-3">
                <Alert tone="error">{panelErrorMessage(ApiError.from(panel.error))}</Alert>
                <Button variant="outline" onClick={() => void panel.refetch()}>
                  Reintentar
                </Button>
              </div>
            ) : panel.isPending || !data ? (
              <LoadingBlock label="Cargando deportistas…" />
            ) : data.deportistas.contenido.length === 0 && data.deportistas.totalElementos > 0 ? (
              <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
                <p>Esa página ya no existe.</p>
                <Button variant="outline" onClick={() => go({ page: 0 })}>
                  Volver a la primera página
                </Button>
              </div>
            ) : data.deportistas.contenido.length === 0 ? (
              <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
                <p>{filtering ? 'No encontramos deportistas con esos criterios.' : 'Esta temporada todavía no tiene deportistas activos cargados.'}</p>
                {filtering ? (
                  <Button variant="outline" onClick={clearFilters}>
                    Limpiar filtros
                  </Button>
                ) : null}
              </div>
            ) : (
              <>
                <p role="status" className="text-sm text-muted">
                  {data.deportistas.totalElementos} {data.deportistas.totalElementos === 1 ? 'deportista' : 'deportistas'}
                </p>
                <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
                  {data.deportistas.contenido.map((row) => (
                    <Row key={row.deportistaId} row={row} seasonId={season.id} />
                  ))}
                </ul>
                {totalPages > 1 ? (
                  <Pagination
                    page={page}
                    totalPages={totalPages}
                    total={data.deportistas.totalElementos}
                    onPrevious={() => go({ page: page - 1 })}
                    onNext={() => go({ page: page + 1 })}
                  />
                ) : null}
              </>
            )}
          </section>
        </>
      )}
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing (no term, no rows, a new query). */
export function EmpadronamientoPanelPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <Panel key={identity} />;
}
