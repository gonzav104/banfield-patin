import type { ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FilterSelect } from '@/components/ui/filter-panel';
import { Tabs } from '@/components/ui/tabs';
import { TYPE_LABELS } from '@/features/admin-competencias/messages';
import { typeSchema, type CompetitionType } from '@/features/admin-competencias/schemas';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import { useSession } from '@/features/auth/session';
import { useModules } from '@/features/modulos/modules';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, isAccessDenied } from '@/lib/api-error';
import { useTemplateBusy, useTemplates } from './hooks';
import { TEMPLATES_TITLE } from './location';
import { DISABLED_TEXT, readErrorMessage } from './messages';
import { TemplatePanel } from './TemplatePanel';

/** National first: the only type that can be uploaded for now. */
const TYPES: readonly CompetitionType[] = ['NACIONAL', 'APM'];

function Failure({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <div className="space-y-3">
      <Alert tone="error">{readErrorMessage(ApiError.from(error))}</Alert>
      <Button variant="outline" onClick={onRetry}>Reintentar</Button>
    </div>
  );
}

function SeasonTemplates({ season, type, onType }: { season: Season; type: CompetitionType; onType: (type: CompetitionType) => void }) {
  const templates = useTemplates(season.id);
  const busy = useTemplateBusy();
  const error = templates.error ? ApiError.from(templates.error) : null;
  if (error?.code === 'PLANTILLAS_DESHABILITADAS') return <Alert>{DISABLED_TEXT}</Alert>;
  if (error && (!templates.data || isAccessDenied(error))) return <Failure error={error} onRetry={() => void templates.refetch()} />;
  if (!templates.data) return <LoadingBlock label="Cargando plantillas…" />;
  const panel = (tipo: CompetitionType): ReactNode => {
    const found = templates.data.find((t) => t.tipo === tipo);
    return found ? <TemplatePanel seasonId={season.id} year={season.anio} templates={found} outdated={error !== null} /> : null;
  };
  return (
    <div className="space-y-4">
      {error ? (
        <div className="space-y-3">
          <Alert tone="warning" icon="triangle-alert">No pudimos actualizar las plantillas. Lo que ves puede no ser lo último: actualizá antes de hacer cambios.</Alert>
          <Button variant="outline" onClick={() => void templates.refetch()}>Actualizar</Button>
        </div>
      ) : null}
      <Tabs label="Tipo de competencia" value={type} disabled={busy} onValueChange={(id) => onType(id as CompetitionType)}
        items={TYPES.map((tipo) => ({ id: tipo, label: TYPE_LABELS[tipo]!, content: tipo === type ? <div key={tipo}>{panel(tipo)}</div> : null }))} />
    </div>
  );
}

/** On a phone there is no path above the page. It leads to «Competencias» only when that section exists for this account. */
function BackLink() {
  const modules = useModules();
  if (modules.status !== 'ready') return null;
  const competitions = modules.offered('competencias');
  return (
    <Link to={competitions ? '/admin/competencias' : '/admin'} className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline md:hidden">
      {competitions ? 'Volver a competencias' : 'Volver al inicio'}
    </Link>
  );
}

function TemplatesScreen() {
  const [params, setParams] = useSearchParams();
  const seasons = useAllSeasons(true);
  const busy = useTemplateBusy();
  const type = typeSchema.safeParse(params.get('tipo')).data ?? 'NACIONAL';
  const sorted = [...(seasons.data ?? [])].sort((a, b) => b.anio - a.anio);
  // A season of the address that does not exist is ignored: the active one, or the newest.
  const season = sorted.find((s) => s.id === params.get('temporada')) ?? sorted.find((s) => s.activa) ?? sorted[0];
  const go = (temporada: string, tipo: CompetitionType) => setParams({ temporada, tipo });
  return (
    <div className="max-w-7xl space-y-3">
      <header className="flex flex-col gap-4 md:flex-row md:items-end md:justify-between">
        <div className="min-w-0">
          {/* From the tablet on, the path above the page already leads back. */}
          <BackLink />
          <h1 tabIndex={-1} className="text-3xl font-extrabold tracking-tight">{TEMPLATES_TITLE}</h1>
          <p className="mt-1 text-muted">Los Excel oficiales con los que se arman las listas.</p>
        </div>
        {season ? (
          <div className="shrink-0 md:w-48">
            <FilterSelect id="template-season" label="Temporada" value={season.id} disabled={busy} onChange={(value) => go(value, type)}>
              {sorted.map((s) => <option key={s.id} value={s.id}>{s.anio}{s.activa ? ' (activa)' : ''}</option>)}
            </FilterSelect>
          </div>
        ) : null}
      </header>
      {seasons.isError && !seasons.data ? <Failure error={seasons.error} onRetry={() => void seasons.refetch()} />
        : seasons.isPending ? <LoadingBlock label="Cargando temporadas…" />
          : !season ? (
            <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
              Todavía no hay temporadas. <Link to="/admin/temporadas" className="font-semibold text-accent-fg underline underline-offset-4">Creá la primera</Link> para cargar su plantilla.
            </p>
          ) : <SeasonTemplates key={season.id} season={season} type={type} onType={(tipo) => go(season.id, tipo)} />}
    </div>
  );
}

/** Keyed by the identity, like the seasons: a session that now belongs to someone else starts from nothing. */
export function PlantillasPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? [session.user.id, session.user.rol, session.user.escuelaId].join('|') : '';
  return <TemplatesScreen key={identity} />;
}
