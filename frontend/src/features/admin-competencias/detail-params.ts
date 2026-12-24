import { useCallback } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { readPage } from './list-params';
import { RESPONSES, type Response } from './schemas';

export const DETAIL_TABS = ['convocar', 'inscripciones', 'lista', 'historial'] as const;
export type DetailTab = (typeof DETAIL_TABS)[number];

export interface DetailView {
  /** `null`: whatever the state of the competition opens by default. */
  tab: DetailTab | null;
  response: Response | '';
  uncalled: boolean;
  /** Zero-based page of the open section. */
  page: number;
}

/** The open section, its filters and its page live in the address: reloading and going back keep them. Never personal data. */
export function useDetailParams() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const view: DetailView = {
    tab: DETAIL_TABS.find((tab) => tab === params.get('pestana')) ?? null,
    response: RESPONSES.find((response) => response === params.get('respuesta')) ?? '',
    uncalled: params.get('desconvocados') === 'si',
    page: readPage(params.get('pagina')),
  };
  /** Everything not given goes back to its default: a filter starts at the first page and a section starts clean. */
  const show = useCallback(
    (next: Partial<DetailView>) => {
      const query = new URLSearchParams();
      if (next.tab) query.set('pestana', next.tab);
      if (next.response) query.set('respuesta', next.response);
      if (next.uncalled) query.set('desconvocados', 'si');
      if (next.page) query.set('pagina', String(next.page + 1));
      // The list filters travel in the navigation state: replacing the address must not drop them.
      setParams(query, { replace: true, state: location.state as unknown });
    },
    [setParams, location.state],
  );
  return { view, show };
}
