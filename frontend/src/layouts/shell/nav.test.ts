import { describe, expect, it } from 'vitest';
import { breadcrumbTrail, formCrumb, groupContaining, withBadges, type ShellConfig } from './nav';

const isCurrent: ShellConfig['isCurrent'] = (item, pathname) =>
  item.end ? pathname === item.to : pathname === item.to || pathname.startsWith(`${item.to}/`);

const config: ShellConfig = {
  navLabel: 'Principal',
  rootLabel: 'Administración',
  isCurrent,
  detailLabel: (item) => (item.to === '/x/personas' ? 'Ficha' : 'Detalle'),
  groups: [
    { id: 'main', title: 'Principal', items: [{ to: '/x', label: 'Inicio', icon: 'layout-dashboard', end: true }] },
    { id: 'people', title: 'Gestión de personas', items: [{ to: '/x/personas', label: 'Personas', icon: 'users' }, { to: '/x/otros', label: 'Otros', icon: 'mail' }] },
  ],
};

describe('breadcrumbTrail', () => {
  it('a section page is group › item, the last one is not a link', () => {
    expect(breadcrumbTrail(config, '/x/otros')).toEqual([{ label: 'Gestión de personas' }, { label: 'Otros' }]);
    expect(breadcrumbTrail(config, '/x')).toEqual([{ label: 'Principal' }, { label: 'Inicio' }]);
  });

  it('a nested page links back to its section and ends with the detail label (trailing slash tolerated)', () => {
    expect(breadcrumbTrail(config, '/x/personas/123')).toEqual([{ label: 'Gestión de personas' }, { label: 'Personas', to: '/x/personas' }, { label: 'Ficha' }]);
    expect(breadcrumbTrail(config, '/x/otros/9/')).toEqual([{ label: 'Gestión de personas' }, { label: 'Otros', to: '/x/otros' }, { label: 'Detalle' }]);
  });

  it('a path that belongs to no entry falls back to the root label', () => {
    expect(breadcrumbTrail(config, '/x/desconocida')).toEqual([{ label: 'Administración' }]);
  });
});

describe('formCrumb', () => {
  it('names creations, editions and correction requests, and nothing else', () => {
    expect(formCrumb('/admin/deportistas/nuevo')).toBe('Alta');
    expect(formCrumb('/admin/competencias/nueva')).toBe('Alta');
    expect(formCrumb('/admin/deportistas/a1/editar')).toBe('Edición');
    expect(formCrumb('/familia/deportistas/a1/correccion/contacto')).toBe('Pedir corrección');
    expect(formCrumb('/familia/adultos/t1/correccion')).toBe('Pedir corrección');
    expect(formCrumb('/familia/correcciones/c1')).toBeNull();
    expect(formCrumb('/familia/deportistas/a1')).toBeNull();
  });
});

describe('groupContaining', () => {
  it('finds the group of the current entry and nothing for an unknown path', () => {
    expect(groupContaining(config, '/x/otros')).toBe('people');
    expect(groupContaining(config, '/nada')).toBeUndefined();
  });
});

describe('withBadges', () => {
  const first = config.groups[1]!.items[0]!;
  const badgeOf = (result: ShellConfig) => result.groups.flatMap((group) => group.items).map((item) => item.badge);

  it('adds the count to the matching entry only', () => {
    const result = withBadges(config, { [first.to]: 3 });
    expect(result.groups[1]!.items[0]!.badge).toBe(3);
    expect(badgeOf(result).filter((badge) => badge !== undefined)).toEqual([3]);
  });

  it('shows nothing for zero, negative, missing, null or invalid counts', () => {
    for (const count of [0, -2, null, undefined, Number.NaN, Number.POSITIVE_INFINITY]) {
      expect(badgeOf(withBadges(config, { [first.to]: count })).every((badge) => badge === undefined)).toBe(true);
    }
  });

  it('does not change the original configuration', () => {
    withBadges(config, { [first.to]: 5 });
    expect(first.badge).toBeUndefined();
  });
});
