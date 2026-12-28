import { pendingOwnerFilterSchema, type PendingOwnerFilter } from './api';

/** The lists of things to review. A sheet opened from one of them goes back to it, with its filter and page. */
export type ReviewQueue = 'documentos' | 'aptos' | 'tutores';

const QUEUES: Record<ReviewQueue, { path: string; label: string }> = {
  documentos: { path: '/admin/documentos/pendientes', label: 'Volver a documentos pendientes' },
  aptos: { path: '/admin/aptos/pendientes', label: 'Volver a aptos pendientes' },
  tutores: { path: '/admin/tutores/por-verificar', label: 'Volver a tutores por verificar' },
};

export interface QueueFilters {
  titular: PendingOwnerFilter;
  /** From 0; the address counts from 1. */
  page: number;
}

/** Only the owner kind and the page live in the address. Anything unknown is the default. */
export function readQueueFilters(params: URLSearchParams): QueueFilters {
  const page = params.get('pagina');
  return {
    titular: pendingOwnerFilterSchema.safeParse(params.get('titular')).data ?? 'TODOS',
    page: page !== null && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
  };
}

export function queueQuery({ titular, page }: QueueFilters): URLSearchParams {
  const query = new URLSearchParams();
  if (titular !== 'TODOS') query.set('titular', titular);
  if (page > 0) query.set('pagina', String(page + 1));
  return query;
}

/** The tutors to verify filter by state instead of by owner; only those two words and the page travel. */
function tutorQueueQuery(params: URLSearchParams): string {
  const query = new URLSearchParams();
  const estado = params.get('estado');
  if (estado === 'DECLARADO' || estado === 'OBSERVADO') query.set('estado', estado);
  const { page } = readQueueFilters(params);
  if (page > 0) query.set('pagina', String(page + 1));
  return query.toString();
}

export interface ReviewQueueState {
  reviewQueue?: { name: ReviewQueue; search: string };
}

/** What travels in the navigation state: the name of the list and its validated filters, never a person. */
export function reviewQueueState(state: unknown): ReviewQueueState {
  const raw = (state as { reviewQueue?: { name?: unknown; search?: unknown } } | null)?.reviewQueue;
  if (raw?.name !== 'documentos' && raw?.name !== 'aptos' && raw?.name !== 'tutores') return {};
  const params = new URLSearchParams(typeof raw.search === 'string' ? raw.search : '');
  const search = raw.name === 'tutores' ? tutorQueueQuery(params) : queueQuery(readQueueFilters(params)).toString();
  return { reviewQueue: { name: raw.name, search } };
}

export function reviewQueueLink(state: unknown): { to: string; label: string } | null {
  const { reviewQueue } = reviewQueueState(state);
  if (!reviewQueue) return null;
  const { path, label } = QUEUES[reviewQueue.name];
  return { to: reviewQueue.search === '' ? path : `${path}?${reviewQueue.search}`, label };
}
