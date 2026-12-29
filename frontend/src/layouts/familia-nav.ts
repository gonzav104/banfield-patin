import { SECTION_TITLE } from '@/features/familia-competencias/messages';
import { formCrumb, type NavItem, type ShellConfig } from './shell/nav';

export const COMPETITIONS_PATH = '/familia/competencias';

/** The documents of one adult hang from «Otros adultos», though their address does not. */
const ADULT_DOCUMENTS = '/familia/tutores/';

function isCurrent(item: NavItem, pathname: string): boolean {
  if (item.to === '/familia/adultos' && pathname.startsWith(ADULT_DOCUMENTS)) return true;
  return item.end ? pathname === item.to : pathname === item.to || pathname.startsWith(`${item.to}/`);
}

/**
 * Family portal entries (approved grouping, docs/9bis/02). Every entry is a route that already exists; each page explains
 * itself when its module is off, and «Competencias» keeps its previous rule: it only shows when the module is on.
 */
export const FAMILIA_SHELL: ShellConfig = {
  navLabel: 'Principal',
  rootLabel: 'Familia',
  isCurrent,
  detailLabel: (item, pathname) =>
    pathname.startsWith(ADULT_DOCUMENTS) ? 'Documentos' : formCrumb(pathname) ?? (item.to === '/familia/deportistas' ? 'Ficha' : 'Detalle'),
  groups: [
    { id: 'principal', title: 'Principal', items: [{ to: '/familia', label: 'Inicio', icon: 'layout-dashboard', end: true }] },
    {
      id: 'deportistas',
      title: 'Deportistas',
      items: [
        { to: '/familia/deportistas', label: 'Deportistas', icon: 'user-round' },
        { to: COMPETITIONS_PATH, label: SECTION_TITLE, icon: 'trophy' },
        { to: '/familia/solicitudes', label: 'Solicitudes de deportistas', icon: 'inbox' },
      ],
    },
    {
      id: 'mi-familia',
      title: 'Mi familia',
      items: [
        { to: '/familia/mis-datos', label: 'Mis datos', icon: 'user-round' },
        { to: '/familia/adultos', label: 'Otros adultos', icon: 'users' },
        { to: '/familia/responsabilidades', label: 'Responsabilidades', icon: 'badge-check' },
        { to: '/familia/correcciones', label: 'Correcciones de datos', icon: 'clipboard-check' },
      ],
    },
  ],
};

/** The same menu without «Competencias» (module off or not known yet). */
export function familiaShellWithout(path: string): ShellConfig {
  return { ...FAMILIA_SHELL, groups: FAMILIA_SHELL.groups.map((group) => ({ ...group, items: group.items.filter((item) => item.to !== path) })) };
}
