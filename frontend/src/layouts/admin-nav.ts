import { formCrumb } from './shell/nav';
import { matchPath } from 'react-router-dom';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from '@/features/admin-plantillas/location';
import type { NavItem, ShellConfig } from './shell/nav';

/**
 * The enrollment screens that live under another section's path: the tariffs and transfers of a season (under «Temporadas») and the
 * procedure and licenses of an athlete (under «Deportistas»). They belong to «Empadronamiento», so only that entry is highlighted there.
 */
const ENROLLMENT_SUBPAGES = [
  /^\/admin\/temporadas\/[^/]+\/(aranceles|transferencias)\/?$/,
  /^\/admin\/deportistas\/[^/]+\/temporadas\/[^/]+\/(empadronamiento|licencias|presentacion-federativa\/[A-Z]+)\/?$/,
];

export function inEnrollmentArea(pathname: string): boolean {
  return pathname === '/admin/empadronamiento' || pathname.startsWith('/admin/empadronamiento/') || ENROLLMENT_SUBPAGES.some((pattern) => pattern.test(pathname));
}

function isCurrent(item: NavItem, pathname: string): boolean {
  if (item.to === '/admin/empadronamiento') return inEnrollmentArea(pathname);
  if (inEnrollmentArea(pathname)) return false; // the section it sits under is not the current one
  return item.end ? pathname === item.to : pathname === item.to || pathname.startsWith(`${item.to}/`);
}

/** Every entry is a route that already exists; permissions are enforced by the route guards, not by hiding links. */
export const ADMIN_SHELL: ShellConfig = {
  navLabel: 'Principal',
  rootLabel: 'Administración',
  isCurrent,
  detailLabel: (item, pathname) => {
    if (matchPath(TEMPLATES_PATH, pathname)) return TEMPLATES_TITLE;
    return formCrumb(pathname) ?? (item.to === '/admin/deportistas' ? 'Ficha' : 'Detalle');
  },
  groups: [
    { id: 'principal', title: 'Principal', items: [{ to: '/admin', label: 'Inicio', icon: 'layout-dashboard', end: true }] },
    {
      id: 'personas',
      title: 'Gestión de personas',
      items: [
        { to: '/admin/deportistas', label: 'Deportistas', icon: 'user-round' },
        { to: '/admin/familias', label: 'Familias', icon: 'users' },
        { to: '/admin/solicitudes-familiares', search: '?tipo=TODAS&estado=PENDIENTE', label: 'Solicitudes familiares', icon: 'inbox' },
        { to: '/admin/tutores/por-verificar', label: 'Tutores por verificar', icon: 'badge-check' },
        { to: '/admin/invitaciones', label: 'Invitaciones', icon: 'mail' },
      ],
    },
    {
      id: 'documentacion',
      title: 'Documentación',
      items: [
        { to: '/admin/documentos/pendientes', label: 'Documentos pendientes', icon: 'files' },
        { to: '/admin/aptos/pendientes', label: 'Aptos físicos', icon: 'stethoscope' },
      ],
    },
    {
      id: 'deportiva',
      title: 'Gestión deportiva',
      items: [
        { to: '/admin/temporadas', label: 'Temporadas', icon: 'calendar-range' },
        { to: '/admin/empadronamiento', label: 'Empadronamiento', icon: 'clipboard-check' },
        { to: '/admin/competencias', label: 'Competencias', icon: 'trophy' },
        // Its own entry only while «Competencias», which leads there, is not offered (see the shell's modules).
        { to: TEMPLATES_PATH, label: TEMPLATES_TITLE, icon: 'archive' },
      ],
    },
    { id: 'sistema', title: 'Sistema', items: [{ to: '/admin/auditoria', label: 'Auditoría', icon: 'history' }] },
  ],
};
