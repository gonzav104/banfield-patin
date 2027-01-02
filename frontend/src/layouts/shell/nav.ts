import type { IconName } from '@/components/ui/icon';

export interface NavItem {
  to: string;
  /** Query the menu opens the entry with (for example `?tipo=TODAS`). The entry is still identified by `to`. */
  search?: string;
  label: string;
  icon: IconName;
  /** Matches the path exactly (for a section root such as «Inicio»). */
  end?: boolean;
  /** Pending items. Hidden when it is 0 or missing; wiring it to real data is the job of the portal that owns the entry. */
  badge?: number;
}

export interface NavGroup {
  id: string;
  title: string;
  items: NavItem[];
}

/** Everything that differs between portals; the shell itself (AppShell) is common. */
export interface ShellConfig {
  groups: NavGroup[];
  /** Accessible name of the navigation landmark. */
  navLabel: string;
  /** Breadcrumb shown when the path belongs to no entry. */
  rootLabel: string;
  isCurrent: (item: NavItem, pathname: string) => boolean;
  /** Last crumb of a page nested under an entry (for example «Ficha» under «Deportistas»). */
  detailLabel: (item: NavItem, pathname: string) => string;
}

export interface Crumb {
  label: string;
  to?: string;
  search?: string;
}

const trimSlash = (path: string) => (path.length > 1 ? path.replace(/\/+$/, '') : path);

function locate(config: ShellConfig, pathname: string): { group: NavGroup; item: NavItem } | undefined {
  for (const group of config.groups) {
    const item = group.items.find((candidate) => config.isCurrent(candidate, pathname));
    if (item) return { group, item };
  }
  return undefined;
}

export function groupContaining(config: ShellConfig, pathname: string): string | undefined {
  return locate(config, pathname)?.group.id;
}

/** The last crumb of a form page, which is neither a sheet nor a detail; `null` for the rest. */
export function formCrumb(pathname: string): string | null {
  if (/\/(nuevo|nueva)\/?$/.test(pathname)) return 'Alta';
  if (/\/correccion(\/[^/]+)?\/?$/.test(pathname)) return 'Pedir corrección';
  return /\/editar\/?$/.test(pathname) ? 'Edición' : null;
}

/**
 * group › entry [› detail]. The entry links back to its section when the page is nested below it; an entry with a default
 * query keeps the current one, so going back does not drop the filters in use.
 */
export function breadcrumbTrail(config: ShellConfig, pathname: string, search = ''): Crumb[] {
  const found = locate(config, pathname);
  if (!found) return [{ label: config.rootLabel }];
  const nested = trimSlash(pathname) !== found.item.to;
  const trail: Crumb[] = [{ label: found.group.title }, nested
    ? { label: found.item.label, to: found.item.to, ...(found.item.search ? { search } : {}) }
    : { label: found.item.label }];
  if (nested) trail.push({ label: config.detailLabel(found.item, pathname) });
  return trail;
}

/** A copy of `config` where each entry whose `to` has a positive number in `badges` shows it. Zero, missing or invalid counts show nothing. */
export function withBadges(config: ShellConfig, badges: Readonly<Record<string, number | null | undefined>>): ShellConfig {
  return {
    ...config,
    groups: config.groups.map((group) => ({
      ...group,
      items: group.items.map((item) => {
        const count = badges[item.to];
        return typeof count === 'number' && Number.isFinite(count) && count > 0 ? { ...item, badge: Math.floor(count) } : item;
      }),
    })),
  };
}

/** The same menu without these entries. */
export function withoutPaths(config: ShellConfig, paths: readonly string[]): ShellConfig {
  if (paths.length === 0) return config;
  return { ...config, groups: config.groups.map((group) => ({ ...group, items: group.items.filter((item) => !paths.includes(item.to)) })) };
}
