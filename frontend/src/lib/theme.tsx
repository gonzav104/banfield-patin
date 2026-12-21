import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';

export type ThemePreference = 'claro' | 'oscuro' | 'sistema';
export type AppliedTheme = 'claro' | 'oscuro';

export const THEME_STORAGE_KEY = 'bp-tema';
const PREFERENCES: readonly ThemePreference[] = ['claro', 'oscuro', 'sistema'];
const THEME_COLOR: Record<AppliedTheme, string> = { claro: '#027037', oscuro: '#0b130f' };

function readPreference(): ThemePreference {
  try {
    const stored = localStorage.getItem(THEME_STORAGE_KEY);
    return PREFERENCES.includes(stored as ThemePreference) ? (stored as ThemePreference) : 'sistema';
  } catch {
    return 'sistema'; // storage blocked (private mode, policy): follow the device
  }
}

function systemTheme(): AppliedTheme {
  return typeof matchMedia === 'function' && matchMedia('(prefers-color-scheme: dark)').matches ? 'oscuro' : 'claro';
}

function resolve(preference: ThemePreference): AppliedTheme {
  return preference === 'sistema' ? systemTheme() : preference;
}

interface ThemeContextValue {
  preference: ThemePreference;
  applied: AppliedTheme;
  setPreference: (preference: ThemePreference) => void;
}

const ThemeContext = createContext<ThemeContextValue | null>(null);

/**
 * Light / dark / follow-the-device theme, persisted in localStorage (`bp-tema`). /theme-init.js applies it before first paint;
 * this provider owns it afterwards and reacts to changes of the device preference while «sistema» is selected.
 */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preference, setPreferenceState] = useState<ThemePreference>(readPreference);
  const [applied, setApplied] = useState<AppliedTheme>(() => resolve(preference));

  useEffect(() => {
    const apply = () => {
      const next = resolve(preference);
      setApplied(next);
      const root = document.documentElement;
      root.dataset.tema = next;
      root.dataset.preferencia = preference;
      document.querySelector('meta[name="theme-color"]')?.setAttribute('content', THEME_COLOR[next]);
    };
    apply();
    if (preference !== 'sistema' || typeof matchMedia !== 'function') return;
    const query = matchMedia('(prefers-color-scheme: dark)');
    if (typeof query.addEventListener !== 'function') return; // legacy browsers: the device is read at load, not tracked live
    query.addEventListener('change', apply);
    return () => query.removeEventListener('change', apply);
  }, [preference]);

  const setPreference = useCallback((next: ThemePreference) => {
    setPreferenceState(next);
    try {
      localStorage.setItem(THEME_STORAGE_KEY, next);
    } catch {
      /* the choice still applies for this visit */
    }
  }, []);

  const value = useMemo(() => ({ preference, applied, setPreference }), [preference, applied, setPreference]);
  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
}

export function useTheme(): ThemeContextValue {
  const context = useContext(ThemeContext);
  if (!context) throw new Error('useTheme must be used inside ThemeProvider');
  return context;
}
