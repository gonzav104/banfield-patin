import { Button } from '@/components/ui/button';

interface PaginationProps {
  page: number;
  totalPages: number;
  total: number;
  /** The page asked for is still on its way: neither button would act. */
  busy?: boolean;
  onPrevious: () => void;
  onNext: () => void;
}

/** While the page is on its way the button looks and reads as unavailable, without `disabled`, which would drop the focus. */
const BUSY = 'aria-disabled:cursor-default aria-disabled:opacity-50';

export function Pagination({ page, totalPages, total, busy = false, onPrevious, onNext }: PaginationProps) {
  return (
    <nav aria-label="Paginación" className="flex items-center justify-between gap-3 text-sm">
      <Button variant="outline" className={BUSY} disabled={page === 0} aria-disabled={busy || undefined} onClick={() => { if (!busy) onPrevious(); }}>
        Anterior
      </Button>
      <p className="text-center text-muted">
        Página {page + 1} de {totalPages} · {total} en total
      </p>
      <Button variant="outline" className={BUSY} disabled={page + 1 >= totalPages} aria-disabled={busy || undefined} onClick={() => { if (!busy) onNext(); }}>
        Siguiente
      </Button>
    </nav>
  );
}
