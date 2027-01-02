import { useCallback, useState } from 'react';
import { Button } from '@/components/ui/button';
import { PedirCorreccion } from '@/features/correcciones-familia/PedirCorreccion';
import { goTo } from '@/features/documentos-checklist/DocumentChecklistView';
import { defaultSeason, APTO_SECTION_ID } from '@/features/apto-fisico/FamilyAptoSection';
import { useFamilySeasons } from '@/features/apto-fisico/hooks';
import { useUploadAvailability } from '@/features/familia/hooks';
import { formatDay } from '@/features/admin-licencias/format';
import { REQUIREMENT_LABELS } from '@/features/admin-empadronamiento/messages';
import { DOCUMENTS_SECTION_ID } from '@/features/familia/DocumentsSection';
import { ErrorBlock, LoadingBlock } from '@/features/familia/FamilyStates';
import type { FamilyIdentity } from '@/features/familia/identity';
import { leaving } from '@/features/admin-familias/useUnsavedChangesGuard';
import { SeasonSelect } from '@/features/familia/SeasonSelect';
import { StatusBadge } from '@/features/familia/StatusBadge';
import { useFamilyEnrollment } from './hooks';
import { FederationDocuments, goToFederationDocument, isFederationDocument, type UnfinishedUploads } from './FederationDocuments';
import { LicensesBlock } from './LicensesBlock';
import {
  CONFIRMED_ON, DONE_REQUIREMENTS, ENROLLMENT_SEASON_VIEW, NO_REQUIREMENTS, PENDING_REQUIREMENTS, PRESENTED_ON, PROCEDURE_LABELS, PROCEDURE_TEXTS, PROCEDURE_TONES, REQUIREMENTS_HELP, REQUIREMENTS_TITLE,
  REQUIREMENT_STATE_LABELS, REQUIREMENT_STATE_TONES, SECTION_INTRO, SECTION_LOADING, SECTION_TITLE, progressText, ASK_CORRECTION, GO_TO_APTO, GO_TO_CONTACT, GO_TO_DOCUMENTS, SEASON_LOCKED, UPLOAD_DOCUMENT, UPLOAD_NEW_DOCUMENT,
} from './messages';
import type { FamilyEnrollment, FamilyRequirement } from './schemas';

export const ENROLLMENT_SECTION_ID = 'empadronamiento-deportista';
const CONTACT_TITLE_ID = 'contact-title';

interface RequirementContext {
  athleteId: string;
  uploadOff: boolean;
  /** Without it nobody knows yet whether the WADA certificate applies: it is never asked for on a guess. */
  birthDateMissing: boolean;
}

/** A pending requirement the family can act on is one of those with an existing circuit; everything else is only informed. */
const ACTIONABLE = new Set(['FALTA', 'OBSERVADO', 'VENCIDO']);

function Actions({ requirement, athleteId, uploadOff, birthDateMissing }: { requirement: FamilyRequirement } & RequirementContext) {
  if (!ACTIONABLE.has(requirement.estado)) return null;
  if (isFederationDocument(requirement.codigo)) {
    if (uploadOff || (birthDateMissing && requirement.codigo === 'CERTIFICADO_WADA')) return null;
    const { codigo, estado } = requirement;
    return (
      <Button variant="outline" onClick={() => goToFederationDocument(codigo)}>
        {estado === 'FALTA' ? UPLOAD_DOCUMENT : UPLOAD_NEW_DOCUMENT}
        <span className="sr-only">: {REQUIREMENT_LABELS[codigo]}</span>
      </Button>
    );
  }
  if (uploadOff && (requirement.codigo === 'APTO_FISICO' || requirement.codigo.startsWith('DNI_'))) return null;
  switch (requirement.codigo) {
    case 'DNI_DEPORTISTA_FRENTE':
    case 'DNI_DEPORTISTA_DORSO':
      return (
        <Button variant="outline" onClick={() => goTo(DOCUMENTS_SECTION_ID)}>
          {GO_TO_DOCUMENTS}
        </Button>
      );
    case 'APTO_FISICO':
      return (
        <Button variant="outline" onClick={() => goTo(APTO_SECTION_ID)}>
          {GO_TO_APTO}
        </Button>
      );
    case 'DATOS_PERSONALES':
      return (
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" onClick={() => goTo(CONTACT_TITLE_ID)}>
            {GO_TO_CONTACT}
          </Button>
          <PedirCorreccion athleteId={athleteId} kind="identidad" label={ASK_CORRECTION} />
        </div>
      );
    default:
      return null;
  }
}

const isDone = (requirement: FamilyRequirement) => requirement.estado === 'CUMPLIDO' || requirement.estado === 'NO_APLICA';

function RequirementBadge({ requirement }: { requirement: FamilyRequirement }) {
  return (
    <StatusBadge tone={REQUIREMENT_STATE_TONES[requirement.estado]} srLabel="Estado: ">
      {REQUIREMENT_STATE_LABELS[requirement.estado]}
    </StatusBadge>
  );
}

/** What is missing comes first, with what the family can do about it; the rest is a compact list. */
function Requirements({ requirements, ...context }: { requirements: FamilyRequirement[] } & RequirementContext) {
  const pending = requirements.filter((r) => !isDone(r));
  const done = requirements.filter(isDone);
  const applicable = requirements.filter((r) => r.estado !== 'NO_APLICA').length;
  const met = applicable - pending.length;
  return (
    <div className="space-y-3">
      <h3 className="font-bold">{REQUIREMENTS_TITLE}</h3>
      {requirements.length === 0 ? (
        <p className="text-sm">{NO_REQUIREMENTS}</p>
      ) : (
        <>
          <div aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-surface-2">
            <div className="h-full rounded-full bg-accent" style={{ width: `${applicable === 0 ? 0 : (met / applicable) * 100}%` }} />
          </div>
          <p className="text-sm font-semibold">{progressText(met, applicable)}</p>
          {pending.length > 0 ? (
            <div className="space-y-2">
              <h4 id="family-requirements-pending" className="text-sm font-bold">{PENDING_REQUIREMENTS}</h4>
              <ul aria-labelledby="family-requirements-pending" className="divide-y divide-line rounded-xl border border-line">
                {pending.map((requirement) => (
                  <li key={requirement.codigo} className="space-y-2 px-4 py-3">
                    <div className="flex items-start justify-between gap-3">
                      <p className="min-w-0 break-words font-semibold">{REQUIREMENT_LABELS[requirement.codigo]}</p>
                      <RequirementBadge requirement={requirement} />
                    </div>
                    <Actions requirement={requirement} {...context} />
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
          {done.length > 0 ? (
            <div className="space-y-2">
              <h4 id="family-requirements-done" className="text-sm font-bold">{DONE_REQUIREMENTS}</h4>
              <ul aria-labelledby="family-requirements-done" className="text-sm">
                {done.map((requirement) => (
                  <li key={requirement.codigo} className="flex items-center justify-between gap-3 border-b border-line py-2 last:border-0">
                    <span className="min-w-0 break-words">{REQUIREMENT_LABELS[requirement.codigo]}</span>
                    <RequirementBadge requirement={requirement} />
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
          <p className="text-sm leading-relaxed text-muted">{REQUIREMENTS_HELP}</p>
        </>
      )}
    </div>
  );
}

function Detail({ data, identity, onUnfinished, ...context }: { data: FamilyEnrollment; identity: FamilyIdentity; onUnfinished: UnfinishedUploads } & RequirementContext) {
  const state = data.estado ?? 'SIN_INICIAR';
  return (
    <div className="space-y-5">
      <div className="space-y-2">
        <StatusBadge tone={PROCEDURE_TONES[state]} srLabel="Estado del trámite: ">
          {PROCEDURE_LABELS[state]}
        </StatusBadge>
        <p className="text-sm leading-relaxed">{PROCEDURE_TEXTS[state]}</p>
        {data.fechaPresentacion ? (
          <p className="text-sm text-muted">
            {PRESENTED_ON} {formatDay(data.fechaPresentacion)}
          </p>
        ) : null}
        {data.fechaConfirmacion ? (
          <p className="text-sm text-muted">
            {CONFIRMED_ON} {formatDay(data.fechaConfirmacion)}
          </p>
        ) : null}
      </div>
      <Requirements requirements={data.requisitos} {...context} />
      <FederationDocuments identity={identity} athleteId={context.athleteId} requirements={data.requisitos} birthDateMissing={context.birthDateMissing} onUnfinished={onUnfinished} />
      <LicensesBlock licenses={data.licencias} />
    </div>
  );
}

/**
 * «Empadronamiento federativo» in the family athlete sheet. It shows what the server derived for one season: the state of the club's
 * procedure, the federation checklist, and the license with its frozen amount and payment, all READ-ONLY. The only thing the family can
 * do here is to upload the two federation documents that season asks for (U9-BIS); every other action is a link to a circuit that
 * already exists (documents, apto, contact data and data correction). With the module
 * switched off the server answers `habilitado: false` and the section is simply not shown.
 */
export function FamilyEnrollmentSection({ identity, athleteId, birthDateMissing = false }: { identity: FamilyIdentity; athleteId: string; birthDateMissing?: boolean }) {
  const seasons = useFamilySeasons(identity, athleteId);
  const [chosen, setChosen] = useState<string | null>(null);
  // An upload in flight, or one whose result is unknown, belongs to the slots on screen: changing the season would lose its retry.
  const [unfinished, setUnfinished] = useState<readonly string[]>([]);
  const onUnfinished = useCallback<UnfinishedUploads>((tipo, active) => {
    setUnfinished((all) => (all.includes(tipo) === active ? all : active ? [...all, tipo] : all.filter((t) => t !== tipo)));
  }, []);
  const options = seasons.data ?? [];
  const seasonId = chosen && options.some((s) => s.id === chosen) ? chosen : defaultSeason(options);
  const enrollment = useFamilyEnrollment(identity, athleteId, seasonId);
  const uploadOff = useUploadAvailability(identity).data?.habilitada === false; // no button to an upload that cannot happen

  // Nothing to show: no seasons yet, or the module is off (the apto section already says the athlete has no seasons).
  if (seasons.isSuccess && options.length === 0) return null;
  if (enrollment.data && !enrollment.data.habilitado) return null;
  // The first load stays invisible: with the module off (the default) the section never flashes in and out. Changing the season keeps it on screen.
  if (chosen === null && (seasons.isPending || (seasonId !== null && enrollment.isPending))) return null;

  return (
    <section id={ENROLLMENT_SECTION_ID} tabIndex={-1} aria-labelledby="enrollment-title" className="space-y-4 rounded-2xl border border-line bg-surface p-5 outline-none">
      <div className="space-y-2">
        <h2 id="enrollment-title" className="text-lg font-bold">
          {SECTION_TITLE}
        </h2>
        <p className="text-sm leading-relaxed text-muted">{SECTION_INTRO}</p>
      </div>
      {seasons.isError ? <ErrorBlock error={seasons.error} onRetry={() => void seasons.refetch()} /> : null}
      <SeasonSelect options={options} value={seasonId} onChange={(id) => leaving(() => setChosen(id), ENROLLMENT_SEASON_VIEW)} lockedReason={unfinished.length > 0 ? SEASON_LOCKED : null} />
      {seasonId && enrollment.isPending ? <LoadingBlock label={SECTION_LOADING} /> : null}
      {seasonId && enrollment.isError ? <ErrorBlock error={enrollment.error} onRetry={() => void enrollment.refetch()} /> : null}
      {enrollment.data && seasonId ? <Detail key={seasonId} data={enrollment.data} identity={identity} athleteId={athleteId} uploadOff={uploadOff} birthDateMissing={birthDateMissing} onUnfinished={onUnfinished} /> : null}
    </section>
  );
}
