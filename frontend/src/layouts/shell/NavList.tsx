import { Link, useLocation } from 'react-router-dom';
import { Icon } from '@/components/ui/icon';
import { useTooltip } from '@/components/ui/tooltip';
import { cn } from '@/lib/utils';
import type { NavGroup, NavItem, ShellConfig } from './nav';

// The shell uses no list markup on purpose: pages count `list`/`listitem` roles, and the groups are announced by their titles.
function NavLinkItem({ item, config, compact, onNavigate }: { item: NavItem; config: ShellConfig; compact: boolean; onNavigate: () => void }) {
  const { pathname } = useLocation();
  const pending = item.badge && item.badge > 0 ? item.badge : 0;
  const full = pending ? `${item.label}, ${pending} por atender` : item.label;
  const tooltip = useTooltip(pending ? `${item.label} (${pending} por atender)` : item.label, compact);
  const current = config.isCurrent(item, pathname);
  return (
    <Link
        to={item.to}
        aria-current={current ? 'page' : undefined}
        aria-label={compact ? full : undefined}
        onClick={onNavigate}
        {...tooltip}
        className={cn(
          'flex min-h-11 w-full items-center gap-3 rounded-lg px-3 text-sm font-semibold transition-colors',
          compact && 'justify-center px-0',
          current ? 'bg-nav-active font-extrabold text-accent-strong' : 'text-ink-soft hover:bg-surface-2 hover:text-ink',
        )}
      >
        <Icon name={item.icon} className={current ? 'text-accent-fg' : undefined} />
        {compact ? null : (
          <>
            <span className="min-w-0 flex-1">{item.label}</span>
            {pending ? (
              <>
                <span aria-hidden="true" className="min-w-[1.4rem] rounded-full bg-accent px-1.5 text-center text-xs font-extrabold leading-[1.4rem] text-white">{pending}</span>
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
  const listId = `nav-group-${group.id}`;
  const title = 'flex min-h-11 w-full items-center justify-between gap-2 rounded-lg px-3 text-left text-xs font-extrabold uppercase tracking-wider text-muted';
  return (
    <div className={cn(compact && 'mt-2 border-t border-line pt-2 first:mt-0 first:border-t-0 first:pt-0')}>
      {compact ? null : single ? (
        <h2 className={title}>{group.title}</h2>
      ) : (
        <button type="button" aria-expanded={open} aria-controls={listId} onClick={onToggle} className={cn(title, 'hover:bg-surface-2 hover:text-ink')}>
          <span>{group.title}</span>
          <Icon name="chevron-down" className={cn('size-4 transition-transform', !open && '-rotate-90')} />
        </button>
      )}
      <div id={listId} className={cn('grid transition-[grid-template-rows] duration-200 motion-reduce:transition-none', open || compact || single ? 'grid-rows-[1fr]' : 'grid-rows-[0fr]')}>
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
