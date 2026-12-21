import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { sportsHistoryPath } from '@/features/admin-datos-deportivos/navigation';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ADMIN_DOCUMENTS_SECTION_ID } from './AthleteDocumentsView';
import { fetchAthleteSummary, type AthleteSummaryData } from './summary-api';

export const ADMIN_LINKS_SECTION_ID = 'vinculos-deportista';
export const ADMIN_APTO_SECTION_ID = 'apto-deportista';

const SPORTS_STATES: Record<string, string> = { ACTIVO: 'Activo', INACTIVO: 'Inactivo', SUSPENDIDO: 'Suspendido' };
const APTO_STATES: Record<string, string> = { FALTA: 'Falta', EN_REVISION: 'En revisión', OBSERVADO: 'Observado', CUMPLIDO: 'Aprobado', VENCIDO: 'Vencido' };
const ENROLLMENT_STATES: Record<string, string> = {
  SIN_TRAMITE: 'Sin trámite',
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  EMPADRONADO: 'Empadronado',
  OBSERVADO: 'Observado',
};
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

const LINK = 'text-sm font-semibold text-accent-fg underline';

function Blocks({ athleteId, data }: { athleteId: string; data: AthleteSummaryData }) {
  const season = data.temporadaId;
  const jumpTo = (id: string) => () => {
    const target = document.getElementById(id);
    target?.focus();
    target?.scrollIntoView?.({ block: 'start' });
  };
  const jump = (id: string, label: string) => (
    <button type="button" className={`${LINK} self-start`} onClick={jumpTo(id)}>
      {label}
    </button>
  );
  return (
    <>
      {season === null ? <p className="text-sm text-muted">No hay una temporada activa. Elegí una para ver sus estados.</p> : null}
      <ul className="grid gap-3 sm:grid-cols-2">
        <Card title="Familia" status={data.familiasActivas === 0 ? 'Sin familia vinculada' : `${data.familiasActivas} vinculada(s)`}>
          {jump(ADMIN_LINKS_SECTION_ID, 'Ver familias')}
        </Card>
        {season !== null ? (
          <Card
            title="Temporada"
            status={data.deportivo ? [SPORTS_STATES[data.deportivo.estado] ?? data.deportivo.estado, data.deportivo.categoria].filter(Boolean).join(' · ') : 'Sin datos deportivos'}
          >
            <Link className={LINK} to={sportsHistoryPath(athleteId)}>
              Ver datos deportivos
            </Link>
          </Card>
        ) : null}
        {data.documentacion ? (
          <Card title="Documentación" status={documentsText(data.documentacion)}>
            {jump(ADMIN_DOCUMENTS_SECTION_ID, 'Ver documentos')}
          </Card>
        ) : null}
        {data.apto ? (
          <Card title="Apto físico" status={APTO_STATES[data.apto] ?? data.apto}>
            {jump(ADMIN_APTO_SECTION_ID, 'Ver apto')}
          </Card>
        ) : null}
        {data.empadronamiento && season !== null ? (
          <Card title="Empadronamiento" status={ENROLLMENT_STATES[data.empadronamiento] ?? data.empadronamiento}>
            <Link className={LINK} to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(season)}/empadronamiento`}>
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
              <li key={p.competenciaId} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                <Link className={`${LINK} min-w-0 break-words`} to={`/admin/competencias/${encodeURIComponent(p.competenciaId)}`}>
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
export function AthleteSummary({ athleteId }: { athleteId: string }) {
  const [seasonId, setSeasonId] = useState<string | null>(null);
  const summary = useQuery({
    queryKey: ['admin', 'athlete-detail', athleteId, 'summary', seasonId],
    queryFn: () => fetchAthleteSummary(athleteId, seasonId),
    placeholderData: keepPreviousData,
    gcTime: 0,
  });
  return (
    <section aria-label="Resumen" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-bold">Resumen</h2>
        {summary.data && summary.data.temporadas.length > 0 ? (
          <label className="flex items-center gap-2 text-sm font-semibold">
            Temporada
            <select
              className="rounded-lg border border-line bg-surface px-3 py-2 font-normal"
              value={seasonId ?? summary.data.temporadaId ?? ''}
              onChange={(event) => setSeasonId(event.target.value || null)}
            >
              {summary.data.temporadaId === null && seasonId === null ? <option value="">Elegir</option> : null}
              {summary.data.temporadas.map((season) => (
                <option key={season.id} value={season.id}>
                  {season.anio}
                  {season.activa ? ' (actual)' : ''}
                </option>
              ))}
            </select>
          </label>
        ) : null}
      </div>
      {summary.data ? <Blocks athleteId={athleteId} data={summary.data} /> : null}
      {summary.isPending ? <LoadingBlock label="Cargando el resumen…" /> : null}
      {summary.isError && !summary.data ? (
        <div className="space-y-2">
          <Alert tone="error">No pudimos cargar el resumen.</Alert>
          <Button variant="outline" onClick={() => void summary.refetch()}>
            Reintentar
          </Button>
        </div>
      ) : null}
    </section>
  );
}
