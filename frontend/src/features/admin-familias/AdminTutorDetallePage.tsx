import { ReadFailure } from '@/components/ui/read-failure';
import { ScreenHeading } from '@/app/screen-titles';
import { useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status, type StatusTone } from '@/components/ui/status';
import { useSession } from '@/features/auth/session';
import { AthleteDocumentsSection } from '@/features/admin-deportistas/AthleteDocumentsSection';
import { reviewQueueLink, reviewQueueState } from '@/features/admin-documentos-pendientes/review-queue';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, readLost } from '@/lib/api-error';
import { isSafeFamilyId, isSafeTutorId } from './api';
import { BackToListLink } from './FamilyNotFound';
import { useTutorDetail } from './hooks';
import { TutorStatusControl } from './TutorStatusControl';
import { isNotFound } from './messages';
import { useFamilyListState } from './navigation';
import { PersonFacts } from './PersonFacts';
import type { TutorDetail } from './schemas';
import { TUTOR_NOT_FOUND_TEXT, TUTOR_NOT_FOUND_TITLE, TUTOR_SAVED_NOTICE, tutorDetailErrorMessage } from './tutor-messages';

export function BackToFamily({ familyId }: { familyId: string | undefined }) {
  const listState = useFamilyListState();
  const queue = reviewQueueLink(useLocation().state); // opened from something to review: back to that list too
  if (!familyId) return <BackToListLink />;
  const className = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';
  return (
    <div className="flex flex-wrap gap-x-5">
      {queue ? <Link to={queue.to} className={className}>{queue.label}</Link> : null}
      <Link to={`/admin/familias/${encodeURIComponent(familyId)}`} state={listState} className={className}>
        Volver a la familia
      </Link>
    </div>
  );
}

export function TutorNotFound({ familyId }: { familyId: string | undefined }) {
  return (
    <div className="max-w-2xl space-y-4">
      <BackToFamily familyId={familyId} />
      <section className="rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 className="text-xl font-bold">{TUTOR_NOT_FOUND_TITLE}</h1>
        <p className="mt-2 text-sm leading-relaxed text-muted">{TUTOR_NOT_FOUND_TEXT}</p>
      </section>
    </div>
  );
}

const VERIFICATION: Record<string, { tone: StatusTone; text: string }> = {
  DECLARADO: { tone: 'info', text: 'Datos declarados, sin verificar' },
  VERIFICADO: { tone: 'ok', text: 'Identidad verificada' },
  OBSERVADO: { tone: 'warning', text: 'Datos observados' },
};

/**
 * Individual view. The only screen that shows the FULL DNI; the revision is validated but not shown (the edit screen captures its
 * own). The notice after a saved edit travels in the navigation state: a flag, never data.
 */
function Detail({ tutor, familyId, saved }: { tutor: TutorDetail; familyId: string; saved: boolean }) {
  const location = useLocation();
  const listState = useFamilyListState();
  const verification = VERIFICATION[tutor.verificacion ?? ''];
  const [statusNotice, setStatusNotice] = useState<string | null>(null);
  return (
    <div className="max-w-5xl space-y-6">
      <BackToFamily familyId={familyId} />
      {saved && !statusNotice ? (
        <Alert tone="success" role="status">
          {TUTOR_SAVED_NOTICE}
        </Alert>
      ) : null}
      <header className="space-y-2">
        <p className="text-sm font-semibold text-accent-fg">Tutor</p>
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="min-w-0 break-words text-3xl font-extrabold tracking-tight">
            {tutor.nombre} {tutor.apellido}
          </h1>
          {tutor.activo ? null : <Status tone="neutral">Inactivo</Status>}
          {verification ? <Status tone={verification.tone}>{verification.text}</Status> : null}
        </div>
        <p className="text-sm text-muted">Son datos personales: solo los ven los administradores.</p>
        <Button asChild variant="outline">
          <Link to={`/admin/familias/${encodeURIComponent(familyId)}/tutores/${encodeURIComponent(tutor.id)}/editar`} state={{ ...listState, ...reviewQueueState(location.state) }}>Editar tutor</Link>
        </Button>
      </header>
      {tutor.verificacion === 'OBSERVADO' && tutor.motivoObservacion ? (
        <Alert tone="warning">Motivo que ve la familia: {tutor.motivoObservacion}</Alert>
      ) : null}
      <section aria-label="Datos del tutor" className="rounded-2xl border border-line bg-surface p-5">
        <PersonFacts
          facts={[
            { label: 'Parentesco', value: tutor.parentesco },
            { label: 'DNI', value: tutor.dni },
            { label: 'Teléfono', value: tutor.telefono },
            { label: 'Correo', value: tutor.email, long: true },
          ]}
        />
      </section>
      <AthleteDocumentsSection athleteId={tutor.id} kind="tutor" />
      {/* Told next to the control that did it, at the end of the sheet. */}
      {statusNotice ? (
        <Alert tone="success" role="status">
          {statusNotice}
        </Alert>
      ) : null}
      <TutorStatusControl tutor={tutor} familyId={familyId} onNotice={setStatusNotice} />
    </div>
  );
}

function TutorScreen() {
  const { id, tutorId } = useParams();
  const location = useLocation();
  const validFamily = isSafeFamilyId(id);
  const validTutor = isSafeTutorId(tutorId);
  const tutor = useTutorDetail(validTutor ? tutorId : '', validFamily && validTutor);

  if (!validFamily || !validTutor) return <TutorNotFound familyId={validFamily ? id : undefined} />;
  if (readLost(tutor)) {
    const error = ApiError.from(tutor.error);
    if (isNotFound(error)) return <TutorNotFound familyId={id} />;
    return (
      <div className="max-w-3xl space-y-4">
        <BackToFamily familyId={id} />
        <ScreenHeading />
        <ReadFailure error={error} message={tutorDetailErrorMessage(error)} onRetry={() => void tutor.refetch()} />
      </div>
    );
  }
  if (!tutor.data) {
    return (
      <div className="max-w-3xl space-y-4">
        <BackToFamily familyId={id} />
        <ScreenHeading />
        <LoadingBlock label="Cargando el tutor…" />
      </div>
    );
  }
  // A tutor that exists but belongs to ANOTHER family is the same «not found» as one that does not exist: the URL never reveals it.
  if (tutor.data.familiaId !== id) return <TutorNotFound familyId={id} />;
  return <Detail tutor={tutor.data} familyId={id} saved={(location.state as { tutorUpdated?: unknown } | null)?.tutorUpdated === true} />;
}

/**
 * The FULL DNI is on screen here: it belongs to ONE identity. Keyed by identity, a session that now belongs to someone else
 * starts from nothing (a new query, no data of the previous administrator) instead of keeping what was already drawn.
 */
export function AdminTutorDetallePage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <TutorScreen key={identity} />;
}
