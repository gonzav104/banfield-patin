import { focusManager } from '@tanstack/react-query';
import { act, cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeAdultSeed, FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts mirrors the adult identity corrections of C5-4).
// Real-backend evidence lives in e2e/correcciones.real.spec.ts.
let backend: FakeBackend;
const api = '/familia/solicitudes/correcciones';
const portal = '/familia/correcciones';
const sent = (method: string) => backend.requests.filter((r) => r.method === method && r.url.startsWith(api));
const field = (name: string) => screen.getByLabelText(name);
const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));
const alta = (id: string) => `/familia/adultos/${id}/correccion`;
const NOT_ALLOWED = 'No se puede pedir esta corrección desde esta cuenta.';

const adult = (seed: Partial<FakeAdultSeed> = {}) =>
  backend.addAdult('familia-1', { nombre: 'Vera', apellido: 'Sosa', dni: '30111222', estado: 'VERIFICADO', ...seed });
const me = () => backend.userId(family.email);

async function openNew(id: string) {
  renderApp(alta(id));
  await screen.findByRole('button', { name: 'Enviar pedido' });
}

beforeEach(() => {
  backend = createBackend();
  backend.correctionsEnabled = true;
  backend.signIn(family.email);
});
afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

describe('entry points', () => {
  it('offers the correction in «Otros adultos» only for verified adults without an account', async () => {
    const vera = adult();
    adult({ nombre: 'Dora', estado: 'DECLARADO' });
    adult({ nombre: 'Oscar', estado: 'OBSERVADO' });
    adult({ nombre: 'Ciro', hasAccount: true });
    adult({ nombre: 'Mia', ownerUserId: me() });
    renderApp('/familia/adultos');
    const button = await screen.findByRole('button', { name: 'Pedir una corrección de Vera Sosa' });
    expect(screen.getAllByRole('button', { name: /Pedir una corrección/ })).toHaveLength(1);
    await userEvent.click(button);
    expect(screen.getByTestId('location')).toHaveTextContent(alta(vera.id));
    expect(await screen.findByRole('heading', { level: 1, name: 'Pedir una corrección de identidad' })).toBeVisible();
    expect(await screen.findByText('Vera Sosa')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Volver a Otros adultos' })).toHaveAttribute('href', '/familia/adultos');
  });

  it('offers it in «Mis datos» to the verified own profile and comes back there', async () => {
    const own = adult({ nombre: 'Mia', ownerUserId: me() });
    backend.setProfile(family.email, { tutorId: own.id, nombre: 'Mia', apellido: 'Sosa', estado: 'VERIFICADO' });
    renderApp('/familia/mis-datos');
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir una corrección de mis datos' }));
    expect(screen.getByTestId('location')).toHaveTextContent(alta(own.id));
    expect(await screen.findByRole('button', { name: 'Enviar pedido' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'Volver a Mis datos' })).toHaveAttribute('href', '/familia/mis-datos');
  });

  it('does not offer it in «Mis datos» while the profile is not verified', async () => {
    backend.setProfile(family.email, { tutorId: 'per-x', nombre: 'Mia', apellido: 'Sosa', estado: 'DECLARADO' });
    renderApp('/familia/mis-datos');
    expect(await screen.findByRole('heading', { name: 'Tus datos' })).toBeVisible();
    expect(screen.queryByRole('button', { name: /Pedir una corrección/ })).toBeNull();
  });

  it.each([
    ['not verified', { estado: 'DECLARADO' as const }],
    ['with another account', { hasAccount: true }],
  ])('shows no form for an adult %s', async (_, seed) => {
    const other = adult(seed);
    renderApp(alta(other.id));
    expect(await screen.findByText(NOT_ALLOWED)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Enviar pedido' })).toBeNull();
  });
});

describe('new request', () => {
  it('offers only name, surname and DNI, validates them and sends only what was typed', async () => {
    const vera = adult();
    await openNew(vera.id);
    expect(screen.queryByLabelText('CUIL (opcional)')).toBeNull();
    expect(screen.queryByLabelText('Fecha de nacimiento (opcional)')).toBeNull();
    await click('Enviar pedido');
    expect(await screen.findByText('Completá al menos un dato a corregir.')).toBeVisible();
    await userEvent.type(field('DNI (opcional)'), '12');
    await click('Enviar pedido');
    await waitFor(() => expect(field('DNI (opcional)')).toHaveAccessibleDescription(/entre 7 y 9 dígitos/));
    expect(sent('post')).toHaveLength(0);
    await userEvent.clear(field('DNI (opcional)'));
    await userEvent.type(field('DNI (opcional)'), '30.111.999');
    await userEvent.type(field('Nombre (opcional)'), 'Verónica');
    await click('Enviar pedido');

    expect(await screen.findByText('Recibimos tu pedido.')).toBeVisible();
    expect(sent('post')[0]!.body).toEqual({ tutorId: vera.id, tipo: 'CORRECCION_IDENTIDAD_ADULTO', identidad: { nombre: 'Verónica', dni: '30.111.999' } });
    expect(sent('post')[0]!.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(window.localStorage.length + window.sessionStorage.length).toBe(0);
    expect(screen.getByTestId('location').textContent).not.toMatch(/Ver|30/);

    await userEvent.click(screen.getByRole('link', { name: 'Ver estado del pedido' }));
    expect(await screen.findByText('En revisión')).toBeVisible();
    expect(screen.getByText('•••••999')).toBeVisible();
    expect(screen.getByText('Identidad de un adulto · Vera Sosa')).toBeVisible();
    expect(screen.queryByText(/CUIL/)).toBeNull();
  });

  it('keeps what was typed while the adults are read again, even if the adult stops being eligible', async () => {
    const vera = adult();
    await openNew(vera.id);
    await userEvent.type(field('Nombre (opcional)'), 'Verónica');
    vera.estado = 'DECLARADO';
    const reads = () => backend.requests.filter((r) => r.url === '/familia/tutores').length;
    const before = reads();
    await act(() => { focusManager.setFocused(false); focusManager.setFocused(true); return Promise.resolve(); });
    await waitFor(() => expect(reads()).toBeGreaterThan(before));
    expect(field('Nombre (opcional)')).toHaveValue('Verónica');
    await click('Enviar pedido');
    expect(await screen.findByText('No pudimos tomar el pedido para esta persona. Volvé a Otros adultos o a Mis datos.')).toBeVisible();
    expect(sent('post')).toHaveLength(1);
  });

  it('keeps the same key to retry an unconfirmed submission', async () => {
    const vera = adult();
    await openNew(vera.id);
    await userEvent.type(field('Apellido (opcional)'), 'Souza');
    backend.override('post', api, 'network', { once: true });
    await click('Enviar pedido');
    expect(await screen.findByText(/No pudimos confirmar el envío/)).toBeVisible();
    await click('Reintentar el mismo envío');
    await click('Confirmar reenvío');
    expect(await screen.findByText('Recibimos tu pedido.')).toBeVisible();
    expect(new Set(sent('post').map((r) => r.idempotencyKey)).size).toBe(1);
    expect(sent('post')).toHaveLength(2);
  });

  it('explains an open request of the same adult', async () => {
    const vera = adult();
    await openNew(vera.id);
    backend.override('post', api, { status: 409, body: { codigo: 'SOLICITUD_ABIERTA_DUPLICADA' } });
    await userEvent.type(field('Apellido (opcional)'), 'Souza');
    await click('Enviar pedido');
    expect(await screen.findByText(/Ya hay un pedido abierto de este tipo para esta persona/)).toBeVisible();
  });
});

describe('follow up', () => {
  async function seeded() {
    const vera = adult();
    await openNew(vera.id);
    await userEvent.type(field('DNI (opcional)'), '30111999');
    await click('Enviar pedido');
    await screen.findByText('Recibimos tu pedido.');
    const id = backend.corrections.at(-1)!.id;
    cleanup();
    return { vera, id };
  }

  it('lists it with the adult name and corrects it without showing the DNI again', async () => {
    const { id } = await seeded();
    renderApp(portal);
    await userEvent.click(await screen.findByRole('link', { name: /Identidad de un adulto · Vera Sosa/ }));
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir pedido' }));
    expect(screen.getByText(/Volvé a escribir el DNI que querés proponer/)).toBeVisible();
    expect(field('DNI (opcional)')).toHaveValue('');
    expect(screen.queryByLabelText('CUIL (opcional)')).toBeNull();
    await userEvent.type(field('Apellido (opcional)'), 'Souza');
    await click('Enviar corrección');
    expect(await screen.findByText('Enviamos la corrección al club.')).toBeVisible();
    expect(sent('put')[0]!.url).toBe(`${api}/${id}`);
    expect(sent('put')[0]!.body).toEqual({ identidad: { apellido: 'Souza' }, versionEsperada: '0' });
  });

  it('keeps the request without adult data, only to withdraw, when the adult is no longer eligible', async () => {
    const { vera, id } = await seeded();
    vera.activo = false;
    renderApp(portal);
    await userEvent.click(await screen.findByRole('link', { name: /Identidad de un adulto · Adulto no disponible/ }));
    expect(await screen.findByText('Los datos de este pedido ya no están disponibles.')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Corregir pedido' })).toBeNull();
    // Nothing about the adult anywhere on screen. The test's own address probe is left out of the text search because
    // the request id is random and may contain «999»; the address is checked on its own.
    expect(screen.queryByText(/Vera|999/, { ignore: 'script, style, [data-testid="location"]' })).toBeNull();
    expect(screen.getByTestId('location')).toHaveTextContent(`${portal}/${id}`);
    expect(screen.getByTestId('location').textContent).not.toContain('Vera');
    await click('Retirar pedido');
    await click('Sí, retirar pedido');
    expect(await screen.findByText('Retiramos el pedido.')).toBeVisible();
    expect(sent('delete')[0]!.url).toBe(`${api}/${id}?versionEsperada=0`);
  });
});
