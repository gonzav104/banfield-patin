import { screen, waitFor, within } from '@testing-library/react';
import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { describe, expect, it } from 'vitest';
import { http } from '@/lib/http';
import { admin, createBackend, renderApp, SHELL_READS } from '@/test/render';

// M5: a refused read offers no retry (it cannot change the answer), and a lost connection is told as such.
const ID = '123e4567-e89b-42d3-a456-426614174000';
const season = `/admin/deportistas/${ID}/temporadas/${ID}`;
const SCREENS = [
  '/admin/familias', `/admin/familias/${ID}`, `/admin/familias/${ID}/tutores/nuevo`, `/admin/familias/${ID}/tutores/${ID}`,
  `/admin/familias/${ID}/tutores/${ID}/editar`, '/admin/deportistas', `/admin/deportistas/${ID}`, `/admin/deportistas/${ID}/editar`,
  `/admin/deportistas/${ID}/vinculos`, `/admin/deportistas/${ID}/responsables`, `/admin/deportistas/${ID}/temporadas`, `${season}/licencias`,
  `${season}/empadronamiento`, `${season}/presentacion-federativa/EMPADRONAMIENTO`, '/admin/temporadas', `/admin/temporadas/${ID}/transferencias`,
  `/admin/temporadas/${ID}/aranceles`, '/admin/documentos/pendientes', '/admin/tutores/por-verificar', '/admin/empadronamiento',
  '/admin/solicitudes-familiares',
];
const RETRY = { name: /Reintentar|Volver a intentar/ };

/** Every read of the screen fails; the session and the menu keep working. */
function failReads(how: 'refused' | 'offline') {
  createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  const real = http.defaults.adapter as AxiosAdapter;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    if ((config.method ?? 'get') !== 'get' || SHELL_READS.test(config.url ?? '')) return real(config);
    if (how === 'offline') return Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config));
    const response = { status: 403, statusText: '', data: { codigo: 'ACCESO_DENEGADO' }, headers: {}, config };
    return Promise.reject(new AxiosError('refused', 'ERR_BAD_REQUEST', config, null, response));
  };
}

async function alertsOf(path: string) {
  localStorage.clear();
  sessionStorage.clear();
  renderApp(path);
  // The session check has its own `main`: look the current one up until the screen shows the failure.
  await waitFor(() => expect(within(screen.getByRole('main')).queryAllByRole('alert').length).toBeGreaterThan(0));
  const main = screen.getByRole('main');
  return { main, text: within(main).getAllByRole('alert').map((alert) => alert.textContent).join(' ') };
}

describe('admin screens whose reads fail (M5)', () => {
  it.each(SCREENS)('a refusal offers no retry and keeps the title: %s', async (path) => {
    failReads('refused');
    const { main, text } = await alertsOf(path);
    expect(within(main).queryAllByRole('button', RETRY)).toHaveLength(0);
    expect(text).not.toMatch(/intent/i);
    expect(within(main).getByRole('heading', { level: 1 })).toBeInTheDocument();
  });

  it.each(SCREENS)('a lost connection is told and can be retried: %s', async (path) => {
    failReads('offline');
    const { main, text } = await alertsOf(path);
    expect(text).toContain('conectar con el servidor');
    expect(within(main).queryAllByRole('button', RETRY).length).toBeGreaterThan(0);
  });
});
