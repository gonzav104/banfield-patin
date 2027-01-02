import { ReadFailure } from '@/components/ui/read-failure';
import { ScreenHeading } from '@/app/screen-titles';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { Tabs } from '@/components/ui/tabs';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { SportsAccess } from '@/features/admin-datos-deportivos/SportsAccess';
import { leaving } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useSession } from '@/features/auth/session';
import { ResponsablesAccess } from '@/features/admin-responsables/ResponsablesAccess';
import { AthleteLinksAccess } from '@/features/admin-vinculos/AthleteLinksAccess';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { isSafeAthleteId } from './api';
import { AdminDocumentChecklist } from './AdminDocumentChecklist';
import { AthleteDocumentsSection } from './AthleteDocumentsSection';
import { EnrollmentPanel } from './EnrollmentPanel';
import { useSheetParams, type SheetTab } from './sheet-params';
import { APTO_STATES, APTO_TONES, dniState, ENROLLMENT_STATES, ENROLLMENT_TONES, useAthleteSummary } from './summary-state';
import { AdminAptoSection } from '@/features/apto-fisico/AdminAptoSection';
import { useModules } from '@/features/modulos/modules';
import { AthleteNotFound, BackToListLink } from './AthleteNotFound';
import { AthleteStatusBadge } from './AthleteStatusBadge';
import { AthleteStatusControl } from './AthleteStatusControl';
import { ADMIN_APTO_SECTION_ID, ADMIN_LINKS_SECTION_ID, AthleteSummary } from './AthleteSummary';
import { useAthleteDetail } from './hooks';
import { CREATED_NOTICE, detailErrorMessage, EDIT_SAVED_NOTICE, isNotFound, PRIVATE_DATA_NOTE } from './messages';
import type { AthleteDetail } from './schemas';

function Row({ label, children, breakAll = false }: { label: string; children: string | null | undefined; breakAll?: boolean }) {
  const value = children?.trim();
  return (
    <div className="flex min-w-0 flex-wrap gap-x-2">
      <dt className="font-semibold">{label}:</dt>
      <dd className={breakAll ? 'break-all' : 'break-words'}>{value || 'No informado'}</dd>
    </div>
  );
}

/** How long a section is held in place while what is above it is still loading. */
const SETTLE_MS = 4000;

/**
 * Scrolls to a section and keeps it there while the blocks above it finish loading and grow, which would otherwise push it
 * out of sight. The first wheel, touch, key or click hands the scroll back to the user.
 */
function keepAtStart(target: HTMLElement): (() => void) | undefined {
  const scroll = () => target.scrollIntoView?.({ block: 'start' });
  scroll();
  if (typeof ResizeObserver === 'undefined' || !target.parentElement) return undefined;
  const observer = new ResizeObserver(scroll);
  observer.observe(target.parentElement);
  const events = ['wheel', 'touchstart', 'keydown', 'pointerdown'] as const;
  const stop = () => {
    observer.disconnect();
    window.clearTimeout(timer);
    for (const name of events) window.removeEventListener(name, stop);
  };
  const timer = window.setTimeout(stop, SETTLE_MS);
  for (const name of events) window.addEventListener(name, stop, { passive: true });
  return stop;
}

/** «1998-04-09» -> «09/04/1998», without going through Date (no time zone can move the day). */
export function formatBirthDate(iso: string | null | undefined): string | null {
  const match = iso ? /^([0-9]{4})-([0-9]{2})-([0-9]{2})$/.exec(iso) : null;
  return match ? `${match[3]}/${match[2]}/${match[1]}` : (iso ?? null);
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section aria-label={title} className="rounded-2xl border border-line bg-surface p-5">
      <h2 className="mb-3 text-base font-bold">{title}</h2>
      <dl className="grid gap-3 text-sm sm:grid-cols-2">{children}</dl>
    </section>
  );
}

type Reloaded = { fresh: AthleteDetail; error?: undefined } | { error: ApiError; fresh?: undefined };

/** The states at a glance, from the same summary the tabs read. A disabled module sends nothing, so it shows nothing. */
function HeaderStates({ athleteId }: { athleteId: string }) {
  const { seasonId } = useSheetParams();
  const { data, isPlaceholderData } = useAthleteSummary(athleteId, seasonId);
  if (!data || isPlaceholderData) return null;
  const dni = data.documentacion ? dniState(data.documentacion) : null;
  return (
    <>
      {dni ? <Status tone={dni.tone}>{dni.label}</Status> : null}
      {data.apto ? <Status tone={APTO_TONES[data.apto] ?? 'neutral'}>Apto: {APTO_STATES[data.apto] ?? data.apto}</Status> : null}
      {data.empadronamiento ? (
        <Status tone={ENROLLMENT_TONES[data.empadronamiento] ?? 'neutral'}>Empadronamiento: {ENROLLMENT_STATES[data.empadronamiento] ?? data.empadronamiento}</Status>
      ) : null}
    </>
  );
}

/**
 * Individual view. The only screen (with the edit form) that shows the FULL DNI and CUIL; the revision is validated and used by the
 * edit form and the status control, never shown. The notices after a creation or a saved edit travel in the navigation state: a
 * flag, never data. A change of state shows its notice only after the backend confirmed it.
 */
function Detail({ athlete, notice: initialNotice, reload }: { athlete: AthleteDetail; notice: string | null; reload: () => Promise<Reloaded> }) {
  const [notice, setNotice] = useState<string | null>(initialNotice);
  const { tab, setTab } = useSheetParams();
  const enrollmentOffered = useModules().offered('empadronamiento');
  const location = useLocation();
  const pendingFocus = useRef<string | null>(null);

  // A «Ver …» link of the summary opens the tab and then lands on the section inside it.
  useEffect(() => {
    if (!pendingFocus.current) return;
    const target = document.getElementById(pendingFocus.current);
    pendingFocus.current = null;
    if (!target) return;
    target.focus();
    return keepAtStart(target);
  }, [tab]);
  const jump = (next: SheetTab, sectionId: string) => {
    pendingFocus.current = sectionId;
    setTab(next);
  };

  const items = [
    {
      id: 'resumen',
      label: 'Resumen',
      content: (
        <div className="space-y-4">
          <AthleteSummary athleteId={athlete.id} onJump={jump} />
          <Section title="Identificación">
            <Row label="DNI">{athlete.dni}</Row>
            <Row label="CUIL">{athlete.cuil}</Row>
            <Row label="Fecha de nacimiento">{formatBirthDate(athlete.fechaNacimiento)}</Row>
            <Row label="Nacionalidad">{athlete.nacionalidad}</Row>
          </Section>
          <Section title="Contacto">
            <Row label="Teléfono">{athlete.telefonoContacto}</Row>
            <Row label="Correo federativo" breakAll>
              {athlete.emailFederativo}
            </Row>
          </Section>
          <Section title="Domicilio">
            <Row label="Domicilio">{athlete.domicilio}</Row>
            <Row label="Otros datos del domicilio">{athlete.otrosDatosDomicilio}</Row>
            <Row label="Localidad">{athlete.localidad}</Row>
            <Row label="Partido">{athlete.partido}</Row>
            <Row label="Código postal">{athlete.codigoPostal}</Row>
          </Section>
        </div>
      ),
    },
    {
      id: 'documentacion',
      label: 'Documentación',
      content: (
        <div className="space-y-4">
          <AdminDocumentChecklist athleteId={athlete.id} />
          <AthleteDocumentsSection athleteId={athlete.id} />
          <div id={ADMIN_APTO_SECTION_ID} tabIndex={-1} className="outline-none">
            <AdminAptoSection athleteId={athlete.id} />
          </div>
        </div>
      ),
    },
    // Not offered: no tab, unless the address asks for it (then the panel explains) (M14).
    ...(enrollmentOffered || tab === 'empadronamiento'
      ? [{ id: 'empadronamiento', label: 'Empadronamiento y licencia', content: <EnrollmentPanel athleteId={athlete.id} /> }]
      : []),
    { id: 'deportivos', label: 'Datos deportivos', content: <SportsAccess athleteId={athlete.id} /> },
    {
      id: 'familia',
      label: 'Familia y responsables',
      content: (
        <div className="space-y-4">
          <div id={ADMIN_LINKS_SECTION_ID} tabIndex={-1} className="outline-none">
            <AthleteLinksAccess athleteId={athlete.id} />
          </div>
          <ResponsablesAccess athleteId={athlete.id} />
        </div>
      ),
    },
  ];

  return (
    <div className="max-w-5xl space-y-6">
      <BackToListLink />
      {notice ? (
        <Alert tone="success" role="status">
          {notice}
        </Alert>
      ) : null}
      <header className="flex flex-wrap items-start gap-4 rounded-2xl border border-line bg-surface p-5">
        <span aria-hidden="true" className="flex size-14 shrink-0 items-center justify-center rounded-full border border-accent-line bg-accent-soft text-lg font-extrabold uppercase text-accent-strong">
          {athlete.nombre.charAt(0)}
          {athlete.apellido.charAt(0)}
        </span>
        <div className="min-w-0 flex-1 basis-60 space-y-2">
          <p className="text-sm font-semibold text-accent-fg">Deportista</p>
          <h1 className="break-words text-3xl font-extrabold tracking-tight">
            {athlete.nombre} {athlete.apellido}
          </h1>
          <div className="flex flex-wrap gap-2">
            <AthleteStatusBadge active={athlete.activo} />
            <HeaderStates athleteId={athlete.id} />
          </div>
          <p className="text-sm text-muted">{PRIVATE_DATA_NOTE}</p>
        </div>
        <Button asChild variant="outline">
          <Link to={`/admin/deportistas/${encodeURIComponent(athlete.id)}/editar`} state={forwardedListState(location.state, location.search)}>
            Editar deportista
          </Link>
        </Button>
      </header>
      <Tabs label="Secciones de la ficha" items={items} value={tab} onValueChange={(id) => { if (id !== tab) leaving(() => setTab(id as SheetTab)); }} />
      {/* Outside the tabs: an operation in progress, or one that must be verified, survives changing tab. */}
      <AthleteStatusControl athlete={athlete} onNotice={setNotice} reload={reload} />
    </div>
  );
}

function AthleteScreen() {
  const { id } = useParams();
  const location = useLocation();
  const valid = isSafeAthleteId(id);
  const athlete = useAthleteDetail(valid ? id : '', valid);

  if (!valid) return <AthleteNotFound />;
  // A failed REFRESH (a verification asked by the administrator) must not take the data, and the operation in progress, off the screen.
  if (athlete.isError && !athlete.data) {
    const error = ApiError.from(athlete.error);
    if (isNotFound(error)) return <AthleteNotFound />;
    return (
      <div className="max-w-3xl space-y-4">
        <BackToListLink />
        <ScreenHeading />
        <ReadFailure error={error} message={detailErrorMessage(error)} onRetry={() => void athlete.refetch()} />
      </div>
    );
  }
  if (!athlete.data) {
    return (
      <div className="max-w-3xl space-y-4">
        <BackToListLink />
        <ScreenHeading />
        <LoadingBlock label="Cargando el deportista…" />
      </div>
    );
  }
  const state = location.state as { athleteCreated?: unknown; athleteUpdated?: unknown } | null;
  const notice = state?.athleteCreated === true ? CREATED_NOTICE : state?.athleteUpdated === true ? EDIT_SAVED_NOTICE : null;
  const reload = async (): Promise<Reloaded> => {
    const result = await athlete.refetch();
    if (result.isError || !result.data) return { error: ApiError.from(result.error) };
    return { fresh: result.data };
  };
  return <Detail key={athlete.data.id} athlete={athlete.data} notice={notice} reload={reload} />;
}

/**
 * The FULL DNI and CUIL are on screen here: they belong to ONE identity AND ONE resource. Keyed by identity and by id, a session
 * that now belongs to someone else, or a different athlete, starts from nothing (a new query, no data of the previous one)
 * instead of keeping what was already drawn.
 */
export function AdminDeportistaDetallePage() {
  const session = useSession();
  const { id } = useParams();
  const identity = session.status === 'authenticated' ? `${session.user.escuelaId ?? ''}:${session.user.id}` : '';
  return <AthleteScreen key={`${identity}:${id ?? ''}`} />;
}
