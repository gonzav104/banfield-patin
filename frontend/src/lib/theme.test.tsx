import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ThemeSelect } from '@/components/theme/ThemeSelect';
import { ThemeProvider, THEME_STORAGE_KEY, useTheme } from './theme';

type Listener = () => void;

/** matchMedia double whose "dark" state can be flipped, notifying the subscribed listeners like a real device. */
function stubDevice(initialDark: boolean) {
  let dark = initialDark;
  const listeners = new Set<Listener>();
  vi.stubGlobal('matchMedia', (query: string) => ({
    get matches() {
      return query.includes('dark') ? dark : false;
    },
    media: query,
    addEventListener: (_: string, listener: Listener) => listeners.add(listener),
    removeEventListener: (_: string, listener: Listener) => listeners.delete(listener),
  }));
  return {
    setDark(value: boolean) {
      dark = value;
      listeners.forEach((listener) => listener());
    },
    listeners,
  };
}

function Probe() {
  const { preference, applied } = useTheme();
  return <output data-testid="probe">{`${preference}/${applied}`}</output>;
}

const root = document.documentElement;

describe('theme', () => {
  beforeEach(() => {
    localStorage.clear();
    delete root.dataset.tema;
    delete root.dataset.preferencia;
  });
  afterEach(() => vi.unstubAllGlobals());

  it('follows the device by default and applies it to <html>', () => {
    stubDevice(true);
    render(<ThemeProvider><Probe /></ThemeProvider>);
    expect(screen.getByTestId('probe')).toHaveTextContent('sistema/oscuro');
    expect(root.dataset.tema).toBe('oscuro');
    expect(root.dataset.preferencia).toBe('sistema');
  });

  it('reacts to the device changing while «sistema» is selected, and stops listening once a fixed theme is chosen', async () => {
    const device = stubDevice(false);
    const user = userEvent.setup();
    render(<ThemeProvider><Probe /><ThemeSelect /></ThemeProvider>);
    expect(root.dataset.tema).toBe('claro');
    act(() => device.setDark(true));
    expect(root.dataset.tema).toBe('oscuro');

    await user.click(screen.getByRole('button', { name: /Cambiar el aspecto/ }));
    await user.click(screen.getByRole('menuitemradio', { name: 'Claro' }));
    expect(device.listeners.size).toBe(0);
    act(() => device.setDark(false));
    act(() => device.setDark(true));
    expect(root.dataset.tema).toBe('claro');
  });

  it('persists the three choices and restores them on the next visit', async () => {
    stubDevice(false);
    const user = userEvent.setup();
    const first = render(<ThemeProvider><Probe /><ThemeSelect /></ThemeProvider>);
    await user.click(screen.getByRole('button', { name: /Cambiar el aspecto/ }));
    await user.click(screen.getByRole('menuitemradio', { name: 'Oscuro' }));
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('oscuro');
    expect(root.dataset.tema).toBe('oscuro');
    first.unmount();

    render(<ThemeProvider><Probe /></ThemeProvider>);
    expect(screen.getByTestId('probe')).toHaveTextContent('oscuro/oscuro');
  });

  it('does not break on browsers whose media query has no addEventListener (it keeps the device value read at load)', () => {
    vi.stubGlobal('matchMedia', () => ({ matches: true }));
    render(<ThemeProvider><Probe /></ThemeProvider>);
    expect(screen.getByTestId('probe')).toHaveTextContent('sistema/oscuro');
  });

  it('ignores an invalid stored value and survives blocked storage', () => {
    stubDevice(false);
    localStorage.setItem(THEME_STORAGE_KEY, 'rojo');
    render(<ThemeProvider><Probe /></ThemeProvider>);
    expect(screen.getByTestId('probe')).toHaveTextContent('sistema/claro');

    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    render(<ThemeProvider><Probe /><ThemeSelect /></ThemeProvider>);
    expect(screen.getAllByTestId('probe').at(-1)).toHaveTextContent('sistema/claro');
  });

  it('exposes the three modes as a keyboard-operable menu that marks the current one and returns focus on Escape', async () => {
    stubDevice(false);
    const user = userEvent.setup();
    render(<ThemeProvider><ThemeSelect /></ThemeProvider>);
    const trigger = screen.getByRole('button', { name: /Cambiar el aspecto/ });
    expect(trigger).toHaveAttribute('aria-expanded', 'false');
    await user.click(trigger);
    expect(trigger).toHaveAttribute('aria-expanded', 'true');
    const items = screen.getAllByRole('menuitemradio');
    expect(items.map((item) => item.textContent)).toEqual(['Claro', 'Oscuro', 'Como el dispositivo']);
    expect(screen.getByRole('menuitemradio', { name: 'Como el dispositivo' })).toHaveAttribute('aria-checked', 'true');
    expect(items[0]).toHaveFocus();
    await user.keyboard('{ArrowDown}');
    expect(items[1]).toHaveFocus();
    await user.keyboard('{ArrowUp}{ArrowUp}');
    expect(items[2]).toHaveFocus();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it('closes on an outside press', async () => {
    stubDevice(false);
    const user = userEvent.setup();
    render(<><p>afuera</p><ThemeProvider><ThemeSelect /></ThemeProvider></>);
    await user.click(screen.getByRole('button', { name: /Cambiar el aspecto/ }));
    expect(screen.getByRole('menu')).toBeInTheDocument();
    await user.click(screen.getByText('afuera'));
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
  });
});
