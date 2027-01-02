import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { FilterSelect } from '@/components/ui/filter-panel';
import { Status, Tag } from '@/components/ui/status';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import { ENROLLMENT_TONES } from '@/features/admin-deportistas/summary-state';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { useDebouncedValue } from '@/features/invitations/useDebouncedValue';
import { ApiError, readLost } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { PANEL_PAGE_SIZE, PANEL_SEARCH_MAX_LENGTH } from './api';
import { usePanel } from './hooks';
import { LICENSE_SITUATION_LABELS, LICENSE_TYPE_LABELS, NO_SEASONS_TEXT, NO_SEASONS_TITLE, panelErrorMessage, STATE_LABELS } from './messages';
import { panelQuery, procedurePath, readPanelFilters, tariffsPath, transfersPath } from './navigation';
import { TRAMITE_STATES, type PanelRow, type TramiteFilter } from './schemas';

const SEARCH_DELAY_MS = 300;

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

function Row({ row, seasonId, panelSearch }: { row: PanelRow; seasonId: string; panelSearch: string }) {
  return (
    <li className="relative grid grid-cols-[minmax(0,1fr)_auto] items-start gap-x-4 gap-y-2 p-4 hover:bg-surface-2 md:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)_minmax(0,1fr)_10.5rem] md:items-center">
      <p className="min-w-0 break-words font-semibold">
        <Link
          to={procedurePath(row.deportistaId, seasonId)}
          state={{ panelSearch }}
          className="text-ink underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline"
        >
          {row.apellido}, {row.nombre}
        </Link>
      </p>
      <dl className="col-span-2 row-start-2 text-sm text-muted md:col-span-1 md:col-start-2 md:row-start-1">
        <div className="flex gap-1">
          <dt>DNI:</dt>
          <dd className="break-all">{row.dniEnmascarado || 'No informado'}</dd>
        </div>
        {/* A long category drops below its label instead of being cut letter by letter in what is left of the line (M1). */}
        <div className="flex flex-wrap gap-x-1">
          <dt>Categoría:</dt>
          <dd className="min-w-0 break-words">{row.categoria || 'Sin categoría'}</dd>
        </div>
      </dl>
      <div className="col-span-2 row-start-3 space-y-1 text-sm text-muted md:col-span-1 md:col-start-3 md:row-start-1">
        <p>{licenseText(row)}</p>
        {row.cambioDeLicenciaEnCurso ? <Tag>Cambio de licencia en curso</Tag> : null}
      </div>
      <div className="col-start-2 row-start-1 justify-self-end md:col-start-4 md:justify-self-start">
        <Status tone={ENROLLMENT_TONES[row.estadoTramite] ?? 'neutral'}>{STATE_LABELS[row.estadoTramite]}</Status>
      </div>
    </li>
  );
}

function Panel() {
  const writable = useModules().active('empadronamiento');
  const [params, setParams] = useSearchParams();
  const seasons = useAllSeasons(true);
  const { temporada, estado, page } = readPanelFilters(params);
  const season = seasons.data ? chooseSeason(seasons.data, temporada) : undefined;
  const panelSearch = panelQuery({ temporada, estado, page }).toString();
  const [search, setSearch] = useState('');
  const busqueda = useDebouncedValue(search.trim(), SEARCH_DELAY_MS);

  const panel = usePanel(season ? { seasonId: season.id, estado, busqueda, page } : null);
  const data = panel.data;
  const filtering = estado !== 'TODOS' || busqueda !== '';

  function go(next: { season?: string; estado?: TramiteFilter; page?: number }) {
    const nextSeason = next.season ?? season?.id;
    const byDefault = nextSeason === undefined || nextSeason === chooseSeason(seasons.data ?? [], null)?.id;
    setParams(panelQuery({ temporada: byDefault ? null : nextSeason, estado: next.estado ?? estado, page: next.page ?? 0 }));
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
          <p className="mt-2 text-muted">Seguí el trámite federativo de los deportistas con datos cargados en la temporada; quienes todavía no los tienen no aparecen acá. El DNI se muestra parcialmente.</p>
          {season ? (
            <div className="mt-4 flex flex-wrap gap-2">
              <Button asChild variant="outline">
                <Link to={tariffsPath(season.id)} state={{ panelSearch }}>{writable ? 'Configurar los aranceles de la temporada' : 'Ver los aranceles de la temporada'}</Link>
              </Button>
              <Button asChild variant="outline">
                <Link to={transfersPath(season.id)} state={{ panelSearch }}>Resumen económico y transferencias</Link>
              </Button>
            </div>
          ) : null}
        </div>
        {seasons.data && seasons.data.length > 0 ? (
          <div className="sm:w-40 sm:shrink-0">
            <FilterSelect id="panel-season" label="Temporada" value={season?.id ?? ''} onChange={(value) => go({ season: value, estado: 'TODOS', page: 0 })}>
              {[...seasons.data].sort((a, b) => b.anio - a.anio).map((s) => (
                <option key={s.id} value={s.id}>
                  {s.anio}
                  {s.activa ? ' (activa)' : ''}
                </option>
              ))}
            </FilterSelect>
          </div>
        ) : null}
      </header>

      {readLost(seasons) ? (
        <div className="space-y-3">
          <ReadFailure error={seasons.error} message={panelErrorMessage(ApiError.from(seasons.error))} onRetry={() => void seasons.refetch()} />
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
          <div className="space-y-4 rounded-2xl border border-line bg-surface p-4">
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
              className="md:max-w-md"
              onChange={(event) => {
                setSearch(event.target.value);
                if (page > 0) go({ page: 0 });
              }}
            />
          </section>
          <section aria-label="Estado del trámite" className="grid grid-cols-2 gap-2 sm:flex sm:flex-wrap">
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
          </div>

          <section aria-label="Resultados" aria-busy={panel.isFetching} className="space-y-3">
            {readLost(panel) ? (
              <div className="space-y-3">
                <ReadFailure error={panel.error} message={panelErrorMessage(ApiError.from(panel.error))} onRetry={() => void panel.refetch()} />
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
                    <Row key={row.deportistaId} row={row} seasonId={season.id} panelSearch={panelSearch} />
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
