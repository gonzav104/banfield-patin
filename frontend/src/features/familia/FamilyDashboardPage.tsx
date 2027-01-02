import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { CompetitionsHomeCard } from '@/features/familia-competencias/CompetitionsHomeCard';
import { AthleteStates } from '@/features/familia-pendientes/AthleteStates';
import { FamilyPendingTasks, useFamilyPending } from '@/features/familia-pendientes/FamilyPendingTasks';
import { useModules } from '@/features/modulos/modules';
import { readLost } from '@/lib/api-error';
import { AthleteCard } from './AthleteCard';
import { useFamilyAccount } from './account';
import { ATHLETES_EXPANDED_SIZE, ATHLETES_PREVIEW_SIZE, isFamilyUnavailable } from './api';
import { UPLOAD_DISABLED_TEXT } from './DocumentsSection';
import { ErrorBlock, FamilyUnavailableNotice, LoadingBlock, NoAthletesNotice, NoFamilyNotice } from './FamilyStates';
import { useAthletes, useMyFamily } from './hooks';
import { identityKey, type FamilyIdentity } from './identity';

function FamilyCard({ identity }: { identity: FamilyIdentity }) {
  const family = useMyFamily(identity);
  if (family.isPending) return <LoadingBlock label="Cargando tu familia…" />;
  if (!family.data || readLost(family)) return <ErrorBlock error={family.error} onRetry={() => void family.refetch()} />;
  const { nombreReferencia, tutores } = family.data;

  return (
    <section aria-labelledby="family-title" className="rounded-2xl border border-line bg-surface p-5">
      <h2 id="family-title" className="text-lg font-bold">
        Tu familia
      </h2>
      {nombreReferencia ? <p className="mt-1 break-words text-base font-medium">{nombreReferencia}</p> : null}
      {tutores.length > 0 ? (
        <ul className="mt-4 space-y-2">
          {tutores.map((tutor) => (
            <li key={tutor.id} className="text-sm">
              <span className="break-words font-semibold">
                {tutor.nombre} {tutor.apellido}
              </span>
              {tutor.parentesco ? <span className="text-muted"> · {tutor.parentesco}</span> : null}
              <Link
                to={`/familia/tutores/${tutor.id}`}
                aria-label={`Documentos de ${tutor.nombre} ${tutor.apellido}`}
                className="ml-3 inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg hover:underline"
              >
                Documentos
              </Link>
            </li>
          ))}
        </ul>
      ) : (
        <p className="mt-3 text-sm text-muted">Todavía no hay adultos registrados.</p>
      )}
    </section>
  );
}

/** Entry to «Mis datos»: short, in plain words; the detail lives on its own screen. */
function MyDataCard({ readOnly }: { readOnly: boolean }) {
  return (
    <section aria-labelledby="my-data-title" className="rounded-2xl border border-line bg-surface p-5">
      <h2 id="my-data-title" className="text-lg font-bold">
        Mis datos
      </h2>
      <p className="mt-1 text-sm text-muted">{readOnly ? 'Consultá los datos que el club tiene tuyos.' : 'Revisá o completá tus datos de contacto para que el club pueda comunicarse con vos.'}</p>
      <Button asChild variant="outline" className="mt-3">
        <Link to="/familia/mis-datos">Ver mis datos</Link>
      </Button>
    </section>
  );
}

/** Entry to «Otros adultos»: adding an adult never gives access to athletes, and the card says so. */
function OtherAdultsCard({ readOnly }: { readOnly: boolean }) {
  return (
    <section aria-labelledby="other-adults-title" className="rounded-2xl border border-line bg-surface p-5">
      <h2 id="other-adults-title" className="text-lg font-bold">
        Otros adultos
      </h2>
      <p className="mt-1 text-sm text-muted">{readOnly ? 'Consultá los otros adultos de tu familia.' : 'Cargá los datos de otros adultos de tu familia, aunque no tengan una cuenta. Esto no les da acceso a los deportistas.'}</p>
      <Button asChild variant="outline" className="mt-3">
        <Link to="/familia/adultos">Ver otros adultos</Link>
      </Button>
    </section>
  );
}

function AthletesSummary({ identity }: { identity: FamilyIdentity }) {
  const [expanded, setExpanded] = useState(false);
  const athletes = useAthletes(identity, 0, expanded ? ATHLETES_EXPANDED_SIZE : ATHLETES_PREVIEW_SIZE);
  const states = useFamilyPending(identity).data?.estados;
  // A family is asked to upload only once uploading is known to be on; until then the states are information.
  const modules = useModules();
  const uploadEnabled = modules.active('cargaDocumentos');
  const uploadOff = modules.status === 'ready' && !uploadEnabled && !!states?.some((state) => state.estadoDni || state.apto);
  if (athletes.isPending) return <LoadingBlock label="Cargando deportistas…" />;
  if (!athletes.data || readLost(athletes)) return <ErrorBlock error={athletes.error} onRetry={() => (expanded ? setExpanded(false) : void athletes.refetch())} />;
  const { contenido, totalElementos } = athletes.data;
  if (totalElementos === 0) return <NoAthletesNotice />;

  return (
    <section aria-labelledby="athletes-title" className="space-y-3">
      <div className="flex items-baseline justify-between gap-3">
        <h2 id="athletes-title" className="text-lg font-bold">
          Deportistas
        </h2>
        <p className="text-sm text-muted">{totalElementos === 1 ? '1 vinculado' : `${totalElementos} vinculados`}</p>
      </div>
      {uploadOff ? <Alert tone="info">{UPLOAD_DISABLED_TEXT} Los estados de documentos son informativos.</Alert> : null}
      <ul className="space-y-3">
        {contenido.map((athlete) => (
          <AthleteCard key={athlete.id} athlete={athlete}>
            {modules.status === 'loading'
              ? null
              : states?.filter((state) => state.deportistaId === athlete.id).map((state) => <AthleteStates key={state.deportistaId} state={state} uploadEnabled={uploadEnabled} />)}
          </AthleteCard>
        ))}
      </ul>
      {totalElementos > ATHLETES_PREVIEW_SIZE ? (
        <Button variant="outline" block aria-expanded={expanded} disabled={athletes.isPlaceholderData} onClick={() => setExpanded((value) => !value)}>
          {expanded ? 'Mostrar menos' : totalElementos > ATHLETES_EXPANDED_SIZE ? `Mostrar ${ATHLETES_EXPANDED_SIZE} de ${totalElementos} acá` : `Mostrar todos acá (${totalElementos})`}
        </Button>
      ) : null}
      <Button asChild variant="outline" block>
        <Link to="/familia/deportistas">
          {totalElementos > contenido.length ? `Ver todos los deportistas (${totalElementos})` : 'Ver todos los deportistas'}
        </Link>
      </Button>
    </section>
  );
}

function FamilySections({ identity }: { identity: FamilyIdentity }) {
  // Same key as FamilyCard: one request, shared. A 404 here means the family itself is not available.
  const family = useMyFamily(identity);
  // Same query as the athlete list below: with nobody linked there is nothing to call «up to date».
  const athletes = useAthletes(identity, 0, ATHLETES_PREVIEW_SIZE);
  const modules = useModules();
  if (isFamilyUnavailable(family.error)) return <FamilyUnavailableNotice />;
  return (
    <>
      {/* Waits for the athlete list: with nobody linked, «todo al día» must not even flash. */}
      {athletes.isPending || athletes.data?.totalElementos === 0 ? null : <FamilyPendingTasks identity={identity} />}
      <AthletesSummary identity={identity} />
      {modules.active('competencias') ? <CompetitionsHomeCard identity={identity} /> : null}
      <div className="grid gap-4 sm:grid-cols-2">
      <FamilyCard identity={identity} />
      {modules.offered('perfil') ? <MyDataCard readOnly={!modules.active('perfil')} /> : null}
      {modules.offered('adultos') ? <OtherAdultsCard readOnly={!modules.active('adultos')} /> : null}
      {modules.offered('responsabilidades') ? (
        <section className="rounded-2xl border border-line bg-surface p-5">
          <h2 className="text-lg font-bold">Responsabilidades</h2>
          <p className="mt-1 text-sm text-muted">Solicitá y consultá responsabilidades familiares.</p>
          <Button asChild variant="outline" className="mt-3">
            <Link to="/familia/responsabilidades">Ver solicitudes de responsabilidad</Link>
          </Button>
        </section>
      ) : null}
      {modules.offered('correcciones') ? (
        <section aria-labelledby="correcciones-title" className="rounded-2xl border border-line bg-surface p-5">
          <h2 id="correcciones-title" className="text-lg font-bold">Correcciones de datos</h2>
          <p className="mt-1 text-sm text-muted">Seguí tus pedidos para corregir datos de un deportista.</p>
          <Button asChild variant="outline" className="mt-3">
            <Link to="/familia/correcciones">Ver solicitudes de corrección</Link>
          </Button>
        </section>
      ) : null}
      {modules.offered('solicitudes') ? (
        <section aria-labelledby="solicitudes-title" className="rounded-2xl border border-line bg-surface p-5">
          <h2 id="solicitudes-title" className="text-lg font-bold">Solicitudes de deportistas</h2>
          <p className="mt-1 text-sm text-muted">Consultá el estado de tus pedidos de incorporación.</p>
          <Button asChild variant="outline" className="mt-3">
            <Link to="/familia/solicitudes">Ver solicitudes de deportistas</Link>
          </Button>
        </section>
      ) : null}
      </div>
    </>
  );
}

/** Family dashboard (/familia): real family data and a short preview of the linked athletes. Read-only. */
export function FamilyDashboardPage() {
  const account = useFamilyAccount();
  if (!account) return null;

  return (
    <div className="space-y-6">
      <section>
        <p className="text-sm font-semibold text-accent-fg">Portal de familias</p>
        <h1 className="mt-1 break-words text-3xl font-extrabold tracking-tight">Hola, {account.user.nombre}</h1>
        <p className="mt-2 text-muted">Acá ves lo que falta hacer y el estado de tus deportistas.</p>
      </section>
      {/* key: another identity gets a fresh subtree, never the previous one's state */}
      {account.familyId ? <FamilySections key={identityKey(account.identity)} identity={account.identity} /> : <NoFamilyNotice />}
    </div>
  );
}
