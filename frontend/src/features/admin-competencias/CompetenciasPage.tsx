import { Link, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { formatDay, formatInstant } from './datetime';
import { useCompetitions } from './hooks';
import { STATE_LABELS, TYPE_LABELS } from './messages';
import { COMPETITION_STATES, competitionStateSchema } from './schemas';
import { PagedList, selectClass, StateBadge } from './ui';

export function CompetenciasPage() {
  const [params, setParams] = useSearchParams();
  const seasons = useAllSeasons(true);
  const temporadaId = seasons.data?.find((s) => s.id === params.get('temporada'))?.id ?? '';
  const estado = competitionStateSchema.safeParse(params.get('estado')).data ?? '';
  const requested = params.get('pagina') ?? '';
  const page = /^[1-9][0-9]{0,5}$/.test(requested) ? Number(requested) - 1 : 0;
  const competitions = useCompetitions({ temporadaId, estado, page });

  function go(next: { temporada?: string; estado?: string; page?: number }) {
    const query = new URLSearchParams();
    const season = next.temporada ?? temporadaId;
    const state = next.estado ?? estado;
    if (season) query.set('temporada', season);
    if (state) query.set('estado', state);
    if (next.page) query.set('pagina', String(next.page + 1));
    setParams(query);
  }

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Administración</p>
          <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">Competencias</h1>
          <p className="mt-2 text-muted">Creá competencias, convocá deportistas y seguí las confirmaciones.</p>
        </div>
        <Button asChild>
          <Link to="/admin/competencias/nueva">Nueva competencia</Link>
        </Button>
      </header>

      <section aria-label="Filtros" className="grid gap-4 sm:grid-cols-2 sm:max-w-xl">
        <div>
          <label htmlFor="competition-season" className="mb-1 block text-sm font-semibold">Temporada</label>
          <select id="competition-season" className={selectClass} value={temporadaId} onChange={(e) => go({ temporada: e.target.value, page: 0 })}>
            <option value="">Todas</option>
            {[...(seasons.data ?? [])].sort((a, b) => b.anio - a.anio).map((s) => <option key={s.id} value={s.id}>{s.anio}{s.activa ? ' (activa)' : ''}</option>)}
          </select>
        </div>
        <div>
          <label htmlFor="competition-state" className="mb-1 block text-sm font-semibold">Estado</label>
          <select id="competition-state" className={selectClass} value={estado} onChange={(e) => go({ estado: e.target.value, page: 0 })}>
            <option value="">Todos</option>
            {COMPETITION_STATES.map((s) => <option key={s} value={s}>{STATE_LABELS[s]}</option>)}
          </select>
        </div>
      </section>

      <section aria-label="Resultados">
        <PagedList query={competitions} page={page} onPage={(next) => go({ page: next })} label="Cargando competencias…"
          empty={temporadaId || estado ? 'No hay competencias con esos filtros.' : 'Todavía no hay competencias.'}>
          {(items) => (
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {items.map((c) => (
                <li key={c.id} className="grid gap-2 px-4 py-4 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
                  <div className="min-w-0 break-words">
                    <Link to={`/admin/competencias/${encodeURIComponent(c.id)}`} className="font-semibold underline-offset-4 hover:underline focus-visible:underline">{c.nombre}</Link>
                    <p className="text-sm text-muted">{formatDay(c.fecha)} · {c.lugar} · {TYPE_LABELS[c.tipo]} · Temporada {c.temporadaAnio}</p>
                    <p className="text-sm text-muted">Confirmar hasta: {formatInstant(c.fechaLimiteConfirmacion)} (hora de Argentina)</p>
                  </div>
                  <div className="md:justify-self-end"><StateBadge state={c.estado} /></div>
                </li>
              ))}
            </ul>
          )}
        </PagedList>
      </section>
    </div>
  );
}
