import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { Tag } from '@/components/ui/status';
import { documentTypeLabel, documentsListErrorMessage } from '@/features/admin-deportistas/messages';
import { uploadDate } from '@/features/admin-deportistas/AthleteDocumentsView';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { ApiError } from '@/lib/api-error';
import { fichaPath, listPendingDocuments, PENDING_PAGE_SIZE, type PendingDocument, type PendingOwnerFilter } from './api';
import { queueQuery, readQueueFilters } from './review-queue';

const DEFAULT_FILTER: PendingOwnerFilter = 'TODOS';
const FILTER_OPTIONS: { value: PendingOwnerFilter; label: string }[] = [
  { value: 'TODOS', label: 'Todos' },
  { value: 'DEPORTISTA', label: 'Deportistas' },
  { value: 'TUTOR', label: 'Tutores' },
];
const OWNER_LABEL = { DEPORTISTA: 'Deportista', TUTOR: 'Tutor' } as const;

function PendingRow({ document, search }: { document: PendingDocument; search: string }) {
  const path = fichaPath(document);
  const date = uploadDate(document.creadoEn);
  const type = documentTypeLabel(document.tipo);
  return (
    <li className="relative grid gap-x-4 gap-y-1 p-4 hover:bg-surface-2 md:grid-cols-2 md:items-center">
      <p className="min-w-0 break-words font-semibold">
        {path ? (
          <Link to={path} state={{ reviewQueue: { name: 'documentos', search } }} aria-label={`Revisar ${type} de ${document.titularNombre}`}
            className="text-ink underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline">
            {document.titularNombre}
          </Link>
        ) : document.titularNombre}
        <span className="ml-2 text-sm font-normal text-muted">{OWNER_LABEL[document.titularTipo]}</span>
      </p>
      <div className="min-w-0 space-y-1">
        <p className="break-words text-sm text-muted">
          <span className="font-semibold text-ink">{type}</span> · Cargado el {date ?? 'fecha no informada'}
        </p>
        {document.reemplazo ? <Tag>Reemplazo de un documento observado</Tag> : null}
      </div>
    </li>
  );
}

function PendingList() {
  const [params, setParams] = useSearchParams();
  const { titular, page } = readQueueFilters(params);
  const search = queueQuery({ titular, page }).toString();
  const pending = useQuery({
    queryKey: ['admin', 'pending-documents', { titular, page }],
    queryFn: () => listPendingDocuments({ titular, page }),
    placeholderData: keepPreviousData,
  });
  const data = pending.data;
  const filtering = titular !== DEFAULT_FILTER;

  function go(next: { titular?: PendingOwnerFilter; page?: number }) {
    setParams(queueQuery({ titular: next.titular ?? titular, page: next.page ?? 0 }));
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElementos / PENDING_PAGE_SIZE)) : 1;

  return (
    <div className="max-w-5xl space-y-6">
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración</p>
        <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">Documentos pendientes</h1>
        <p className="mt-2 text-muted">
          Documentos cargados que esperan revisión, del más antiguo al más reciente. La revisión y la descarga se hacen en la ficha de cada persona.
        </p>
      </header>

      <FilterPanel active={filtering ? 1 : 0} columns="md:grid-cols-[minmax(0,20rem)]">
        <FilterSelect id="pending-owner-filter" label="Titular" value={titular} onChange={(value) => go({ titular: value as PendingOwnerFilter })}>
          {FILTER_OPTIONS.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
        </FilterSelect>
      </FilterPanel>

      <section aria-label="Resultados" aria-busy={pending.isFetching} className="space-y-3">
        {pending.isError ? (
          <div className="space-y-3">
            <Alert tone="error">{documentsListErrorMessage(ApiError.from(pending.error))}</Alert>
            <Button variant="outline" onClick={() => void pending.refetch()}>Reintentar</Button>
          </div>
        ) : pending.isPending || !data ? (
          <LoadingBlock label="Cargando los documentos pendientes…" />
        ) : data.contenido.length === 0 && data.totalElementos > 0 ? (
          <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>Esa página ya no existe.</p>
            <Button variant="outline" onClick={() => go({ page: 0 })}>Volver a la primera página</Button>
          </div>
        ) : data.contenido.length === 0 ? (
          <div role="status" className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
            <p>{filtering ? 'No hay documentos pendientes para ese titular.' : 'No hay documentos pendientes de revisión.'}</p>
            {filtering ? <Button variant="outline" onClick={() => go({ titular: DEFAULT_FILTER })}>Ver todos</Button> : null}
          </div>
        ) : (
          <>
            <p role="status" className="text-sm text-muted">
              {data.totalElementos} {data.totalElementos === 1 ? 'documento pendiente' : 'documentos pendientes'}
            </p>
            <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {data.contenido.map((document) => <PendingRow key={document.id} document={document} search={search} />)}
            </ul>
            {totalPages > 1 ? (
              <Pagination page={page} totalPages={totalPages} total={data.totalElementos} onPrevious={() => go({ page: page - 1 })} onNext={() => go({ page: page + 1 })} />
            ) : null}
          </>
        )}
      </section>
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing, as every other administrative list does. */
export function AdminDocumentosPendientesPage() {
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <PendingList key={identity} />;
}
