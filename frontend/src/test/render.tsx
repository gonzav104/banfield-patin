import type { QueryClient } from '@tanstack/react-query';
import { act, render, screen } from '@testing-library/react';
import type userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { App } from '@/app/App';
import { AppProviders, createQueryClient } from '@/app/providers';
import { broadcastSessionSignal } from '@/features/auth/sessionSync';
import { FakeBackend, type FakeUser } from './fakeBackend';

export const family: FakeUser = {
  id: 'u-family',
  nombre: 'Lucía',
  apellido: 'Gómez',
  email: 'lucia@example.com',
  password: 'correct-horse',
  rol: 'FAMILIA',
};

export const admin: FakeUser = {
  id: 'u-admin',
  nombre: 'Marcos',
  apellido: 'Ruiz',
  email: 'marcos@example.com',
  password: 'admin-pass-123',
  rol: 'ADMIN',
  mfaEnrolado: true,
};

export const newAdmin: FakeUser = { ...admin, id: 'u-admin-2', email: 'nuevo@example.com', mfaEnrolado: false };

export function createBackend(): FakeBackend {
  const backend = new FakeBackend();
  backend.addUser({ ...family }).addUser({ ...admin }).addUser({ ...newAdmin });
  backend.addPortalFamily('familia-1', 'Familia Gómez'); // the default family of FAMILIA fixtures, with no athletes
  backend.install();
  return backend;
}

/** Exposes the current path to assertions (MemoryRouter has no real address bar). */
function LocationProbe() {
  const location = useLocation();
  return <output data-testid="location">{`${location.pathname}${location.search}${location.hash}`}</output>;
}

/** Renders the whole app (real providers, router and guards) at `path`. */
export function renderApp(path: string): { queryClient: QueryClient } {
  const queryClient = createQueryClient();
  render(
    <AppProviders client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <App />
        <LocationProbe />
      </MemoryRouter>
    </AppProviders>,
  );
  return { queryClient };
}

/** Signs out of the administration portal through its account menu (top right), as a person does. */
export async function signOutFromAccountMenu(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.click(await screen.findByRole('button', { name: /^Cuenta de / }));
  await user.click(await screen.findByRole('menuitem', { name: 'Cerrar sesión' }));
}

/** Another administrator of the school signs in from a second tab: this one re-checks who it is and reads the modules again. */
export function anotherAdminSignsIn(backend: FakeBackend): void {
  backend.addUser({ ...admin, id: 'u-admin-other', email: 'otra@example.com' });
  backend.signIn('otra@example.com');
  act(() => broadcastSessionSignal({ type: 'login' }));
}

/** Requests the application shell makes on its own (session, modules and the administration menu counters), not the screen under test. */
export const SHELL_READS = /^\/(auth\/|admin\/inicio$|modulos$)/;
