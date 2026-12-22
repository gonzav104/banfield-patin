import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Icon, type IconName } from '@/components/ui/icon';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { fetchAdminHome, type AdminHome } from './api';
import { adminHomeKey } from './key';

const day = (iso: string) => iso.split('-').reverse().join('/');
const answers = (count: number) => (count === 1 ? '1 respuesta pendiente' : `${count} respuestas pendientes`);

interface Task {
  to: string;
  icon: IconName;
  count: number;
  title: string;
  detail: string;
}

/** What waits for the club, most urgent first. A disabled module (`null`) and an empty queue are not listed. */
function pendingTasks(home: AdminHome): Task[] {
  const season = home.temporada ? `Temporada ${home.temporada.anio}: ` : '';
  const next = home.competencias?.proxima;
  const all: (Task | { count: number | null | undefined })[] = [
    { to: '/admin/documentos/pendientes', icon: 'files', count: home.documentosPorRevisar, title: 'Documentos por revisar', detail: 'Lo que las familias subieron y espera tu revisión.' },
    { to: '/admin/solicitudes-familiares?tipo=TODAS&estado=PENDIENTE', icon: 'inbox', count: home.solicitudesFamiliaresPendientes, title: 'Solicitudes familiares', detail: 'Pedidos de las familias sin resolver.' },
    { to: '/admin/aptos/pendientes', icon: 'stethoscope', count: home.aptosPendientes, title: 'Aptos pendientes', detail: `${season}deportistas sin apto aprobado y vigente.` },
    { to: '/admin/empadronamiento?estado=SIN_TERMINAR', icon: 'clipboard-check', count: home.empadronamientosSinTerminar, title: 'Empadronamientos sin terminar', detail: `${season}trámites por completar.` },
    next
      ? { to: `/admin/competencias/${encodeURIComponent(next.id)}`, icon: 'trophy', count: next.sinResponder, title: 'Respuestas de competencia sin recibir', detail: `${next.nombre} · ${day(next.fecha)}` }
      : { count: null },
  ];
  // Stable sort: whatever has something waiting comes first, in the order above.
  return all.filter((task): task is Task => 'to' in task && typeof task.count === 'number').sort((a, b) => Number(b.count > 0) - Number(a.count > 0));
}

const PANEL = 'min-w-0 rounded-2xl border border-line bg-surface';
const LINK = 'inline-flex min-h-11 items-center font-semibold text-accent-fg underline';

function Tasks({ home }: { home: AdminHome }) {
  const tasks = pendingTasks(home);
  return (
    <section aria-labelledby="home-tasks" className={PANEL}>
      <h2 id="home-tasks" className="border-b border-line px-5 py-4 text-lg font-bold">
        Para hacer hoy
      </h2>
      {tasks.length > 0 && tasks.every((task) => task.count === 0) ? (
        <p className="flex items-center gap-3 px-5 pt-4 font-semibold">
          <Icon name="circle-check" className="size-6 text-accent-fg" />
          No hay tareas pendientes.
        </p>
      ) : null}
      {tasks.length === 0 ? (
        <p className="p-5 text-sm text-muted">No hay módulos con tareas para mostrar.</p>
      ) : (
        <ul className="divide-y divide-line">
          {tasks.map((task) => (
            <li key={task.to}>
              <Link to={task.to} className="flex items-center gap-4 px-5 py-4 hover:bg-accent-soft">
                <span className={`flex size-11 shrink-0 items-center justify-center rounded-xl ${task.count > 0 ? 'bg-accent-soft text-accent-strong' : 'bg-surface-2 text-muted'}`}>
                  <Icon name={task.icon} className="size-6" />
                </span>
                <span className="min-w-0 flex-1 break-words">
                  <span className="block font-bold">
                    <span className="mr-1 text-2xl font-extrabold tabular-nums">{task.count}</span> {task.title}
                  </span>
                  <span className="block text-sm text-muted">{task.detail}</span>
                </span>
                <Icon name="chevron-right" className="size-5 shrink-0 text-muted" />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function Season({ home }: { home: AdminHome }) {
  return (
    <section aria-labelledby="home-season" className={`${PANEL} p-5`}>
      <h2 id="home-season" className="text-lg font-bold">
        {home.temporada ? `Temporada ${home.temporada.anio}` : 'Temporada'}
      </h2>
      {home.temporada === null ? (
        <p className="mt-2 text-sm text-muted">
          No hay una temporada activa.{' '}
          <Link to="/admin/temporadas" className={LINK}>
            Ir a temporadas
          </Link>
        </p>
      ) : null}
      <Link to="/admin/deportistas" className="mt-3 flex items-baseline gap-3 rounded-lg py-2 hover:bg-accent-soft">
        <span className="text-3xl font-extrabold tabular-nums">{home.deportistasActivos}</span>
        <span className="font-semibold">Deportistas activos</span>
      </Link>
    </section>
  );
}

function NextCompetition({ home }: { home: AdminHome }) {
  if (!home.competencias) return null;
  const next = home.competencias.proxima;
  return (
    <section aria-labelledby="home-competition" className={`${PANEL} p-5`}>
      <h2 id="home-competition" className="text-lg font-bold">
        Próxima competencia
      </h2>
      {next ? (
        <>
          <p className="mt-2 break-words font-semibold">{next.nombre}</p>
          <p className="text-sm text-muted">
            {day(next.fecha)}
          </p>
          <p className="text-sm font-semibold">{next.sinResponder === 0 ? 'Sin respuestas pendientes' : answers(next.sinResponder)}</p>
          <Link to={`/admin/competencias/${encodeURIComponent(next.id)}`} className={LINK}>
            Ver convocatoria
          </Link>
        </>
      ) : (
        <>
          <p className="mt-2 text-sm text-muted">Sin fecha programada.</p>
          <Link to="/admin/competencias" className={LINK}>
            Ver competencias
          </Link>
        </>
      )}
    </section>
  );
}

/** RF-24: every number is the way into its own list. `children` closes the side column. */
export function AdminIndicators({ children }: { children?: React.ReactNode }) {
  const home = useQuery({ queryKey: adminHomeKey, queryFn: fetchAdminHome });
  if (!home.data) {
    return (
      <div className="space-y-4">
        {home.isPending ? (
          <LoadingBlock label="Cargando el resumen…" />
        ) : (
          <div className="space-y-2">
            <Alert tone="error">No pudimos cargar los indicadores.</Alert>
            <Button variant="outline" onClick={() => void home.refetch()}>
              Reintentar
            </Button>
          </div>
        )}
        {children}
      </div>
    );
  }
  return (
    <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
      <section aria-label="Indicadores" className="grid min-w-0 items-start gap-6 lg:col-span-2 lg:grid-cols-subgrid">
        <Tasks home={home.data} />
        <div className="grid min-w-0 gap-6">
          <Season home={home.data} />
          <NextCompetition home={home.data} />
        </div>
      </section>
      {children ? <div className="min-w-0 lg:col-start-2">{children}</div> : null}
    </div>
  );
}
