import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { Status, type StatusTone } from '@/components/ui/status';
import { FiltroFamilia } from '@/features/admin-solicitudes/FiltroFamilia';
import { commonErrorMessage } from '@/features/auth/messages';
import { identityOf, useSession } from '@/features/auth/session';
import { Pagination } from '@/features/familia/Pagination';
import { ApiError } from '@/lib/api-error';
import { PAGE_SIZE } from './api';
import { CreateInvitationForm } from './CreateInvitationForm';
import { formatDateTime, STATUS_LABEL } from './format';
import { useInvitations, useRevokeInvitation } from './hooks';
import { InvitationLink } from './InvitationLink';
import { revokeErrorMessage } from './messages';
import { invitationStatusSchema, type CreatedInvitation, type Invitation, type InvitationStatus } from './schemas';

const TONE: Record<InvitationStatus, StatusTone> = { PENDIENTE: 'info', USADA: 'ok', REVOCADA: 'error', EXPIRADA: 'warning' };

function InvitationRow({ invitation }: { invitation: Invitation }) {
  const revoke = useRevokeInvitation();
  const [confirming, setConfirming] = useState(false);

  return (
    <li className="space-y-3 px-4 py-4">
      <div className="grid gap-3 md:grid-cols-[minmax(0,1.1fr)_minmax(0,1.2fr)_13rem] md:items-center">
        <div className="min-w-0">
          <Link to={`/admin/familias/${encodeURIComponent(invitation.familia.id)}`} className="break-words font-semibold underline-offset-4 hover:underline">
            {invitation.familia.nombreReferencia}
          </Link>
          <p className="break-all text-sm text-muted">{invitation.emailSugerido ?? 'Sin correo sugerido'}</p>
        </div>
        <dl className="text-sm text-muted">
          <div className="flex gap-1">
            <dt className="shrink-0">Creada:</dt>
            <dd>{formatDateTime(invitation.creadoEn)}</dd>
          </div>
          <div className="flex gap-1">
            <dt className="shrink-0">{invitation.estado === 'PENDIENTE' ? 'Vence:' : invitation.estado === 'EXPIRADA' ? 'Venció:' : 'Vigencia hasta:'}</dt>
            <dd>{formatDateTime(invitation.expiraEn)}</dd>
          </div>
          {invitation.usadoEn ? (
            <div className="flex gap-1">
              <dt className="shrink-0">Usada:</dt>
              <dd>{formatDateTime(invitation.usadoEn)}</dd>
            </div>
          ) : null}
          {invitation.asociacionDePersona === 'ASOCIADA' ? (
            <div className="flex gap-1">
              <dt className="shrink-0">Persona:</dt>
              <dd>La cuenta quedó asociada a la persona invitada.</dd>
            </div>
          ) : null}
          {invitation.asociacionDePersona === 'NO_ASOCIADA' ? (
            <div className="flex gap-1 font-semibold text-amber-900">
              <dt className="shrink-0">Persona:</dt>
              <dd>La cuenta se registró, pero esa persona ya había sido reclamada por otra cuenta: quedó sin asociar. Revisalo en la familia.</dd>
            </div>
          ) : null}
          {invitation.revocadaEn ? (
            <div className="flex gap-1">
              <dt className="shrink-0">Revocada:</dt>
              <dd>{formatDateTime(invitation.revocadaEn)}</dd>
            </div>
          ) : null}
        </dl>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <Status tone={TONE[invitation.estado]}>{STATUS_LABEL[invitation.estado]}</Status>
          {invitation.estado === 'PENDIENTE' && !confirming ? (
            <Button
              variant="outline"
              className="min-h-10"
              aria-label={`Revocar invitación de ${invitation.familia.nombreReferencia}`}
              onClick={() => {
                revoke.reset();
                setConfirming(true);
              }}
            >
              Revocar
            </Button>
          ) : null}
        </div>
      </div>

      {confirming ? (
        <div role="group" aria-label="Confirmar revocación" className="space-y-3 rounded-lg border border-red-300 bg-red-50 p-4 text-sm">
          <p>
            ¿Revocar la invitación de <strong>{invitation.familia.nombreReferencia}</strong>? El enlace dejará de funcionar y
            no se puede deshacer.
          </p>
          <div className="flex flex-col gap-2 sm:flex-row">
            <Button
              variant="dark"
              disabled={revoke.isPending}
              onClick={() => revoke.mutate(invitation.id, { onSettled: () => setConfirming(false) })}
            >
              {revoke.isPending ? 'Revocando…' : 'Sí, revocar'}
            </Button>
            <Button variant="outline" disabled={revoke.isPending} onClick={() => setConfirming(false)}>
              Cancelar
            </Button>
          </div>
        </div>
      ) : null}
      {revoke.error ? <Alert tone="error">{revokeErrorMessage(revoke.error)}</Alert> : null}
    </li>
  );
}

const FILTERS: { value: InvitationStatus; label: string }[] = [
  { value: 'PENDIENTE', label: 'Pendientes' },
  { value: 'USADA', label: 'Usadas' },
  { value: 'REVOCADA', label: 'Revocadas' },
  { value: 'EXPIRADA', label: 'Vencidas' },
];

interface ListFilters {
  estado: InvitationStatus | '';
  familiaId: string | null;
  page: number;
}

/** The address carries the filters and the page (from 1), never a link: anything unknown in it is ignored. */
function readFilters(params: URLSearchParams): ListFilters {
  const page = params.get('pagina');
  return {
    estado: invitationStatusSchema.safeParse(params.get('estado')).data ?? '',
    familiaId: z.uuid().safeParse(params.get('familiaId')).data ?? null,
    page: page !== null && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
  };
}

/** Everything here, one-time links included, belongs to one account: another one starts from an empty screen. */
export function AdminInvitationsPage() {
  const session = useSession();
  const identity = identityOf(session.status === 'authenticated' ? session.user : null);
  return <Invitations key={identity} account={String(identity)} />;
}

function Invitations({ account }: { account: string }) {
  const [params, setParams] = useSearchParams();
  const { estado: status, familiaId, page } = readFilters(params);
  const [picking, setPicking] = useState(false);
  const [picked, setPicked] = useState<{ id: string; nombre: string } | null>(null);
  const [creating, setCreating] = useState(false);
  const [created, setCreated] = useState<CreatedInvitation | null>(null);
  const invitations = useInvitations({ status: status || undefined, familiaId: familiaId ?? undefined, page });

  const data = invitations.data;
  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / PAGE_SIZE)) : 1;
  const active = (status === '' ? 0 : 1) + (familiaId === null ? 0 : 1);
  // Opened by its address the picker's choice is unknown, but every row of a single family carries its name.
  const familyName = picked?.id === familiaId ? picked?.nombre : data?.contenido.find((row) => row.familia.id === familiaId)?.familia.nombreReferencia;

  function go(change: Partial<ListFilters>) {
    const next = { estado: status, familiaId, page: 0, ...change };
    const query = new URLSearchParams();
    if (next.estado) query.set('estado', next.estado);
    if (next.familiaId) query.set('familiaId', next.familiaId);
    if (next.page > 0) query.set('pagina', String(next.page + 1));
    setParams(query);
  }

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Familias</p>
          <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Invitaciones</h1>
          <p className="mt-2 text-muted">Las familias se registran solo con un enlace de invitación emitido por un administrador.</p>
        </div>
        {!creating && !created ? <Button onClick={() => setCreating(true)}>Nueva invitación</Button> : null}
      </header>

      {created ? (
        <InvitationLink
          created={created}
          onDone={() => {
            setCreated(null);
            setCreating(false);
          }}
        />
      ) : creating ? (
        <CreateInvitationForm
          onCancel={() => setCreating(false)}
          onCreated={(result) => {
            setCreated(result);
            setCreating(false);
            go({ page: 0 });
          }}
        />
      ) : null}

      <section aria-labelledby="list-title" className="space-y-3">
        <h2 id="list-title" className="text-lg font-bold">Listado</h2>
        <FilterPanel label="Filtros de invitaciones" active={active} columns="md:grid-cols-[minmax(0,16rem)_minmax(0,1fr)]">
          <FilterSelect id="status-filter" label="Estado" value={status} onChange={(value) => go({ estado: invitationStatusSchema.safeParse(value).data ?? '' })}>
            <option value="">Todas</option>
            {FILTERS.map((filter) => (
              <option key={filter.value} value={filter.value}>
                {filter.label}
              </option>
            ))}
          </FilterSelect>
          <div className="flex min-w-0 flex-wrap gap-2">
            <Button variant="outline" aria-expanded={picking} onClick={() => setPicking(!picking)}>
              Filtrar por familia
            </Button>
            {familiaId ? (
              <Button variant="outline" onClick={() => go({ familiaId: null })}>
                Ver todas las familias
              </Button>
            ) : null}
          </div>
        </FilterPanel>
        {familiaId ? <p className="break-words text-sm">{familyName ? `Familia: ${familyName}` : 'Invitaciones de una sola familia'}</p> : null}
        {picking ? (
          <FiltroFamilia
            cuenta={account}
            cerrar={() => setPicking(false)}
            elegir={(family) => {
              setPicked(family);
              setPicking(false);
              go({ familiaId: family.id });
            }}
          />
        ) : null}

        {invitations.isError && !data ? (
          <div className="space-y-3">
            <Alert tone="error">
              {commonErrorMessage(ApiError.from(invitations.error)) ??
                (ApiError.from(invitations.error).kind === 'forbidden'
                  ? 'No tenés permiso para ver las invitaciones.'
                  : 'No pudimos cargar las invitaciones.')}
            </Alert>
            <Button variant="outline" onClick={() => void invitations.refetch()}>
              Reintentar
            </Button>
          </div>
        ) : invitations.isPending ? (
          <p role="status" className="rounded-2xl border border-line bg-surface p-6 text-sm text-muted">
            Cargando invitaciones…
          </p>
        ) : data && data.contenido.length === 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>
              {data.totalElementos > 0
                ? 'Esa página ya no existe.'
                : familiaId
                  ? 'No hay invitaciones con esos filtros.'
                  : status
                    ? 'No hay invitaciones con ese estado.'
                    : 'Todavía no creaste invitaciones. Usá «Nueva invitación» para invitar a una familia.'}
            </p>
            {data.totalElementos > 0 ? (
              <Button variant="outline" onClick={() => go({ page: 0 })}>Volver a la primera página</Button>
            ) : active > 0 ? (
              <Button variant="outline" onClick={() => go({ estado: '', familiaId: null })}>Limpiar filtros</Button>
            ) : null}
          </div>
        ) : data ? (
          <>
            {invitations.isError ? (
              <Alert tone="warning">No pudimos actualizar el listado. Mostramos la última información disponible.</Alert>
            ) : null}
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface" aria-busy={invitations.isFetching}>
              {data.contenido.map((invitation) => (
                <InvitationRow key={invitation.id} invitation={invitation} />
              ))}
            </ul>
            <Pagination page={page} totalPages={totalPages} total={data.totalElementos} onPrevious={() => go({ page: page - 1 })} onNext={() => go({ page: page + 1 })} />
          </>
        ) : null}
      </section>
    </div>
  );
}
