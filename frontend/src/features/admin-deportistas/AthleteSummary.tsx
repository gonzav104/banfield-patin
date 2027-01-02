import { TOUCH_TARGET } from '@/lib/touch';
import { ReadFailure } from '@/components/ui/read-failure';
import { type ReactNode } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { forwardedListState, sportsHistoryPath } from '@/features/admin-datos-deportivos/navigation';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ADMIN_DOCUMENTS_SECTION_ID } from './AthleteDocumentsView';
import { SeasonSelect } from './SeasonSelect';
import { useSheetParams, type SheetTab } from './sheet-params';
import type { AthleteSummaryData } from './summary-api';
import { APTO_STATES, ENROLLMENT_STATES, useAthleteSummary } from './summary-state';

export const ADMIN_LINKS_SECTION_ID = 'vinculos-deportista';
export const ADMIN_APTO_SECTION_ID = 'apto-deportista';

const SPORTS_STATES: Record<string, string> = { ACTIVO: 'Activo', INACTIVO: 'Inactivo', SUSPENDIDO: 'Suspendido' };
const ANSWERS: Record<string, string> = { SIN_RESPONDER: 'Sin responder', PARTICIPA: 'Participa', NO_PARTICIPA: 'No participa' };

const day = (iso: string) => iso.split('-').reverse().join('/');

function documentsText(docs: NonNullable<AthleteSummaryData['documentacion']>): string {
  const parts = [`DNI: ${docs.cumplidos} de ${docs.total} aprobados`];
  if (docs.faltantes > 0) parts.push(`${docs.faltantes} sin cargar`);
  if (docs.enRevision > 0) parts.push(`${docs.enRevision} en revisión`);
  if (docs.observados > 0) parts.push(`${docs.observados} observados`);
  return parts.join(' · ');
}

function Card({ title, status, children }: { title: string; status: string; children: ReactNode }) {
  return (
    <li className="flex min-w-0 flex-col gap-2 rounded-xl border border-line p-4">
      <h3 className="text-sm font-bold">{title}</h3>
      <p className="break-words text-sm">{status}</p>
      {children}
    </li>
  );
}

const LINK_TEXT = 'text-sm font-semibold text-accent-fg underline';
const LINK = `${TOUCH_TARGET} ${LINK_TEXT}`;
/** A link in a list of rows keeps its own height: taken back with a margin, it would cover the link of the next row. */
const ROW_LINK = `inline-flex min-h-11 items-center ${LINK_TEXT}`;

function Blocks({ athleteId, data, onJump }: { athleteId: string; data: AthleteSummaryData; onJump?: (tab: SheetTab, sectionId: string) => void }) {
  const season = data.temporadaId;
  const location = useLocation();
  const state = forwardedListState(location.state, location.search); // comes back to this tab and season
  const jumpTo = (tab: SheetTab, id: string) => () => {
    if (onJump) return onJump(tab, id);
    const target = document.getElementById(id);
    target?.focus();
    target?.scrollIntoView?.({ block: 'start' });
  };
  const jump = (tab: SheetTab, id: string, label: string) => (
    <button type="button" className={`${LINK} self-start`} onClick={jumpTo(tab, id)}>
      {label}
    </button>
  );
  return (
    <>
      {season === null ? <p className="text-sm text-muted">No hay una temporada activa. Elegí una para ver sus estados.</p> : null}
      <ul className="grid gap-3 sm:grid-cols-2">
        <Card title="Familia" status={data.familiasActivas === 0 ? 'Sin familia vinculada' : data.familiasActivas === 1 ? '1 vinculada' : `${data.familiasActivas} vinculadas`}>
          {jump('familia', ADMIN_LINKS_SECTION_ID, 'Ver familias')}
        </Card>
        {season !== null ? (
          <Card
            title="Temporada"
            status={data.deportivo ? [SPORTS_STATES[data.deportivo.estado] ?? data.deportivo.estado, data.deportivo.categoria].filter(Boolean).join(' · ') : 'Sin datos deportivos'}
          >
            <Link className={LINK} to={sportsHistoryPath(athleteId)} state={state}>
              Ver datos deportivos
            </Link>
          </Card>
        ) : null}
        {data.documentacion ? (
          <Card title="Documentación" status={documentsText(data.documentacion)}>
            {jump('documentacion', ADMIN_DOCUMENTS_SECTION_ID, 'Ver documentos')}
          </Card>
        ) : null}
        {data.apto ? (
          <Card title="Apto físico" status={APTO_STATES[data.apto] ?? data.apto}>
            {jump('documentacion', ADMIN_APTO_SECTION_ID, 'Ver apto')}
          </Card>
        ) : null}
        {data.empadronamiento && season !== null ? (
          <Card title="Empadronamiento" status={ENROLLMENT_STATES[data.empadronamiento] ?? data.empadronamiento}>
            <Link className={LINK} to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(season)}/empadronamiento`} state={state}>
              Ver empadronamiento
            </Link>
          </Card>
        ) : null}
      </ul>
      {data.participaciones ? (
        <div className="space-y-2">
          <h3 className="text-sm font-bold">Participaciones en competencias</h3>
          {data.participaciones.length === 0 ? <p className="text-sm text-muted">Sin convocatorias en esta temporada.</p> : null}
          <ul className="divide-y divide-line">
            {data.participaciones.map((p) => (
              <li key={p.competenciaId} className="flex flex-wrap items-center justify-between gap-x-2 py-0.5 text-sm">
                <Link className={`${ROW_LINK} min-w-0 break-words`} to={`/admin/competencias/${encodeURIComponent(p.competenciaId)}`}>
                  {p.nombre}
                </Link>
                <span>
                  {day(p.fecha)} · {p.desconvocado ? 'Desconvocado' : (ANSWERS[p.respuesta] ?? p.respuesta)}
                  {p.estadoCompetencia === 'CANCELADA' ? ' · Cancelada' : ''}
                </span>
              </li>
            ))}
          </ul>
        </div>
      ) : null}
    </>
  );
}

/** RF-08: every block's state on one screen; the detail is one step away. Current season by default. */
export function AthleteSummary({ athleteId, onJump }: { athleteId: string; onJump?: (tab: SheetTab, sectionId: string) => void }) {
  const { seasonId, setSeasonId } = useSheetParams();
  const summary = useAthleteSummary(athleteId, seasonId);
  return (
    <section aria-label="Resumen" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-bold">Resumen</h2>
        {summary.data ? <SeasonSelect data={summary.data} seasonId={seasonId} onChange={setSeasonId} /> : null}
      </div>
      {summary.data && !summary.isPlaceholderData ? <Blocks athleteId={athleteId} data={summary.data} onJump={onJump} /> : null}
      {summary.isPending || summary.isPlaceholderData ? <LoadingBlock label="Cargando el resumen…" /> : null}
      {summary.isError && !summary.data ? (
        <ReadFailure error={summary.error} fallback="No pudimos cargar el resumen." onRetry={() => void summary.refetch()} />
      ) : null}
    </section>
  );
}
