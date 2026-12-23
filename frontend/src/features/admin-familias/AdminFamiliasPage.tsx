import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { useSession } from '@/features/auth/session';
import { Pagination } from '@/features/familia/Pagination';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { useDebouncedValue } from '@/features/invitations/useDebouncedValue';
import { ApiError } from '@/lib/api-error';
import { FAMILY_PAGE_SIZE, SEARCH_MAX_LENGTH } from './api';
import { FamilyStatusBadge } from './FamilyStatusBadge';
import { useFamilyList } from './hooks';
import { listErrorMessage } from './messages';
import { familyListQuery, readFamilyFilters, type FamilyListFilters } from './navigation';
import { familyStatusFilterSchema, type FamilyAdminSummary, type FamilyStatusFilter } from './schemas';

const SEARCH_DELAY_MS = 300;

const STATUS_OPTIONS: { value: FamilyStatusFilter; label: string }[] = [
  { value: 'TODOS', label: 'Todas' },
  { value: 'ACTIVOS', label: 'Activas' },
  { value: 'INACTIVOS', label: 'Inactivas' },
];

const COLUMNS = 'md:grid-cols-[minmax(0,1.6fr)_7rem_7rem_7rem]';

function FamilyRow({ family, listSearch }: { family: FamilyAdminSummary; listSearch: string }) {
  return (
    <li className={`relative grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 gap-y-2 p-4 hover:bg-surface-2 md:items-center ${COLUMNS}`}>
      <p className="min-w-0 break-words font-semibold">
        {/* The link stretches over the row, keeping one link and one accessible name. */}
        <Link to={`/admin/familias/${encodeURIComponent(family.id)}`} state={{ listSearch }} className="text-ink underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline">
          {family.nombreReferencia}
        </Link>
      </p>
      <dl className="contents text-sm">
        <div className="order-1 flex gap-1.5 md:order-none">
          <dt className="text-muted md:sr-only">Tutores:</dt>
          <dd className="font-medium">{family.cantidadTutores}</dd>
        </div>
        <div className="order-1 flex gap-1.5 md:order-none">
          <dt className="text-muted md:sr-only">Deportistas activos:</dt>
          <dd className="font-medium">{family.cantidadDeportistasActivos}</dd>
        </div>
      </dl>
      <div className="justify-self-end md:justify-self-start">
        <FamilyStatusBadge active={family.activa} />
      </div>
    </li>
  );
}

function FamilyList() {
  const [params, setParams] = useSearchParams();
  const { estado, page } = readFamilyFilters(params);
  const [search, setSearch] = useState('');
  const busqueda = useDebouncedValue(search.trim(), SEARCH_DELAY_MS);

  const families = useFamilyList({ estado, busqueda, page });
  const data = families.data;
  const filtering = estado !== 'TODOS' || busqueda !== '';

  function go(next: Partial<FamilyListFilters>) {
    setParams(familyListQuery({ estado, page: 0, ...next }));
  }

  function clearFilters() {
    setSearch('');
    setParams(new URLSearchParams());
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / FAMILY_PAGE_SIZE)) : 1;

  return (
    <div className="max-w-5xl space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm font-semibold text-accent-fg">Administración</p>
          <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Familias</h1>
          <p className="mt-2 text-muted">Consultá las familias de la escuela y cuántos tutores y deportistas activos tiene cada una.</p>
        </div>
        <Button asChild>
          <Link to="/admin/familias/nueva">Nueva familia</Link>
        </Button>
      </header>

      <FilterPanel
        active={estado === 'TODOS' ? 0 : 1}
        columns="md:grid-cols-[14rem_auto] md:justify-start"
        search={
          <div>
            <label htmlFor="family-search" className="mb-1 block text-sm font-semibold">
              Buscar por nombre
            </label>
            <Input
              id="family-search"
              type="search"
              value={search}
              maxLength={SEARCH_MAX_LENGTH}
              autoComplete="off"
              spellCheck={false}
              onChange={(event) => {
                setSearch(event.target.value);
                if (page > 0) go({ page: 0 });
              }}
            />
          </div>
        }
      >
        <FilterSelect id="family-status-filter" label="Estado" value={estado} onChange={(value) => go({ estado: familyStatusFilterSchema.safeParse(value).data ?? 'TODOS' })}>
          {STATUS_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </FilterSelect>
      </FilterPanel>

      <section aria-label="Resultados" aria-busy={families.isFetching} className="space-y-3">
        {families.isError ? (
          <div className="space-y-3">
            <Alert tone="error">{listErrorMessage(ApiError.from(families.error))}</Alert>
            <Button variant="outline" onClick={() => void families.refetch()}>
              Reintentar
            </Button>
          </div>
        ) : families.isPending || !data ? (
          <LoadingBlock label="Cargando familias…" />
        ) : data.contenido.length === 0 && data.totalElementos > 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>Esa página ya no existe.</p>
            <Button variant="outline" onClick={() => go({ page: 0 })}>
              Volver a la primera página
            </Button>
          </div>
        ) : data.contenido.length === 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>{filtering ? 'No encontramos familias con esos criterios.' : 'Todavía no hay familias registradas.'}</p>
            {filtering ? (
              <Button variant="outline" onClick={clearFilters}>
                Limpiar filtros
              </Button>
            ) : null}
          </div>
        ) : (
          <>
            <p role="status" className="text-sm text-muted">
              {data.totalElementos} {data.totalElementos === 1 ? 'familia' : 'familias'}
            </p>
            <div aria-hidden="true" className={`hidden gap-x-4 px-4 text-xs font-bold uppercase tracking-wide text-muted md:grid ${COLUMNS}`}>
              <span>Familia</span><span>Tutores</span><span>Deportistas</span><span>Estado</span>
            </div>
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {data.contenido.map((family) => (
                <FamilyRow key={family.id} family={family} listSearch={params.toString()} />
              ))}
            </ul>
            {totalPages > 1 ? (
              <Pagination
                page={page}
                totalPages={totalPages}
                total={data.totalElementos}
                onPrevious={() => go({ page: page - 1 })}
                onNext={() => go({ page: page + 1 })}
              />
            ) : null}
          </>
        )}
      </section>
    </div>
  );
}

/**
 * The list holds, in this component's memory, a search term that can be a family surname, and what the query returned. Keyed by
 * identity, a session that now belongs to someone else starts from nothing (no term, no rows, a new query) instead of keeping what
 * the previous administrator typed. The session code also removes the previous identity's private queries; the HTTP client does not
 * forward an abort signal, so a response still in flight is not cancelled, but it settles on the removed query and never reaches the
 * new screen (the new mount creates its own query).
 */
export function AdminFamiliasPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <FamilyList key={identity} />;
}
