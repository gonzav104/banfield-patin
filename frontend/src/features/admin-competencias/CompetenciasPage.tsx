import { WhenActive } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useEffect, useRef } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { Status, Tag } from '@/components/ui/status';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from '@/features/admin-plantillas/location';
import { cn } from '@/lib/utils';
import { formatDayParts, formatInstant } from './datetime';
import { useCompetitions } from './hooks';
import { listQuery, readListFilters, type ListFilters } from './list-params';
import { STATE_LABELS, TYPE_LABELS } from './messages';
import { COMPETITION_STATES, COMPETITION_TYPES, type ListedCompetition, type Totals } from './schemas';
import { deadlinePassed, PagedList, StateBadge } from './ui';

/** The totals of the consolidated view, in words: they say what is missing without opening the competition. */
function CallTotals({ totals, cancelled }: { totals: Totals; cancelled: boolean }) {
  if (totals.convocados === 0) return <p className="text-sm text-muted">Sin convocados.</p>;
  return (
    <p className="text-sm">
      <strong>{totals.convocados === 1 ? '1 convocado' : `${totals.convocados} convocados`}</strong>
      {`: ${totals.participa} ${totals.participa === 1 ? 'participa' : 'participan'}, ${totals.noParticipa} no ${totals.noParticipa === 1 ? 'participa' : 'participan'}${cancelled ? '' : `, ${totals.sinResponder} sin responder`}.`}
    </p>
  );
}

function CompetitionRow({ competition, listSearch }: { competition: ListedCompetition; listSearch: string }) {
  const { day, month, year } = formatDayParts(competition.fecha);
  return (
    <li className="relative flex gap-4 px-4 py-4 hover:bg-surface-2">
      <p className="flex w-16 shrink-0 flex-col items-center justify-center self-start rounded-xl border border-accent-line bg-accent-soft py-2 text-accent-strong">
        <span className="text-2xl font-extrabold leading-none tabular-nums">{day}</span>{' '}
        <span className="text-xs font-bold uppercase">{month}</span>{' '}
        <span className="text-xs tabular-nums">{year}</span>
      </p>
      <div className="grid min-w-0 flex-1 gap-2 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
        <div className="min-w-0 space-y-1 break-words">
          {/* The whole row opens the competition: the link stretches over it, keeping one link and one accessible name. */}
          <Link
            to={`/admin/competencias/${encodeURIComponent(competition.id)}`}
            state={{ listSearch }}
            className="font-semibold underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline"
          >
            {competition.nombre}
          </Link>
          <p className="text-sm">{competition.lugar}</p>
          <p className="text-sm text-muted">Confirmar hasta: {formatInstant(competition.fechaLimiteConfirmacion)} (hora de Argentina)</p>
          {competition.convocatoria ? <CallTotals totals={competition.convocatoria} cancelled={competition.estado === 'CANCELADA'} /> : null}
        </div>
        <div className="flex flex-wrap gap-2 md:justify-end">
          <Tag>{TYPE_LABELS[competition.tipo]}</Tag>
          <Tag>Temporada {competition.temporadaAnio}</Tag>
          {deadlinePassed(competition) ? <Status tone="warning">Límite vencido</Status> : null}
          <StateBadge state={competition.estado} />
        </div>
      </div>
    </li>
  );
}

export function CompetenciasPage() {
  const templatesAccess = useModules().offered('accesoPlantillas');
  const [params, setParams] = useSearchParams();
  const filters = readListFilters(params);
  const seasons = useAllSeasons(true);
  // A season of the address that no longer exists is ignored; until the seasons arrive it is taken as good.
  const known = seasons.isPending || seasons.isError || (seasons.data?.some((s) => s.id === filters.temporada) ?? false);
  const temporada = known ? filters.temporada : '';
  const { estado, tipo, page } = filters;
  const competitions = useCompetitions({ temporadaId: temporada, estado, tipo, page });
  const active = [temporada, estado, tipo].filter(Boolean).length;
  const results = useRef<HTMLElement>(null);
  const shownPage = useRef(page);

  useEffect(() => {
    if (shownPage.current === page) return;
    shownPage.current = page;
    results.current?.focus(); // after changing page, keyboard and screen-reader users land at the top of the list
  }, [page]);

  /** Any change of a filter goes back to the first page. */
  const go = (next: Partial<ListFilters>) => setParams(listQuery({ temporada, estado, tipo, page: 0, ...next }));

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Administración</p>
          <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">Competencias</h1>
          <p className="mt-2 text-muted">Creá competencias, convocá deportistas y seguí las confirmaciones.</p>
        </div>
        <div className="flex flex-wrap gap-2">
          {templatesAccess ? (
            <Button asChild variant="outline">
              <Link to={TEMPLATES_PATH}>{TEMPLATES_TITLE}</Link>
            </Button>
          ) : null}
          <WhenActive module="competencias">
            <Button asChild>
              <Link to="/admin/competencias/nueva">Nueva competencia</Link>
            </Button>
          </WhenActive>
        </div>
      </header>

      <FilterPanel active={active} columns="md:grid-cols-4">
        <FilterSelect id="competition-season" label="Temporada" value={temporada} onChange={(value) => go({ temporada: value })}>
          <option value="">Todas</option>
          {[...(seasons.data ?? [])].sort((a, b) => b.anio - a.anio).map((s) => <option key={s.id} value={s.id}>{s.anio}{s.activa ? ' (activa)' : ''}</option>)}
        </FilterSelect>
        <FilterSelect id="competition-state" label="Estado" value={estado} onChange={(value) => go({ estado: value as ListFilters['estado'] })}>
          <option value="">Todos</option>
          {COMPETITION_STATES.map((s) => <option key={s} value={s}>{STATE_LABELS[s]}</option>)}
        </FilterSelect>
        <FilterSelect id="competition-type" label="Tipo" value={tipo} onChange={(value) => go({ tipo: value as ListFilters['tipo'] })}>
          <option value="">Todos</option>
          {COMPETITION_TYPES.map((t) => <option key={t} value={t}>{TYPE_LABELS[t]}</option>)}
        </FilterSelect>
        {active > 0 ? <Button variant="outline" onClick={() => go({ temporada: '', estado: '', tipo: '' })}>Limpiar filtros</Button> : null}
      </FilterPanel>
      {seasons.isError && !seasons.data ? <ReadFailure error={seasons.error} message="No pudimos cargar las temporadas del filtro." fallback="No pudimos cargar las temporadas del filtro." onRetry={() => void seasons.refetch()} /> : null}

      <section ref={results} tabIndex={-1} aria-label="Resultados" aria-busy={competitions.isPlaceholderData || undefined} className={cn('outline-none', competitions.isPlaceholderData && 'opacity-60')}>
        <PagedList query={competitions} page={page} onPage={(next) => go({ page: next })} label="Cargando competencias…"
          empty={active > 0 ? 'No hay competencias con esos filtros.' : 'Todavía no hay competencias.'}>
          {(items) => (
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {items.map((c) => <CompetitionRow key={c.id} competition={c} listSearch={params.toString()} />)}
            </ul>
          )}
        </PagedList>
      </section>
    </div>
  );
}
