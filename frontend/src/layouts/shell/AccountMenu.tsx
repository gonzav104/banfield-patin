import { ThemeOptions } from '@/components/theme/ThemeSelect';
import { Icon } from '@/components/ui/icon';
import { Menu, menuItemClass } from '@/components/ui/menu';

export interface ShellAccount {
  name: string;
  email: string;
  roleLabel: string;
}

function initials(name: string): string {
  const parts = name.split(/\s+/).filter(Boolean);
  return ((parts[0]?.[0] ?? '') + (parts.length > 1 ? (parts[parts.length - 1]?.[0] ?? '') : '')).toUpperCase();
}

export function Identity({ account }: { account: ShellAccount }) {
  return (
    <div className="grid gap-0.5 px-3 py-2" role="presentation">
      <strong className="font-extrabold">{account.name}</strong>
      <span className="break-all text-xs text-muted">{account.email}</span>
      <span className="text-xs text-muted">{account.roleLabel}</span>
    </div>
  );
}

/** Identity (read only), appearance and sign out in one place, top right. The initials live in CSS so the accessible name stays the label. */
export function AccountMenu({ account, onLogout, pending }: { account: ShellAccount; onLogout: () => void; pending: boolean }) {
  return (
    <Menu
      label={`Cuenta de ${account.name}`}
      trigger={
        <span
          aria-hidden="true"
          data-initials={initials(account.name)}
          className="grid size-9 place-items-center rounded-full border border-line bg-accent-soft text-xs font-extrabold tracking-wide text-accent-fg before:content-[attr(data-initials)]"
        />
      }
    >
      <Identity account={account} />
      <div role="separator" className="my-1 h-px bg-line" />
      <ThemeOptions />
      <div role="separator" className="my-1 h-px bg-line" />
      <button type="button" role="menuitem" data-closes disabled={pending} onClick={onLogout} className={menuItemClass}>
        <Icon name="log-out" />
        {pending ? 'Cerrando sesión…' : 'Cerrar sesión'}
      </button>
    </Menu>
  );
}
