import { Icon, type IconName } from '@/components/ui/icon';
import { Menu, menuItemClass } from '@/components/ui/menu';
import { useTheme, type ThemePreference } from '@/lib/theme';
import { cn } from '@/lib/utils';

const OPTIONS: { value: ThemePreference; label: string; icon: IconName }[] = [
  { value: 'claro', label: 'Claro', icon: 'sun' },
  { value: 'oscuro', label: 'Oscuro', icon: 'moon' },
  { value: 'sistema', label: 'Como el dispositivo', icon: 'monitor' },
];

/** The three appearance choices as menu items; also reused inside the account menu (unit U3). */
export function ThemeOptions() {
  const { preference, setPreference } = useTheme();
  return (
    <>
      <div role="presentation" className="px-3 pb-1 pt-2 text-xs font-extrabold uppercase tracking-wider text-muted">
        Preferencias visuales
      </div>
      {OPTIONS.map((option) => (
        <button
          key={option.value}
          type="button"
          role="menuitemradio"
          aria-checked={preference === option.value}
          onClick={() => setPreference(option.value)}
          className={cn(menuItemClass, preference === option.value && 'font-extrabold text-accent-fg')}
        >
          <Icon name={option.icon} />
          <span className="flex-1">{option.label}</span>
          {preference === option.value ? <Icon name="circle-check" /> : null}
        </button>
      ))}
    </>
  );
}

/** Always-visible appearance control. `tone="onBrand"` is for the green/dark chrome that does not follow the theme. */
export function ThemeSelect({ tone = 'surface' }: { tone?: 'surface' | 'onBrand' }) {
  const { applied } = useTheme();
  return (
    <Menu
      label="Cambiar el aspecto: claro u oscuro"
      trigger={<Icon name={applied === 'oscuro' ? 'moon' : 'sun'} className="size-6" />}
      triggerClassName={tone === 'onBrand' ? 'text-white hover:bg-white/10' : undefined}
    >
      <ThemeOptions />
    </Menu>
  );
}
