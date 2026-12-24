import { SITUATIONS, type Situation } from './schemas';

const PAGE = /^[1-9][0-9]{0,5}$/;

export interface CompetitionsView {
  situation: Situation;
  /** Zero-based; the address starts at 1. */
  page: number;
}

/** The open situation and its page live in the address: reloading and going back keep them. Anything unknown is the default. */
export function readView(params: URLSearchParams): CompetitionsView {
  const page = params.get('pagina');
  return {
    situation: SITUATIONS.find((situation) => situation.toLowerCase() === params.get('situacion')) ?? 'PENDIENTES',
    page: page !== null && PAGE.test(page) ? Number(page) - 1 : 0,
  };
}

export function viewQuery({ situation, page }: CompetitionsView): URLSearchParams {
  const query = new URLSearchParams();
  if (situation !== 'PENDIENTES') query.set('situacion', situation.toLowerCase());
  if (page > 0) query.set('pagina', String(page + 1));
  return query;
}
