import { ReadFailure } from '@/components/ui/read-failure';
import { Link, useLocation } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ENROLLMENT_READ_ONLY, UNAVAILABLE } from '@/features/modulos/messages';
import { ModulesChecking } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { SeasonSelect } from './SeasonSelect';
import { useSheetParams } from './sheet-params';
import { ENROLLMENT_STATES, ENROLLMENT_TONES, useAthleteSummary } from './summary-state';

/** «Empadronamiento y licencia»: the state of the chosen season and the way into its screen, where the steps and the licence are. */
export function EnrollmentPanel({ athleteId }: { athleteId: string }) {
  const { seasonId, setSeasonId } = useSheetParams();
  const summary = useAthleteSummary(athleteId, seasonId);
  const data = summary.data;
  // While another season loads, the previous one is not shown as if it were the chosen one.
  const current = summary.isPlaceholderData ? undefined : data;
  const location = useLocation();
  const modules = useModules();
  const readOnly = modules.stateOf('empadronamiento') === 'CONSULTA';
  const procedure = (temporadaId: string, label: string) => (
    <Button asChild variant="outline">
      <Link to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(temporadaId)}/empadronamiento`} state={forwardedListState(location.state, location.search)}>
        {label}
      </Link>
    </Button>
  );
  if (!modules.offered('empadronamiento')) {
    return (
      <section aria-label="Empadronamiento y licencia" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
        <h2 className="text-base font-bold">Empadronamiento y licencia</h2>
        {modules.status === 'loading' ? <ModulesChecking /> : null}
        {modules.status === 'ready' ? <p className="text-sm text-muted">{UNAVAILABLE.empadronamiento}</p> : null}
      </section>
    );
  }
  return (
    <section aria-label="Empadronamiento y licencia" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-bold">Empadronamiento y licencia</h2>
        {data ? <SeasonSelect data={data} seasonId={seasonId} onChange={setSeasonId} /> : null}
      </div>
      {summary.isPending || summary.isPlaceholderData ? <LoadingBlock label="Cargando el empadronamiento…" /> : null}
      {summary.isError && !data ? (
        <ReadFailure error={summary.error} fallback="No pudimos cargar el empadronamiento." onRetry={() => void summary.refetch()} />
      ) : null}
      {current && current.temporadaId === null ? <p className="text-sm text-muted">No hay una temporada activa. Elegí una para ver su trámite.</p> : null}
      {current && current.temporadaId !== null && readOnly ? (
        <div className="space-y-3">
          <p className="text-sm text-muted">{ENROLLMENT_READ_ONLY}</p>
          {procedure(current.temporadaId, 'Ver el trámite registrado')}
        </div>
      ) : null}
      {current && current.temporadaId !== null && !readOnly && current.empadronamiento ? (
        <div className="space-y-3">
          <Status tone={ENROLLMENT_TONES[current.empadronamiento] ?? 'neutral'}>{ENROLLMENT_STATES[current.empadronamiento] ?? current.empadronamiento}</Status>
          <p className="text-sm text-muted">Los pasos, los requisitos y la licencia se gestionan en la pantalla del trámite.</p>
          {procedure(current.temporadaId, 'Ver empadronamiento')}
        </div>
      ) : null}
    </section>
  );
}
