import { Link, Outlet, useLocation } from 'react-router-dom';
import { BrandMark, BrandName } from '@/components/brand';
import { ThemeSelect } from '@/components/theme/ThemeSelect';
import { Alert } from '@/components/ui/alert';
import { useSession } from '@/features/auth/session';
import { cn } from '@/lib/utils';
import { LogoutButton } from './LogoutButton';

const navItems = [
  { to: '/admin', label: 'Inicio', end: true },
  { to: '/admin/familias', label: 'Familias', end: false },
  { to: '/admin/deportistas', label: 'Deportistas', end: false },
  { to: '/admin/solicitudes-familiares', label: 'Solicitudes familiares', end: false },
  { to: '/admin/documentos/pendientes', label: 'Documentos pendientes', end: false },
  { to: '/admin/tutores/por-verificar', label: 'Tutores por verificar', end: false },
  { to: '/admin/temporadas', label: 'Temporadas', end: false },
  { to: '/admin/empadronamiento', label: 'Empadronamiento', end: false },
  { to: '/admin/competencias', label: 'Competencias', end: false },
  { to: '/admin/invitaciones', label: 'Invitaciones', end: false },
  { to: '/admin/auditoria', label: 'Auditoría', end: false },
];

/**
 * The enrollment screens that live under another section's path: the tariffs and transfers of a season (under «Temporadas») and the
 * procedure and licenses of an athlete (under «Deportistas»). They belong to «Empadronamiento», so only that entry is highlighted there.
 */
const ENROLLMENT_SUBPAGES = [
  /^\/admin\/temporadas\/[^/]+\/(aranceles|transferencias)\/?$/,
  /^\/admin\/deportistas\/[^/]+\/temporadas\/[^/]+\/(empadronamiento|licencias|presentacion-federativa\/[A-Z]+)\/?$/,
];

function inEnrollmentArea(pathname: string): boolean {
  return pathname === '/admin/empadronamiento' || pathname.startsWith('/admin/empadronamiento/') || ENROLLMENT_SUBPAGES.some((pattern) => pattern.test(pathname));
}

function isCurrent(item: (typeof navItems)[number], pathname: string): boolean {
  if (item.to === '/admin/empadronamiento') return inEnrollmentArea(pathname);
  if (inEnrollmentArea(pathname)) return false; // the section it sits under is not the current one
  return item.end ? pathname === item.to : pathname === item.to || pathname.startsWith(`${item.to}/`);
}

/** Administration shell: sidebar on desktop, stacked header on small screens. */
export function AdminLayout() {
  const session = useSession();
  const { pathname } = useLocation();
  if (session.status !== 'authenticated') return null;
  const { user } = session;

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[16rem_1fr]">
      <aside className="flex flex-col gap-4 bg-night px-4 py-4 text-white lg:min-h-dvh lg:gap-8 lg:py-6">
        <div className="flex items-center gap-3">
          <BrandMark size={40} />
          <BrandName />
        </div>
        <nav aria-label="Principal" className="flex flex-wrap gap-1 lg:flex-col">
          {navItems.map((item) => {
            const current = isCurrent(item, pathname);
            return (
              <Link
                key={item.to}
                to={item.to}
                aria-current={current ? 'page' : undefined}
                className={cn(
                  'flex min-h-11 items-center rounded-lg px-3 text-sm font-semibold',
                  current ? 'bg-accent text-white' : 'text-white/80 hover:bg-white/10',
                )}
              >
                {item.label}
              </Link>
            );
          })}
        </nav>
        <div className="mt-auto space-y-3 border-t border-white/15 pt-4">
          <div className="text-sm">
            <p className="font-semibold">
              {user.nombre} {user.apellido}
            </p>
            <p className="break-all text-white/70">{user.email}</p>
            <p className="mt-1 inline-block rounded-full border border-brand-500 px-2 py-0.5 text-xs font-bold uppercase tracking-wider text-brand-200">
              Administrador
            </p>
          </div>
          <div className="flex items-center gap-2">
            <LogoutButton redirectTo="/admin/login" variant="outline" className="flex-1 border-white/30 bg-transparent text-white hover:bg-white/10" />
            <ThemeSelect tone="onBrand" />
          </div>
        </div>
      </aside>
      <main className="min-w-0 bg-paper px-4 py-6 lg:px-10 lg:py-10">
        {session.connectionIssue ? (
          <Alert tone="warning" className="mb-4">
            No pudimos actualizar tu sesión. Mostramos la última información conocida.
          </Alert>
        ) : null}
        <Outlet />
      </main>
    </div>
  );
}
