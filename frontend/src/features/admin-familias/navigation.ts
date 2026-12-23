import { useLocation } from 'react-router-dom';
import { familyStatusFilterSchema, type FamilyStatusFilter } from './schemas';

const LIST = '/admin/familias';

export interface FamilyListFilters {
  estado: FamilyStatusFilter;
  /** From 0; the address counts from 1. */
  page: number;
}

/** Status and page live in the address; the search term never does (it can be a family surname). Anything unknown is ignored. */
export function readFamilyFilters(params: URLSearchParams): FamilyListFilters {
  const page = params.get('pagina');
  return {
    estado: familyStatusFilterSchema.safeParse(params.get('estado')).data ?? 'TODOS',
    page: page !== null && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
  };
}

export function familyListQuery({ estado, page }: FamilyListFilters): URLSearchParams {
  const query = new URLSearchParams();
  if (estado !== 'TODOS') query.set('estado', estado);
  if (page > 0) query.set('pagina', String(page + 1));
  return query;
}

/** What travels from the list to the family, its tutors and their forms: only the validated filters, never a name. */
export interface FamilyListState {
  listSearch?: string;
}

export function familyListState(state: unknown): FamilyListState {
  const raw = (state as { listSearch?: unknown } | null)?.listSearch;
  const text = typeof raw === 'string' ? familyListQuery(readFamilyFilters(new URLSearchParams(raw))).toString() : '';
  return text === '' ? {} : { listSearch: text };
}

export function familyListPath(state: unknown): string {
  const { listSearch } = familyListState(state);
  return listSearch === undefined ? LIST : `${LIST}?${listSearch}`;
}

/** The state every link and redirection inside a family forwards, so that «Volver al listado» lands where the administrator was. */
export const useFamilyListState = (): FamilyListState => familyListState(useLocation().state);
