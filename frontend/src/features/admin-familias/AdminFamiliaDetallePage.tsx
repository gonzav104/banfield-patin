import { TOUCH_TARGET } from '@/lib/touch';
import { ScreenHeading } from '@/app/screen-titles';
import { useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { FamilyAccountsSection } from '@/features/admin-cuentas/FamilyAccountsSection';
import { FamilyAthletesSection } from '@/features/admin-vinculos/FamilyAthletesSection';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { isSafeFamilyId } from './api';
import { useFamilyDetail } from './hooks';
import { detailErrorMessage, isNotFound } from './messages';
import { FamilyNameEditor } from './FamilyNameEditor';
import { BackToListLink, FamilyNotFound } from './FamilyNotFound';
import { useFamilyListState } from './navigation';
import { PersonFacts } from './PersonFacts';
import { FamilyStatusBadge } from './FamilyStatusBadge';
import { FamilyStatusControl } from './FamilyStatusControl';
import type { FamilyDetail, FamilyTutor } from './schemas';

function TutorItem({ tutor, familyId }: { tutor: FamilyTutor; familyId: string }) {
  const listState = useFamilyListState();
  return (
    <li className="space-y-3 px-4 py-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="min-w-0 break-words font-semibold">
          <Link
            to={`/admin/familias/${encodeURIComponent(familyId)}/tutores/${encodeURIComponent(tutor.id)}`}
            state={listState}
            className={`${TOUCH_TARGET} text-ink underline-offset-4 hover:underline focus-visible:underline`}
          >
            {tutor.nombre} {tutor.apellido}
          </Link>
        </p>
        {tutor.activo ? null : <Status tone="neutral">Inactivo</Status>}
      </div>
      <PersonFacts
        className="grid-cols-2 lg:grid-cols-4"
        facts={[
          { label: 'Parentesco', value: tutor.parentesco },
          { label: 'DNI', value: tutor.dniEnmascarado },
          { label: 'Teléfono', value: tutor.telefono },
          { label: 'Correo', value: tutor.email, long: true },
        ]}
      />
    </li>
  );
}

function Detail({ family, created, tutorCreated, reload }: { family: FamilyDetail; created: boolean; tutorCreated: boolean; reload: () => Promise<ApiError | null> }) {
  const listState = useFamilyListState();
  const [editing, setEditing] = useState(false);
  // What the status control did is told next to it, at the end of the sheet: at the top nobody would see it.
  const [statusNotice, setStatusNotice] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(
    created ? 'La familia se creó correctamente. Todavía no tiene tutores ni cuenta de acceso.' : tutorCreated ? 'Tutor agregado correctamente.' : null,
  );

  return (
    <div className="max-w-5xl space-y-8">
      <BackToListLink />
      <header className="space-y-3">
        <p className="text-sm font-semibold text-accent-fg">Familia</p>
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="min-w-0 break-words text-3xl font-extrabold tracking-tight">{family.nombreReferencia}</h1>
          <FamilyStatusBadge active={family.activa} />
        </div>
        {editing ? null : (
          <Button
            variant="outline"
            onClick={() => {
              setNotice(null);
              setStatusNotice(null);
              setEditing(true);
            }}
          >
            Editar nombre
          </Button>
        )}
      </header>

      {notice ? (
        <Alert tone="success" role="status">
          {notice}
        </Alert>
      ) : null}

      {editing ? (
        <FamilyNameEditor
          family={family}
          reload={reload}
          onClose={(message) => {
            setEditing(false);
            if (message) setNotice(message);
          }}
        />
      ) : null}

      <section aria-labelledby="tutors-title" className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 id="tutors-title" className="text-lg font-bold">
            Tutores
          </h2>
          {family.activa ? (
            <Button asChild variant="outline">
              <Link to={`/admin/familias/${encodeURIComponent(family.id)}/tutores/nuevo`} state={listState}>Agregar tutor</Link>
            </Button>
          ) : (
            <Button variant="outline" disabled>
              Agregar tutor
            </Button>
          )}
        </div>
        {family.activa ? null : <p className="text-sm text-muted">La familia está inactiva: reactivala para agregar tutores.</p>}
        {family.tutores.length === 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>Esta familia todavía no tiene tutores registrados.</p>
            <p>
              El acceso de las familias se gestiona con invitaciones. <Link to="/admin/invitaciones" className="font-semibold text-accent-fg underline underline-offset-4">Ir a Invitaciones</Link>
            </p>
          </div>
        ) : (
          <ul aria-label="Tutores" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {family.tutores.map((tutor) => (
              <TutorItem key={tutor.id} tutor={tutor} familyId={family.id} />
            ))}
          </ul>
        )}
      </section>

      <FamilyAthletesSection familyId={family.id} active={family.activa} />

      <FamilyAccountsSection familyId={family.id} />

      {statusNotice ? (
        <Alert tone="success" role="status">
          {statusNotice}
        </Alert>
      ) : null}
      <FamilyStatusControl
        family={family}
        disabled={editing}
        reload={reload}
        onNotice={(message) => {
          setNotice(null);
          setStatusNotice(message);
        }}
      />
    </div>
  );
}

export function AdminFamiliaDetallePage() {
  const { id } = useParams();
  const location = useLocation();
  const session = useSession();
  const valid = isSafeFamilyId(id);
  const family = useFamilyDetail(valid ? id : '', valid);
  const state = location.state as { created?: unknown; tutorCreated?: unknown } | null;
  const created = state?.created === true;
  const tutorCreated = state?.tutorCreated === true;
  // Whatever the screen keeps in memory (an edit draft, an open confirmation) belongs to ONE identity: another one starts clean.
  const identity = session.status === 'authenticated' ? session.user.id : '';

  if (!valid) return <FamilyNotFound />;
  if (family.isError) {
    const error = ApiError.from(family.error);
    if (isNotFound(error)) return <FamilyNotFound />;
    // A failed RELOAD must not take the screen (and an unsaved draft) away: whoever asked for it shows the error.
    if (!family.data) {
      return (
        <div className="max-w-3xl space-y-4">
          <BackToListLink />
          <ScreenHeading />
          <Alert tone="error">{detailErrorMessage(error)}</Alert>
          <Button variant="outline" onClick={() => void family.refetch()}>
            Reintentar
          </Button>
        </div>
      );
    }
  }
  if (!family.data) {
    return (
      <div className="max-w-3xl space-y-4">
        <BackToListLink />
        <ScreenHeading />
        <LoadingBlock label="Cargando la familia…" />
      </div>
    );
  }
  const reload = async (): Promise<ApiError | null> => {
    const result = await family.refetch();
    return result.isError ? ApiError.from(result.error) : null;
  };
  return <Detail key={identity} family={family.data} created={created} tutorCreated={tutorCreated} reload={reload} />;
}
