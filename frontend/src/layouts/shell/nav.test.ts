import { describe, expect, it } from 'vitest';
import { breadcrumbTrail, groupContaining, type ShellConfig } from './nav';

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

describe('groupContaining', () => {
  it('finds the group of the current entry and nothing for an unknown path', () => {
    expect(groupContaining(config, '/x/otros')).toBe('people');
    expect(groupContaining(config, '/nada')).toBeUndefined();
  });
});
