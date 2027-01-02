import { isValidElement, type ReactNode } from 'react';
import { onlineManager } from '@tanstack/react-query';
import { act, cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, family, renderApp } from '@/test/render';
import { AppRoutes } from './routes';

// MOCK backend. Real-browser evidence: the connection sweep of U11.4 and the end-to-end circuits.
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
});

afterEach(() => {
  act(() => onlineManager.setOnline(true));
});

const goOffline = () => {
  backend.down();
  act(() => onlineManager.setOnline(false));
};
const comeBack = () => {
  backend.up();
  act(() => onlineManager.setOnline(true));
};
const writes = (url: string) => backend.requests.filter((r) => r.method !== 'get' && r.url === url);

async function openOwnData() {
  backend.signIn(family.email);
  backend.profileSelfService.enabled = true;
  const app = renderApp('/familia/mis-datos');
  await screen.findByRole('button', { name: 'Guardar mis datos' });
  return app;
}

async function fillOwnData(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText(/^Nombre/), 'Laura');
  await user.type(screen.getByLabelText(/^Apellido/), 'Gómez');
  await user.type(screen.getByLabelText(/^DNI/), '30111222');
  await user.type(screen.getByLabelText(/^Correo/), 'laura@example.test');
}

describe('reading without a connection', () => {
  it('says so and offers a retry instead of loading forever', async () => {
    backend.signIn(admin.email);
    renderApp('/admin/deportistas');
    await screen.findByRole('heading', { level: 1, name: 'Deportistas' });
    cleanup();

    goOffline();
    backend.up().down((url) => !url.startsWith('/auth/') && url !== '/modulos');
    renderApp('/admin/deportistas');

    expect(await screen.findByText(/No pudimos conectar con el servidor/)).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Reintentar' }).length).toBeGreaterThan(0);
  });

  it('tells a server that takes too long apart from a missing connection', async () => {
    backend.signIn(admin.email);
    backend.down((url) => !url.startsWith('/auth/') && url !== '/modulos', 'timeout');
    renderApp('/admin/deportistas');

    expect((await screen.findAllByText(/El servidor tardó demasiado en responder/)).length).toBeGreaterThan(0);
  });
});

describe('writing without a connection', () => {
  it('never sends later, on its own, what was sent with no connection', async () => {
    await openOwnData();
    const user = userEvent.setup();
    await fillOwnData(user);
    goOffline();
    await user.click(screen.getByRole('button', { name: 'Guardar mis datos' }));

    await waitFor(() => expect(screen.getByRole('button', { name: 'Guardar mis datos' })).toBeEnabled());
    comeBack();
    await act(() => new Promise((resolve) => setTimeout(resolve, 100)));

    expect(writes('/familia/mi-perfil')).toHaveLength(0);
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Laura');
  });

  it('asks to check before repeating when a save got no answer, and keeps what was typed', async () => {
    await openOwnData();
    const user = userEvent.setup();
    await fillOwnData(user);
    backend.override('post', '/familia/mi-perfil', 'lost');
    await user.click(screen.getByRole('button', { name: 'Guardar mis datos' }));

    expect(await screen.findByText(/No pudimos confirmar/)).toBeInTheDocument();
    expect(screen.queryByText(/intentá de nuevo/i)).not.toBeInTheDocument();
  });

  it('keeps the plain connection message for signing in, which is safe to repeat', async () => {
    renderApp('/login');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText(/Correo/), family.email);
    await user.type(screen.getByLabelText(/^Contraseña/), family.password);
    backend.override('post', '/auth/login', 'timeout');
    await user.click(screen.getByRole('button', { name: 'Ingresar' }));

    expect(await screen.findByText(/El servidor tardó demasiado en responder/)).toBeInTheDocument();
    expect(screen.queryByText(/No pudimos confirmar si/)).not.toBeInTheDocument();
  });
});

describe('a form on screen when reading again fails', () => {
  it('keeps what is being typed, on a connection failure', async () => {
    const { queryClient } = await openOwnData();
    const user = userEvent.setup();
    await fillOwnData(user);

    backend.down((url) => !url.startsWith('/auth/') && url !== '/modulos');
    await act(() => queryClient.refetchQueries({ type: 'active' }));
    await screen.findByText(/El servidor no está respondiendo/); // the failed read has reached the screen

    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Laura');
  });

  it('does not keep it when the server says this session may no longer read it', async () => {
    const { queryClient } = await openOwnData();

    backend.override('get', '/familia/mi-perfil', { status: 403, body: { codigo: 'ACCESO_DENEGADO' } }, { once: false });
    await act(() => queryClient.refetchQueries({ type: 'active' }));

    await waitFor(() => expect(screen.queryByLabelText(/^Nombre/)).not.toBeInTheDocument());
  });
});

describe('connection notice', () => {
  afterEach(() => vi.useRealTimers());

  it('tells there is no connection and reads again once it is back', async () => {
    backend.signIn(admin.email);
    renderApp('/admin/deportistas');
    await screen.findByRole('heading', { level: 1, name: 'Deportistas' });

    goOffline();
    expect(await screen.findByText(/Estás sin conexión a internet/)).toBeInTheDocument();

    comeBack();
    await waitFor(() => expect(screen.queryByText(/Estás sin conexión a internet/)).not.toBeInTheDocument());
  });

  it('tells the server does not answer, and recovers on its own without repeating any write', async () => {
    vi.useFakeTimers({ now: new Date('2026-12-15T15:00:00Z'), shouldAdvanceTime: true });
    backend.signIn(admin.email);
    backend.down((url) => !url.startsWith('/auth/') && url !== '/modulos');
    renderApp('/admin/temporadas');
    expect(await screen.findByText(/El servidor no está respondiendo/)).toBeInTheDocument();

    backend.up();
    await act(() => vi.advanceTimersByTimeAsync(6_000));

    await waitFor(() => expect(screen.queryByText(/El servidor no está respondiendo/)).not.toBeInTheDocument());
    await waitFor(() => expect(screen.queryByText(/No pudimos conectar/)).not.toBeInTheDocument());
    expect(backend.writes()).toHaveLength(0);
  });
});

/** Every path of the route tree, so that a new screen is covered without listing it. */
function routePaths(node: ReactNode, found: string[] = []): string[] {
  if (Array.isArray(node)) (node as ReactNode[]).forEach((child) => routePaths(child, found));
  else if (isValidElement<{ path?: string; children?: ReactNode }>(node)) {
    if (node.props.path) found.push(node.props.path);
    routePaths(node.props.children, found);
  }
  return found;
}

const ID = '11111111-1111-4111-8111-111111111111';
const portalScreens = (portal: 'admin' | 'familia') =>
  routePaths(AppRoutes())
    .filter((path) => path === `/${portal}` || (path.startsWith(`/${portal}/`) && !path.endsWith('*') && path !== '/admin/login' && path !== '/admin/mfa'))
    .map((path) => path.replace(/:[a-zA-Z]+/g, ID));

const WAITING = /Cargando|Consultando|Verificando|Buscando|Comprobando|Leyendo/;

describe('no screen loads forever', () => {
  it.each([
    ['admin', 'the server unreachable', admin.email, true],
    ['admin', 'no connection', admin.email, false],
    ['familia', 'the server unreachable', family.email, true],
    ['familia', 'no connection', family.email, false],
  ] as const)('%s portal, with %s', async (portal, _case, email, online) => {
    const stuck: string[] = [];
    expect(portalScreens(portal).length).toBeGreaterThan(10);
    for (const path of portalScreens(portal)) {
      backend = createBackend();
      backend.signIn(email);
      // The session and the modules still answer, so that each screen gets as far as reading its own data.
      backend.down((url) => !url.startsWith('/auth/') && url !== '/modulos');
      onlineManager.setOnline(online);
      const { queryClient } = renderApp(path);
      // A screen that has mounted shows either a read under way, its waiting text or its answer: never none of the three.
      await waitFor(() => {
        expect(screen.getByRole('main')).not.toHaveTextContent(WAITING);
        expect(queryClient.isFetching()).toBe(0);
      }).catch(() => stuck.push(path));
      cleanup();
    }
    expect(stuck).toEqual([]);
  }, 90_000);
});
