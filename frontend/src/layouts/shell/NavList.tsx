import { Link, useLocation } from 'react-router-dom';
import { Icon } from '@/components/ui/icon';
import { useTooltip } from '@/components/ui/tooltip';
import { cn } from '@/lib/utils';
import type { NavGroup, NavItem, ShellConfig } from './nav';

// The shell uses no list markup on purpose: pages count `list`/`listitem` roles, and the groups are announced by their titles.
/** The short form for a corner of an icon. Where there is room the exact number is shown, so it matches what the list counts. */
export const countText = (count: number) => (count > 99 ? '99+' : String(count));

/**
 * The painted number of pending items. It is decorative: whoever shows it also says it in words. `corner` is the smaller one
 * that sits on the top right of an icon without covering it.
 */
export function PendingCount({ count, corner, className }: { count: number; corner?: boolean; className?: string }) {
  return (
    <span aria-hidden="true" className={cn('rounded-full bg-accent text-center font-extrabold text-white',
      corner ? 'pointer-events-none absolute min-w-4 px-1 text-[0.6875rem] leading-4' : 'min-w-[1.4rem] px-1.5 text-xs leading-[1.4rem]', className)}>
      {corner ? countText(count) : count}
    </span>
  );
}

function NavLinkItem({ item, config, compact, onNavigate }: { item: NavItem; config: ShellConfig; compact: boolean; onNavigate: () => void }) {
  const { pathname } = useLocation();
  const pending = item.badge && item.badge > 0 ? item.badge : 0;
  const full = pending ? `${item.label}, ${countText(pending)} por atender` : item.label;
  const tooltip = useTooltip(pending ? `${item.label} (${countText(pending)} por atender)` : item.label, compact);
  const current = config.isCurrent(item, pathname);
  return (
    <Link
        to={{ pathname: item.to, search: item.search }}
        aria-current={current ? 'page' : undefined}
        aria-label={compact ? full : undefined}
        onClick={onNavigate}
        {...tooltip}
        className={cn(
          'relative flex min-h-11 w-full items-center gap-3 rounded-lg px-3 text-sm font-semibold transition-colors',
          compact && 'justify-center px-0',
          current ? 'bg-nav-active font-extrabold text-accent-strong' : 'text-ink-soft hover:bg-surface-2 hover:text-ink',
        )}
      >
        <Icon name={item.icon} className={current ? 'text-accent-fg' : undefined} />
        {/* A compact entry has no room for the label, but its number must not wait for a hover: touch screens have none. */}
        {compact && pending ? <PendingCount count={pending} corner className="-top-0.5 right-0" /> : null}
        {compact ? null : (
          <>
            <span className="min-w-0 flex-1">{item.label}</span>
            {pending ? (
              <>
                <PendingCount count={pending} />
                <span className="sr-only">, {pending} por atender</span>
              </>
            ) : null}
          </>
        )}
    </Link>
  );
}

function NavGroupSection({ group, config, compact, open, onToggle, onNavigate }: {
  group: NavGroup; config: ShellConfig; compact: boolean; open: boolean; onToggle: () => void; onNavigate: () => void;
}) {
  const single = group.items.length === 1; // «Principal» and «Sistema»: one entry, no accordion to open
  const { pathname } = useLocation();
  const current = group.items.some((item) => config.isCurrent(item, pathname));
  const listId = `nav-group-${group.id}`;
  // What a closed group hides still has to be seen from outside.
  const hidden = open ? 0 : group.items.reduce((total, item) => total + (item.badge ?? 0), 0);
  const title = 'flex min-h-11 w-full items-center justify-between gap-2 rounded-lg px-3 text-left text-xs font-extrabold uppercase tracking-wider';
  const tone = current ? 'text-accent-strong' : 'text-muted';
  const marked = current ? { 'data-current-group': true } : {};
  return (
    <div data-nav-group {...(compact ? marked : {})} className={cn(compact && 'mt-2 border-t border-line pt-2 first:mt-0 first:border-t-0 first:pt-0')}>
      {compact ? null : single ? (
        <p {...marked} className={cn(title, tone)}>{group.title}</p>
      ) : (
        <button type="button" aria-expanded={open} aria-controls={listId} onClick={onToggle} {...marked} className={cn(title, tone, 'hover:bg-surface-2', !current && 'hover:text-ink')}>
          <span className="min-w-0 flex-1">{group.title}</span>
          {hidden ? (
            <>
              <PendingCount count={hidden} className="normal-case tracking-normal" />
              <span className="sr-only">, {hidden} por atender</span>
            </>
          ) : null}
          <Icon name="chevron-down" className={cn('size-4 transition-transform', !open && '-rotate-90')} />
        </button>
      )}
      <div id={listId} className={cn('grid transition-[grid-template-rows] duration-200 motion-reduce:transition-none', open || compact || single ? 'grid-rows-[1fr]' : 'grid-rows-[0fr]', compact && current && 'rounded-lg ring-1 ring-accent-fg')}>
        <div className={cn('-m-0.5 grid min-h-0 gap-0.5 overflow-hidden p-0.5', !(open || compact || single) && 'invisible')}>
          {group.items.map((item) => <NavLinkItem key={item.to} item={item} config={config} compact={compact} onNavigate={onNavigate} />)}
        </div>
      </div>
    </div>
  );
}

export function NavList({ config, compact, isOpen, onToggle, onNavigate }: {
  config: ShellConfig; compact: boolean; isOpen: (id: string) => boolean; onToggle: (id: string) => void; onNavigate: () => void;
}) {
  return (
    <>
      {config.groups.map((group) => (
        <NavGroupSection key={group.id} group={group} config={config} compact={compact} open={isOpen(group.id)} onToggle={() => onToggle(group.id)} onNavigate={onNavigate} />
      ))}
    </>
  );
}
