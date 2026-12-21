import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { AUDIT_PAGE_SIZE, EMPTY_CRITERIA, fetchAuditEvents, fetchAuditFilters, type AuditCriteria } from './api';

/** The codes carry no accents. */
const ACCENTS: Record<string, string> = {
  auditoria: 'auditoría',
  categoria: 'categoría',
  correccion: 'corrección',
  federacion: 'federación',
  invitacion: 'invitación',
  presentacion: 'presentación',
  transicion: 'transición',
  version: 'versión',
  vinculo: 'vínculo',
};

/** «DOCUMENTO_DESCARGADO» -> «Documento descargado». */
function readable(value: string): string {
  const words = value.toLowerCase().split('_').map((word) => ACCENTS[word] ?? word).join(' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

const when = new Intl.DateTimeFormat('es-AR', { dateStyle: 'short', timeStyle: 'medium', timeZone: 'America/Argentina/Buenos_Aires' });

const FIELD = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm';

export function AuditoriaPage() {
  const [draft, setDraft] = useState<AuditCriteria>(EMPTY_CRITERIA);
  const [criteria, setCriteria] = useState<AuditCriteria>(EMPTY_CRITERIA);
  const [page, setPage] = useState(0);
  const [anchor, setAnchor] = useState<number | null>(null);
  const filters = useQuery({ queryKey: ['admin', 'audit', 'filters'], queryFn: fetchAuditFilters });
  // Every request is itself audited: no automatic refetch on focus.
  const events = useQuery({
    queryKey: ['admin', 'audit', criteria, page, anchor],
    queryFn: () => fetchAuditEvents(criteria, page, anchor),
    placeholderData: keepPreviousData,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
  const data = events.data;
  const invalidRange = draft.desde !== '' && draft.hasta !== '' && draft.desde > draft.hasta;

  const set = (key: keyof AuditCriteria) => (event: { target: { value: string } }) => setDraft((current) => ({ ...current, [key]: event.target.value }));
  const apply = (event: FormEvent) => {
    event.preventDefault();
    if (invalidRange) return;
    setPage(0);
    setAnchor(null);
    setCriteria(draft);
  };
  const clear = () => {
    setDraft(EMPTY_CRITERIA);
    setCriteria(EMPTY_CRITERIA);
    setPage(0);
    setAnchor(null);
  };

  return (
    <div className="max-w-5xl space-y-6">
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración</p>
        <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Auditoría</h1>
        <p className="mt-2 text-muted">Acciones sensibles registradas en tu escuela. Esta consulta también queda registrada.</p>
      </header>

      <form onSubmit={apply} className="grid gap-3 rounded-2xl border border-line bg-surface p-5 sm:grid-cols-2 lg:grid-cols-3">
        <label className="text-sm font-semibold">
          Desde
          <input type="date" className={FIELD} value={draft.desde} onChange={set('desde')} />
        </label>
        <label className="text-sm font-semibold">
          Hasta
          <input type="date" className={FIELD} value={draft.hasta} onChange={set('hasta')} />
        </label>
        <label className="text-sm font-semibold">
          Acción
          <select className={FIELD} value={draft.accion} onChange={set('accion')}>
            <option value="">Todas</option>
            {filters.data?.acciones.map((value) => (
              <option key={value} value={value}>
                {readable(value)}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm font-semibold">
          Recurso
          <select className={FIELD} value={draft.recurso} onChange={set('recurso')}>
            <option value="">Todos</option>
            {filters.data?.recursos.map((value) => (
              <option key={value} value={value}>
                {readable(value)}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm font-semibold">
          Usuario
          <select className={FIELD} value={draft.usuarioId} onChange={set('usuarioId')}>
            <option value="">Todos</option>
            {filters.data?.usuarios.map((user) => (
              <option key={user.id} value={user.id}>
                {user.nombre}
              </option>
            ))}
          </select>
        </label>
        <div className="flex flex-wrap items-end gap-2">
          <Button type="submit" disabled={invalidRange}>
            Filtrar
          </Button>
          <Button type="button" variant="outline" onClick={clear}>
            Limpiar
          </Button>
        </div>
        {invalidRange ? (
          <p role="alert" className="text-sm font-semibold text-accent-strong sm:col-span-2 lg:col-span-3">
            «Desde» no puede ser posterior a «Hasta».
          </p>
        ) : null}
      </form>

      {events.isPending ? <LoadingBlock label="Cargando los eventos…" /> : null}
      {events.isError ? (
        <div className="space-y-2">
          <Alert tone="error">No pudimos cargar la auditoría.</Alert>
          <Button variant="outline" onClick={() => void events.refetch()}>
            Reintentar
          </Button>
        </div>
      ) : null}
      {data && data.totalElementos === 0 ? <p className="rounded-2xl border border-line bg-surface p-5">No hay eventos con esos filtros.</p> : null}
      {data && data.contenido.length > 0 ? (
        <ul className="divide-y divide-line rounded-2xl border border-line bg-surface">
          {data.contenido.map((row) => (
            <li key={row.id} className="grid gap-1 px-4 py-3 text-sm md:grid-cols-[10rem_minmax(0,1.2fr)_minmax(0,1fr)_minmax(0,1.3fr)] md:gap-3">
              <time dateTime={row.fecha}>{when.format(new Date(row.fecha))}</time>
              <span className="font-semibold">{readable(row.accion)}</span>
              <span className="break-words">{row.usuario ?? 'Sin usuario'}</span>
              <span className="break-all text-muted">
                {readable(row.recursoTipo)}
                {row.recursoId ? ` · ${row.recursoId}` : ''}
              </span>
            </li>
          ))}
        </ul>
      ) : null}
      {data && data.totalElementos > AUDIT_PAGE_SIZE ? (
        <Pagination
          page={page}
          totalPages={Math.ceil(data.totalElementos / AUDIT_PAGE_SIZE)}
          total={data.totalElementos}
          onPrevious={() => setPage((current) => Math.max(0, current - 1))}
          onNext={() => {
            setAnchor((current) => current ?? data.contenido[0]?.id ?? null);
            setPage((current) => current + 1);
          }}
        />
      ) : null}
    </div>
  );
}
