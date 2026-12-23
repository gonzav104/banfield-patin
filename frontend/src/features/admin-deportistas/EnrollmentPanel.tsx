import { Link, useLocation } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { SeasonSelect } from './SeasonSelect';
import { useSheetParams } from './sheet-params';
import { ENROLLMENT_STATES, ENROLLMENT_TONES, useAthleteSummary } from './summary-state';

/** «Empadronamiento y licencia»: the state of the chosen season and the way into its screen, where the steps and the licence are. */
export function EnrollmentPanel({ athleteId }: { athleteId: string }) {
  const { seasonId, setSeasonId } = useSheetParams();
  const summary = useAthleteSummary(athleteId, seasonId);
  const data = summary.data;
  const location = useLocation();
  return (
    <section aria-label="Empadronamiento y licencia" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-bold">Empadronamiento y licencia</h2>
        {data ? <SeasonSelect data={data} seasonId={seasonId} onChange={setSeasonId} /> : null}
      </div>
      {summary.isPending ? <LoadingBlock label="Cargando el empadronamiento…" /> : null}
      {summary.isError && !data ? (
        <div className="space-y-2">
          <Alert tone="error">No pudimos cargar el empadronamiento.</Alert>
          <Button variant="outline" onClick={() => void summary.refetch()}>
            Reintentar
          </Button>
        </div>
      ) : null}
      {data && data.temporadaId === null ? <p className="text-sm text-muted">No hay una temporada activa. Elegí una para ver su trámite.</p> : null}
      {data && data.temporadaId !== null && !data.empadronamiento ? <p className="text-sm text-muted">El empadronamiento no está habilitado en este momento.</p> : null}
      {data && data.temporadaId !== null && data.empadronamiento ? (
        <div className="space-y-3">
          <Status tone={ENROLLMENT_TONES[data.empadronamiento] ?? 'neutral'}>{ENROLLMENT_STATES[data.empadronamiento] ?? data.empadronamiento}</Status>
          <p className="text-sm text-muted">Los pasos, los requisitos y la licencia se gestionan en la pantalla del trámite.</p>
          <Button asChild variant="outline">
            <Link to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(data.temporadaId)}/empadronamiento`} state={forwardedListState(location.state, location.search)}>
              Ver empadronamiento
            </Link>
          </Button>
        </div>
      ) : null}
    </section>
  );
}
