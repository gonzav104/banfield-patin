import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { fetchAdminHome, type AdminHome } from './api';
import { adminHomeKey } from './key';

const day = (iso: string) => iso.split('-').reverse().join('/');

interface Indicator {
  label: string;
  value: string;
  detail?: string;
  to: string;
}

function indicators(home: AdminHome): Indicator[] {
  const list: Indicator[] = [{ label: 'Deportistas activos', value: String(home.deportistasActivos), to: '/admin/deportistas' }];
  if (home.documentosPorRevisar !== null) {
    list.push({ label: 'Documentos por revisar', value: String(home.documentosPorRevisar), to: '/admin/documentos/pendientes' });
  }
  if (home.aptosPendientes !== null) {
    list.push({ label: 'Aptos pendientes', value: String(home.aptosPendientes), detail: `Temporada ${home.temporada?.anio}`, to: '/admin/aptos/pendientes' });
  }
  if (home.empadronamientosSinTerminar !== null) {
    list.push({
      label: 'Empadronamientos sin terminar',
      value: String(home.empadronamientosSinTerminar),
      detail: `Temporada ${home.temporada?.anio}`,
      to: '/admin/empadronamiento?estado=SIN_TERMINAR',
    });
  }
  if (home.competencias) {
    const next = home.competencias.proxima;
    list.push(
      next
        ? {
            label: 'Próxima competencia',
            value: next.sinResponder === 1 ? '1 respuesta pendiente' : `${next.sinResponder} respuestas pendientes`,
            detail: `${next.nombre} · ${day(next.fecha)}`,
            to: `/admin/competencias/${encodeURIComponent(next.id)}`,
          }
        : { label: 'Próxima competencia', value: 'Sin fecha programada', to: '/admin/competencias' },
    );
  }
  return list;
}

/** RF-24: each number is the way into its own list. Disabled modules are not shown. */
export function AdminIndicators() {
  const home = useQuery({ queryKey: adminHomeKey, queryFn: fetchAdminHome });
  if (home.isPending) return <LoadingBlock label="Cargando el resumen…" />;
  if (!home.data) {
    return (
      <div className="space-y-2">
        <Alert tone="error">No pudimos cargar los indicadores.</Alert>
        <Button variant="outline" onClick={() => void home.refetch()}>
          Reintentar
        </Button>
      </div>
    );
  }
  return (
    <section aria-label="Indicadores" className="space-y-3">
      {home.data.temporada === null ? (
        <p className="text-sm text-muted">
          No hay una temporada activa.{' '}
          <Link to="/admin/temporadas" className="font-semibold text-accent-fg underline">
            Ir a temporadas
          </Link>
        </p>
      ) : null}
      <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {indicators(home.data).map((item) => (
          <li key={item.label}>
            <Link to={item.to} className="flex h-full min-w-0 flex-col gap-1 rounded-2xl border border-line bg-surface p-5 hover:border-accent">
              <span className="text-sm font-semibold text-muted">{item.label}</span>
              <span className="break-words text-2xl font-extrabold">{item.value}</span>
              {item.detail ? <span className="break-words text-sm text-muted">{item.detail}</span> : null}
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
