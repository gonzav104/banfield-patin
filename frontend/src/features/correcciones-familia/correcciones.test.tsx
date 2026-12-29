import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';
import { focusManager } from '@tanstack/react-query';
import { act, cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts mirrors /api/familia/solicitudes/correcciones).
// Real-backend evidence lives in e2e/correcciones.real.spec.ts.
let backend: FakeBackend;
const api = '/familia/solicitudes/correcciones';
const portal = '/familia/correcciones';
const sent = (method: string) => backend.requests.filter((r) => r.method === method && r.url.startsWith(api));
const NOT_YET = 'Las solicitudes de corrección todavía no están disponibles.';
const UNCERTAIN = /No pudimos confirmar el envío/;

function own(extra: { shared?: boolean } = {}) {
  const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad: 9, activo: true, vigente: null });
  backend.linkAthlete('familia-1', athlete.id);
  backend.setAthleteContact(athlete.id, { domicilio: 'Calle Uno 1', localidad: 'Lanus' });
  if (extra.shared) {
    backend.addPortalFamily('familia-2', 'Familia Ajena');
    backend.linkAthlete('familia-2', athlete.id);
  }
  return athlete;
}
const newPath = (id: string, kind: 'identidad' | 'contacto') => `/familia/deportistas/${id}/correccion/${kind}`;
const field = (name: string) => screen.getByLabelText(name);
const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));
const send = () => click('Enviar pedido');

async function openNew(id: string, kind: 'identidad' | 'contacto' = 'identidad') {
  renderApp(newPath(id, kind));
  await screen.findByRole('button', { name: 'Enviar pedido' });
}
function seed(athleteId: string, tipo: 'CORRECCION_IDENTIDAD' | 'CORRECCION_CONTACTO', datos: Record<string, string>, familiaId = 'familia-1') {
  const id = crypto.randomUUID();
  backend.corrections.push({ id, familiaId, deportistaId: athleteId, tipo, estado: 'PENDIENTE', version: 0, creadaEn: '2026-03-01T12:00:00Z', actualizadaEn: '2026-03-01T12:00:00Z', datos });
  return id;
}

beforeEach(() => {
  backend = createBackend();
  backend.correctionsEnabled = true;
  backend.signIn(family.email);
});
afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

describe('entry points', () => {
  it('offers the identity correction from the athlete sheet and the request list from the family home', async () => {
    const athlete = own();
    renderApp(`/familia/deportistas/${athlete.id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir una corrección' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Pedir una corrección de identidad' })).toBeVisible();
    expect(await screen.findByText('Ana Paz')).toBeVisible();
    cleanup();
    renderApp('/familia');
    await userEvent.click(await screen.findByRole('link', { name: 'Ver solicitudes de corrección' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Solicitudes de corrección' })).toBeVisible();
  });

  it.each([
    ['shared athlete', { shared: true }, true, true],
    ['exclusive athlete, direct edit available', {}, true, false],
    ['shared athlete with the direct edit switched off', { shared: true }, false, true],
    ['exclusive athlete with the direct edit switched off', {}, false, true],
  ])('offers the contact correction only when the direct edit is not available: %s', async (_, extra, enabled, offered) => {
    backend.contactEnabled = enabled;
    const athlete = own(extra);
    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await screen.findByRole('region', { name: 'Datos de contacto' });
    await userEvent.click(within(region).getByRole('button', { name: 'Ver datos de contacto' }));
    await within(region).findByText('Calle Uno 1');
    expect(region.textContent).not.toMatch(/otra familia|comparti|Ajena/i);
    const button = within(region).queryByRole('button', { name: 'Pedir una corrección de contacto' });
    if (!offered) return expect(button).toBeNull();
    await userEvent.click(button!);
    expect(screen.getByTestId('location')).toHaveTextContent(newPath(athlete.id, 'contacto'));
  });

  it('shows no contact form while the data can be edited directly', async () => {
    const athlete = own();
    renderApp(newPath(athlete.id, 'contacto'));
    const sheet = await screen.findByRole('link', { name: 'ficha del deportista' });
    expect(sheet.closest('[role=status]')).toHaveTextContent('Podés cambiar estos datos desde la ficha del deportista.');
    expect(sheet).toHaveAttribute('href', expect.stringMatching(/^\/familia\/deportistas\//));
    expect(screen.queryByRole('button', { name: 'Enviar pedido' })).toBeNull();
  });
});

describe('new request', () => {
  it('keeps what was typed while a failed availability read is retried on focus', async () => {
    const athlete = own();
    const availability = `${api}?page=0&size=20`;
    backend.override('get', availability, 'network');
    await openNew(athlete.id);
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    const retry = backend.hold('get', availability);
    await act(() => { focusManager.setFocused(false); focusManager.setFocused(true); return Promise.resolve(); });
    await waitFor(() => expect(sent('get').filter((r) => r.url === availability)).toHaveLength(2));
    expect(screen.queryByRole('button', { name: 'Enviar pedido' })).not.toBeNull();
    expect(field('Nombre (opcional)')).toHaveValue('Anita');
    await act(() => { retry.release(); return Promise.resolve(); });
  });

  it('shows each identity error beside its field, asks for at least one value and sends only what was typed', async () => {
    const athlete = own();
    await openNew(athlete.id);
    await send();
    expect(await screen.findByText('Completá al menos un dato a corregir.')).toBeVisible();
    await userEvent.type(field('DNI (opcional)'), '12');
    await userEvent.type(field('CUIL (opcional)'), '20-1');
    fireEvent.change(field('Fecha de nacimiento (opcional)'), { target: { value: '0213-05-04' } });
    await send();
    await waitFor(() => expect(field('DNI (opcional)')).toHaveAccessibleDescription(/El DNI debe tener entre 7 y 9 dígitos/));
    expect(field('CUIL (opcional)')).toHaveAccessibleDescription(/dígito verificador/);
    expect(field('Fecha de nacimiento (opcional)')).toHaveAccessibleDescription(/desde 1900/);
    expect(sent('post')).toHaveLength(0);

    fireEvent.change(field('Fecha de nacimiento (opcional)'), { target: { value: '' } });
    await userEvent.clear(field('DNI (opcional)'));
    await userEvent.type(field('DNI (opcional)'), '45.123.451');
    await userEvent.clear(field('CUIL (opcional)'));
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    await send();

    expect(await screen.findByText('Recibimos tu pedido.')).toBeVisible();
    expect(sent('post')).toHaveLength(1);
    expect(sent('post')[0]!.body).toEqual({ deportistaId: athlete.id, tipo: 'CORRECCION_IDENTIDAD', identidad: { nombre: 'Anita', dni: '45.123.451' } });
    expect(sent('post')[0]!.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(window.localStorage.length + window.sessionStorage.length).toBe(0);

    await userEvent.click(screen.getByRole('link', { name: 'Ver estado del pedido' }));
    expect(await screen.findByText('En revisión')).toBeVisible();
    expect(screen.getByText('•••••451')).toBeVisible();
    expect(screen.getByText('Anita')).toBeVisible();
  });

  it('starts the contact proposal from the current data, refuses it unchanged and sends the full replacement', async () => {
    const athlete = own({ shared: true });
    await openNew(athlete.id, 'contacto');
    expect(field('Domicilio (opcional)')).toHaveValue('Calle Uno 1');
    await send();
    expect(await screen.findByText('Cambiá al menos un dato antes de enviar.')).toBeVisible();
    expect(sent('post')).toHaveLength(0);
    await userEvent.clear(field('Localidad (opcional)'));
    await userEvent.type(field('Teléfono (opcional)'), '11 5555-0000');
    await send();
    expect(await screen.findByText('Recibimos tu pedido.')).toBeVisible();
    expect(sent('post')[0]!.body).toEqual({ deportistaId: athlete.id, tipo: 'CORRECCION_CONTACTO', contacto: { domicilio: 'Calle Uno 1', telefonoContacto: '11 5555-0000' } });
  });

  it('never retries by itself and repeats the same key only when the person confirms', async () => {
    const athlete = own();
    await openNew(athlete.id);
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    backend.override('post', api, 'lost');
    await send();
    expect(await screen.findByText(UNCERTAIN)).toBeVisible();
    expect(sent('post')).toHaveLength(1);
    await click('Reintentar el mismo envío');
    await click('Confirmar reenvío');
    expect(await screen.findByText('Recibimos tu pedido.')).toBeVisible();
    expect(sent('post')).toHaveLength(2);
    expect(sent('post')[1]!.idempotencyKey).toBe(sent('post')[0]!.idempotencyKey);
    expect(sent('post')[1]!.body).toEqual(sent('post')[0]!.body);
    expect(backend.corrections).toHaveLength(1);
    expect(window.localStorage.length + window.sessionStorage.length).toBe(0);
  });

  it('discards the pending key and the draft once the person leaves', async () => {
    const athlete = own();
    await openNew(athlete.id);
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    backend.override('post', api, 'network');
    await send();
    await screen.findByText(UNCERTAIN);
    await userEvent.click(screen.getByRole('link', { name: 'Volver a la ficha' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Descartar y salir' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir una corrección' }));
    expect(await screen.findByLabelText('Nombre (opcional)')).toHaveValue('');
    expect(screen.queryByRole('button', { name: 'Reintentar el mismo envío' })).toBeNull();
  });

  it('keeps the unconfirmed submission in memory while the session cannot be verified', async () => {
    const athlete = own();
    await openNew(athlete.id);
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    backend.override('post', api, 'network');
    await send();
    await screen.findByText(UNCERTAIN);
    backend.override('get', '/auth/me', { status: 401 }, { once: false });
    await click('Reintentar el mismo envío');
    await click('Confirmar reenvío');
    await screen.findByRole('button', { name: 'Volver a confirmar la sesión' });
    expect(sent('post')).toHaveLength(1);
    backend.clearOverrides();
    await click('Volver a confirmar la sesión');
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
    await click('Confirmar reenvío');
    await screen.findByText('Recibimos tu pedido.');
    expect(sent('post')[1]!.idempotencyKey).toBe(sent('post')[0]!.idempotencyKey);
  });

  it.each([
    ['SOLICITUD_ABIERTA_DUPLICADA', 409, /Ya tenés un pedido abierto/],
    ['TOPE_SOLICITUDES_ALCANZADO', 409, /varios pedidos en curso/],
    ['TOPE_CLAVES_IDEMPOTENTES_ALCANZADO', 429, /límite de envíos/],
    ['OPERACION_NO_REPETIBLE', 409, /ya se usó con otros datos/],
    ['CONFLICTO_CONCURRENCIA', 409, /cambio al mismo tiempo/],
    ['SOLICITUD_NO_ENCONTRADA', 404, /No pudimos tomar el pedido/],
    ['VALIDACION', 400, /Revisá los datos/],
  ])('explains %s with a fixed text that echoes nothing', async (codigo, status, text) => {
    const athlete = own();
    await openNew(athlete.id);
    await userEvent.type(field('Nombre (opcional)'), 'Anita');
    backend.override('post', api, { status, body: { codigo, mensaje: 'ECO-SERVIDOR', detalles: [{ campo: 'nombre', mensaje: 'ECO-CAMPO' }] } });
    await send();
    expect(await screen.findByText(text)).toBeVisible();
    expect(document.body.textContent).not.toMatch(/ECO-/);
    expect(screen.queryByRole('button', { name: 'Reintentar el mismo envío' })).toBeNull();
  });
});

describe('follow-up', () => {
  it('says neutrally that it is not available yet while the flag is off', async () => {
    const athlete = own();
    backend.correctionsEnabled = false;
    for (const path of [portal, `${portal}/${crypto.randomUUID()}`, newPath(athlete.id, 'identidad')]) {
      renderApp(path);
      expect(await screen.findByText(NOT_YET)).toBeVisible();
      expect(screen.queryByRole('button', { name: 'Enviar pedido' })).toBeNull();
      cleanup();
    }
  });

  it('lists only the own requests, in pages', async () => {
    const athlete = own();
    for (let i = 0; i < 21; i++) seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Anita' });
    backend.addPortalFamily('familia-2', 'Familia Ajena');
    seed(athlete.id, 'CORRECCION_CONTACTO', {}, 'familia-2');
    renderApp(portal);
    const list = await screen.findByRole('list', { name: 'Tus solicitudes de corrección' });
    expect(within(list).getAllByRole('link')).toHaveLength(20);
    expect(within(list).getAllByRole('link')[0]).toHaveTextContent(/En revisión.*Identidad.*Ana Paz/);
    expect(list).not.toHaveTextContent('Anita');
    await click('Siguiente');
    await waitFor(() => expect(within(screen.getByRole('list', { name: 'Tus solicitudes de corrección' })).getAllByRole('link')).toHaveLength(1));
  });

  it('shows the motive of an observed request and replaces the identity proposal, typing DNI and CUIL again', async () => {
    const athlete = own();
    const id = seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Anita', dni: '45123451', cuil: '27451234519' });
    backend.observeCorrection(id, 'DATOS_INCOMPLETOS', 'Revisá el apellido.');
    renderApp(`${portal}/${id}`);
    expect(await screen.findByText('Para corregir')).toBeVisible();
    expect(screen.getByText('Faltan datos para revisar el pedido.')).toBeVisible();
    expect(screen.getByText('Revisá el apellido.')).toBeVisible();
    expect(document.body.textContent).not.toMatch(/45123451|27451234519/);

    await click('Corregir pedido');
    expect(field('Nombre (opcional)')).toHaveValue('Anita');
    expect(field('DNI (opcional)')).toHaveValue('');
    expect(field('CUIL (opcional)')).toHaveValue('');
    expect(screen.getByText(/Volvé a escribir el DNI y el CUIL/)).toBeVisible();
    expect(field('DNI (opcional)')).toHaveAccessibleDescription(/•••••451.*se quita del pedido/);
    await userEvent.type(field('Apellido (opcional)'), 'Paz');
    await click('Enviar corrección');

    expect(await screen.findByText('Enviamos la corrección al club.')).toBeVisible();
    expect(sent('put')[0]!.body).toEqual({ identidad: { nombre: 'Anita', apellido: 'Paz' }, versionEsperada: '1' });
    expect(await screen.findByText('En revisión')).toBeVisible();
    expect(screen.queryByText('Revisá el apellido.')).toBeNull();
  });

  it('refuses to overwrite a request that changed meanwhile and reads it again', async () => {
    const athlete = own({ shared: true });
    const id = seed(athlete.id, 'CORRECCION_CONTACTO', { localidad: 'Temperley' });
    renderApp(`${portal}/${id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir pedido' }));
    expect(field('Localidad (opcional)')).toHaveValue('Temperley');
    backend.observeCorrection(id, 'CONTACTE_AL_CLUB', 'Pasá por la sede.');
    await click('Enviar corrección');
    expect(await screen.findByText(/El pedido cambió/)).toBeVisible();
    expect(await screen.findByText('Pasá por la sede.')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Enviar corrección' })).toBeNull();
    expect(sent('put')).toHaveLength(1);
  });

  it('does not repeat an unconfirmed change', async () => {
    const athlete = own({ shared: true });
    const id = seed(athlete.id, 'CORRECCION_CONTACTO', { localidad: 'Temperley' });
    renderApp(`${portal}/${id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir pedido' }));
    await userEvent.type(field('Partido (opcional)'), 'Lomas');
    backend.override('put', `${api}/${id}`, 'lost');
    await click('Enviar corrección');
    expect(await screen.findByText(/No pudimos confirmar el cambio/)).toBeVisible();
    expect(await screen.findByText('Lomas')).toBeVisible();
    expect(sent('put')).toHaveLength(1);
  });

  it('withdraws an open request only after confirming, with the revision shown', async () => {
    const athlete = own();
    const id = seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Anita' });
    renderApp(`${portal}/${id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Retirar pedido' }));
    expect(sent('delete')).toHaveLength(0);
    await click('Sí, retirar pedido');
    expect(await screen.findByText('Retiramos el pedido.')).toBeVisible();
    expect(await screen.findByText('Cancelada')).toBeVisible();
    expect(sent('delete')[0]!.url).toBe(`${api}/${id}?versionEsperada=0`);
    expect(screen.queryByRole('button', { name: 'Retirar pedido' })).toBeNull();
  });

  it('shows no athlete data once the link is gone, but still lets the family withdraw', async () => {
    const athlete = own();
    const id = seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Anita' });
    backend.revokeLink('familia-1', athlete.id);
    renderApp(`${portal}/${id}`);
    expect(await screen.findByText('Los datos de este pedido ya no están disponibles.')).toBeVisible();
    expect(document.body.textContent).not.toMatch(/Anita|Ana Paz/);
    expect(screen.queryByRole('button', { name: 'Corregir pedido' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Retirar pedido' })).toBeEnabled();
  });

  it('answers the same for a request of another family', async () => {
    const athlete = own();
    backend.addPortalFamily('familia-2', 'Familia Ajena');
    const id = seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Ajeno' }, 'familia-2');
    renderApp(`${portal}/${id}`);
    expect(await screen.findByText('No encontramos este pedido.')).toBeVisible();
    expect(document.body.textContent).not.toMatch(/Ajeno/);
  });
});

describe('request approved by the club (C5-3)', () => {
  it.each([
    ['CORRECCION_IDENTIDAD' as const, { nombre: 'Anita', dni: '46123456' }, 'Anita'],
    ['CORRECCION_CONTACTO' as const, { localidad: 'Temperley' }, 'Temperley'],
  ])('shows it as approved, with what was asked and nothing left to do: %s', async (tipo, datos, shown) => {
    const athlete = own();
    const id = seed(athlete.id, tipo, datos);
    backend.corrections[0]!.estado = 'APROBADA';
    renderApp(`${portal}/${id}`);
    expect(await screen.findByText('Aprobada')).toBeVisible();
    expect(screen.getByText(shown)).toBeVisible();
    expect(screen.queryByText('46123456')).toBeNull();
    expect(screen.queryByRole('button', { name: /Corregir pedido|Retirar pedido/ })).toBeNull();
  });
});

describe('unsaved changes of a correction request (M6)', () => {
  it('asks before going back throws away a correction of an observed request', async () => {
    const athlete = own();
    const id = seed(athlete.id, 'CORRECCION_IDENTIDAD', { nombre: 'Anita' });
    backend.observeCorrection(id, 'DATOS_INCOMPLETOS', 'Revisá el apellido.');
    renderApp(`${portal}/${id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir pedido' }));
    expect(warnsBeforeLeaving()).toBe(false);
    await userEvent.type(field('Nombre (opcional)'), ' María');
    expect(warnsBeforeLeaving()).toBe(true);
    await click('Volver sin cambiar');
    expect(unsavedPanel()).toBeInTheDocument();
    expect(field('Nombre (opcional)')).toHaveValue('Anita María');
  });

  it('warns once a correction was typed', async () => {
    await openNew(own().id);
    expect(warnsBeforeLeaving()).toBe(false);
    await userEvent.type(field('Nombre (opcional)'), 'Ana');
    expect(warnsBeforeLeaving()).toBe(true);
  });
});
