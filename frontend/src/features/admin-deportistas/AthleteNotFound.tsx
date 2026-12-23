import { Link, useLocation } from 'react-router-dom';
import { reviewQueueLink } from '@/features/admin-documentos-pendientes/review-queue';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { procedureLink } from '@/features/admin-empadronamiento/navigation';
import { listQuery, readListFilters } from './list-params';
import { NOT_FOUND_TEXT, NOT_FOUND_TITLE } from './messages';

/**
 * Where «Volver al listado» goes: the list the administrator came from, with its filters and page. The list passes them in
 * the navigation state and only those validated values (never a search term, a name or a DNI); anything else is dropped.
 */
export function backToListPath(state: unknown): string {
  const raw = (state as { listSearch?: unknown } | null)?.listSearch;
  if (typeof raw !== 'string') return '/admin/deportistas';
  const text = listQuery(readListFilters(new URLSearchParams(raw))).toString();
  return text === '' ? '/admin/deportistas' : `/admin/deportistas?${text}`;
}

export function BackToListLink() {
  const location = useLocation();
  const procedure = procedureLink(location.state); // opened to solve a requirement: back to that procedure…
  const origin = procedure ?? reviewQueueLink(location.state); // …or from something to review: back to that list
  // The procedure keeps knowing where the administrator came from before it (a list to review, the sheet, the panel).
  const kept = procedure ? { ...forwardedListState(location.state), procedure: undefined } : undefined;
  return (
    <Link to={origin?.to ?? backToListPath(location.state)} state={kept} className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">
      {origin?.label ?? 'Volver al listado'}
    </Link>
  );
}

/** One screen for an athlete that does not exist, belongs to another school or has a malformed id: it never says which. */
export function AthleteNotFound() {
  return (
    <div className="max-w-2xl space-y-4">
      <BackToListLink />
      <section className="rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 className="text-xl font-bold">{NOT_FOUND_TITLE}</h1>
        <p className="mt-2 text-sm leading-relaxed text-muted">{NOT_FOUND_TEXT}</p>
      </section>
    </div>
  );
}
