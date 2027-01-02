import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend, FakeLicense } from '@/test/fakeBackend';
import { anotherAdminSignsIn, createBackend, renderApp } from '@/test/render';

// MOCK backend (see src/test/fakeBackend.ts, which mirrors the license routes of LicenciaAdminController). The same rules against
// the real backend are covered by LicenciaHttpDbTest (U22-3); the real-backend E2E of the screens is T5-7.
let backend: FakeBackend;
let dni = 42_000_000;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  // jsdom has no top layer; real modal focus, Escape and keyboard behavior are checked in Playwright (T5-7).
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterEach(() => {
  cleanup();
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

function setup(licenses: (ids: { deportistaId: string; temporadaId: string }) => Partial<FakeLicense>[] = () => []) {
  dni += 1;
  const season = backend.addSeason(2027, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: String(dni) });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  const ids = { deportistaId: athlete.id, temporadaId: season.id };
  const created = licenses(ids).map((l) => backend.addLicense({ ...ids, ...l }));
  return { season, athlete, created };
}

const writes = () => backend.requests.filter((r) => r.method === 'post' && /licencias/.test(r.url));

async function openPage(athleteId: string, seasonId: string) {
  backend.signIn('marcos@example.com');
  renderApp(`/admin/deportistas/${athleteId}/temporadas/${seasonId}/licencias`);
  await screen.findByRole('heading', { name: 'Alfa, Ana' });
}

describe('licenses page: access and absence', () => {
  it('sends anonymous visitors to the admin login without requesting anything', async () => {
    const { season, athlete } = setup();
    renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias`);
    expect(await screen.findByRole('heading', { name: 'Acceso administrativo' })).toBeInTheDocument();
    expect(backend.requests.filter((r) => /licencias/.test(r.url))).toHaveLength(0);
  });

  it('shows a calm not-found screen for an athlete that does not exist', async () => {
    const { season } = setup();
    backend.signIn('marcos@example.com');
    renderApp(`/admin/deportistas/no-existe/temporadas/${season.id}/licencias`);
    expect(await screen.findByRole('heading', { name: 'No encontramos este deportista o esta temporada' })).toBeInTheDocument();
  });
});

describe('licenses page (mock backend)', () => {
  it('registers the license the coach decided, with the frozen amount, and then offers the change to Nacional', async () => {
    const { season, athlete } = setup();
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    expect(await screen.findByRole('heading', { name: 'Todavía no tiene licencia en esta temporada' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Registrar licencia' }));
    expect(await screen.findByRole('heading', { name: 'Licencia Federativa' })).toBeInTheDocument();
    expect(writes().at(-1)!.body).toEqual({ tipo: 'FEDERATIVA' });
    expect(screen.getByText(/15\.000,00/, { selector: 'dd' })).toBeInTheDocument();
    expect(screen.getByText('Sin pago registrado')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Todavía no tiene licencia en esta temporada' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Solicitar cambio a Nacional' })).toBeInTheDocument();
  });

  it('can register a Nacional license directly', async () => {
    const { season, athlete } = setup();
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Tipo de licencia'), 'NACIONAL');
    await user.click(screen.getByRole('button', { name: 'Registrar licencia' }));
    expect(await screen.findByRole('heading', { name: 'Licencia Nacional' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Solicitar cambio a Nacional' })).not.toBeInTheDocument();
  });

  it('walks a license through request, observation, resubmission and approval with the revision it shows', async () => {
    const { season, athlete } = setup(() => [{ tipo: 'FEDERATIVA' }]);
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Solicitar a la federación' }));
    await waitFor(() => expect(screen.getByText('Solicitada')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'SOLICITAR', versionEsperada: '0' });
    await user.click(screen.getByRole('button', { name: 'Registrar observación' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Escribí la observación.');
    await user.type(screen.getByLabelText(/Observación/), 'Falta la firma');
    await user.click(screen.getByRole('button', { name: 'Registrar observación' }));
    await waitFor(() => expect(screen.getByText('Observada')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'OBSERVAR', versionEsperada: '1', observacion: 'Falta la firma' });
    await user.click(screen.getByRole('button', { name: 'Reenviar la solicitud' }));
    await waitFor(() => expect(screen.getByText('Solicitada')).toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: 'Registrar aprobación' }));
    await waitFor(() => expect(screen.getByText('Aprobada')).toBeInTheDocument());
    expect(screen.queryByRole('button', { name: /Solicitar a la federación|Registrar aprobación/ })).not.toBeInTheDocument();
  });

  it('asks for a Federativa → Nacional change and shows it as pending while the Federativa stays current', async () => {
    const { season, athlete } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' }]);
    await openPage(athlete.id, season.id);
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Solicitar cambio a Nacional' }));
    const cards = await screen.findAllByRole('listitem');
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Licencia Nacional' })).toBeInTheDocument());
    expect(cards.length).toBeGreaterThan(0);
    expect(screen.getByText('Cambio pendiente')).toBeInTheDocument();
    expect(screen.getByText(/Reemplaza a la licencia Federativa vigente/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Solicitar cambio a Nacional' })).not.toBeInTheDocument();
    expect(screen.getByText('Para hacerlo efectivo, la licencia Nacional tiene que estar aprobada.')).toBeInTheDocument();
  });

  it('cancels a pending change request with its reason and keeps the cancelled one in the history', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA' }]);
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', reemplazaA: created[0]!.id });
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Cancelar la solicitud de cambio' }));
    const dialog = await screen.findByRole('dialog', { name: 'Cancelar la solicitud de cambio' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar la solicitud' }));
    expect(await within(dialog).findByText('Escribí el motivo de la cancelación.')).toBeInTheDocument();
    expect(writes()).toHaveLength(0);
    await user.type(within(dialog).getByLabelText('Motivo de la cancelación'), 'Cambió de idea');
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar la solicitud' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ versionEsperada: '0', motivo: 'Cambió de idea', confirmacion: true });
    const pastRegion = screen.getByRole('region', { name: 'Anteriores y canceladas' });
    expect(within(pastRegion).getAllByRole('heading', { level: 3 })).toHaveLength(1);
    expect(pastRegion).toHaveTextContent('Cancelada');
    expect(screen.getByRole('button', { name: 'Solicitar cambio a Nacional' })).toBeInTheDocument();
  });

  it('makes the change effective only when approved and paid, after a confirmation, and keeps the replaced license', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' }]);
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', estado: 'APROBADA', reemplazaA: created[0]!.id, pagoFecha: '2026-03-02' });
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Hacer efectivo el cambio' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hacer efectivo el cambio a Nacional' });
    expect(writes()).toHaveLength(0);
    await user.click(within(dialog).getByRole('button', { name: 'Hacer efectivo el cambio' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ versionEsperada: '0' });
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Licencia Nacional' })).toBeInTheDocument());
    const past = within(screen.getByRole('region', { name: 'Anteriores y canceladas' })).getAllByRole('listitem');
    expect(past[0]).toHaveTextContent('Licencia Federativa');
    expect(past[0]).toHaveTextContent('Reemplazada');
    expect(past[0]).toHaveTextContent('Pago completo registrado');
  });

  it('keeps «make effective» disabled while the new license has no payment', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' }]);
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', estado: 'APROBADA', reemplazaA: created[0]!.id });
    await openPage(athlete.id, season.id);
    expect(await screen.findByRole('button', { name: 'Hacer efectivo el cambio' })).toBeDisabled();
    expect(screen.getByText('Para hacerlo efectivo, la licencia Nacional necesita su pago completo registrado.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancelar la solicitud de cambio' })).not.toBeInTheDocument();
  });

  it('refreshes from the server and explains a revision conflict', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA' }]);
    await openPage(athlete.id, season.id);
    created[0]!.version = 4; // another administrator wrote meanwhile
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Solicitar a la federación' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Otro administrador cambió la licencia.');
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Solicitar a la federación' }));
    await waitFor(() => expect(screen.getByText('Solicitada')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'SOLICITAR', versionEsperada: '4' });
  });

  it('keeps the dialog and the reason when the cancellation is refused', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA' }]);
    const change = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', reemplazaA: created[0]!.id });
    backend.override('post', `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias/${change.id}/cancelar`,
      { status: 409, body: { codigo: 'CONFLICTO_CONCURRENCIA', mensaje: 'detalle interno' } }, { once: true });
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Cancelar la solicitud de cambio' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar la solicitud' }));
    expect(screen.getAllByText('Escribí el motivo de la cancelación.')).toHaveLength(1);
    await user.type(within(dialog).getByLabelText('Motivo de la cancelación'), 'Cambió de idea');
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar la solicitud' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Otra operación estaba modificando la licencia.');
    expect(within(dialog).getByLabelText('Motivo de la cancelación')).toHaveValue('Cambió de idea');
  });

  it('never confirms a change over a license newer than the one shown when the dialog opened', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' }]);
    const change = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', estado: 'APROBADA', reemplazaA: created[0]!.id, pagoFecha: '2026-03-02' });
    backend.override('post', `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias/${change.id}/efectivizar`,
      { status: 409, body: { codigo: 'CONFLICTO_CONCURRENCIA', mensaje: 'x' } }, { once: true });
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Hacer efectivo el cambio' }));
    change.version = 5; // the other operation that was in progress
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Hacer efectivo el cambio' }));
    await within(dialog).findByText(/Otra operación estaba modificando la licencia/);
    await user.click(within(dialog).getByRole('button', { name: 'Hacer efectivo el cambio' }));
    expect(await screen.findByText(/Otro administrador cambió la licencia/)).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(writes().map((r) => (r.body as { versionEsperada: string }).versionEsperada)).toEqual(['0', '0']);
    expect(change.situacion).toBe('PENDIENTE_REEMPLAZO');
  });

  it('does not lose the observation typed when both the save and the reading after it fail', async () => {
    const { season, athlete, created } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'SOLICITADA' }]);
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    const url = `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias`;
    await user.type(await screen.findByLabelText(/^Observación/), 'Falta la firma');
    backend.override('post', `${url}/${created[0]!.id}/transicion`, 'network', { once: true });
    backend.override('get', url, 'network');
    await user.click(screen.getByRole('button', { name: 'Registrar observación' }));
    expect(await screen.findByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
    expect(screen.getByLabelText(/^Observación/)).toHaveValue('Falta la firma');
    expect(screen.getByRole('button', { name: 'Registrar observación' })).toBeDisabled();
  });

  it('leads to the tariffs when the amount is missing', async () => {
    const { season, athlete } = setup();
    backend.override('post', `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias`, { status: 409, body: { codigo: 'ARANCEL_NO_CONFIGURADO', mensaje: 'x' } }, { once: true });
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar licencia' }));
    await user.click(await screen.findByRole('link', { name: 'Configurar los aranceles de la temporada' }));
    expect(await screen.findByRole('heading', { name: 'Aranceles de licencias' })).toBeInTheDocument();
  });

  it('shows fixed texts for flag off and missing tariff, never the backend message', async () => {
    const { season, athlete } = setup();
    backend.signIn('marcos@example.com');
    const url = `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias`;
    backend.override('post', url, { status: 409, body: { codigo: 'ARANCEL_NO_CONFIGURADO', mensaje: 'detalle interno' } }, { once: true });
    backend.override('post', url, { status: 503, body: { codigo: 'EMPADRONAMIENTO_DESHABILITADO', mensaje: 'detalle interno' } }, { once: true });
    renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias`);
    await screen.findByRole('heading', { name: 'Alfa, Ana' });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar licencia' }));
    const first = await screen.findByRole('alert');
    expect(first).toHaveTextContent('Falta configurar el arancel de ese tipo de licencia para la temporada.');
    expect(first).not.toHaveTextContent('detalle interno');
    await user.click(screen.getByRole('button', { name: 'Registrar licencia' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('La gestión de licencias está deshabilitada en este momento.'));
  });

  it('is reachable from the ficha and its changes reach the panel', async () => {
    const { season, athlete } = setup(() => [{ tipo: 'FEDERATIVA' }]);
    backend.signIn('marcos@example.com');
    renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await userEvent.setup().click(await screen.findByRole('link', { name: 'Gestionar licencias de la temporada' }));
    expect(await screen.findByRole('heading', { name: 'Licencia Federativa' })).toBeInTheDocument();
  });
});

describe('licenses page with enrollment read only (M14)', () => {
  it('shows the registered licence and offers neither to register nor to change it', async () => {
    const { season, athlete } = setup(() => [{ tipo: 'FEDERATIVA' }]);
    backend.modules = { empadronamiento: 'CONSULTA' };
    await openPage(athlete.id, season.id);
    expect(await screen.findByRole('heading', { name: 'Licencia Federativa' })).toBeInTheDocument();
    expect(screen.getByText('El empadronamiento está deshabilitado. Podés consultar, pero no registrar cambios.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Registrar|Solicitar cambio|Anular/ })).not.toBeInTheDocument();
  });
});

describe('licenses page while another account reads its modules (M14)', () => {
  it('says it is checking while the register form is not offered yet', async () => {
    const { season, athlete } = setup();
    await openPage(athlete.id, season.id);
    await screen.findByRole('button', { name: 'Registrar licencia' });
    const modules = backend.hold('get', '/modulos');
    anotherAdminSignsIn(backend);
    expect(await screen.findByText('Comprobando qué funciones están disponibles…')).toBeInTheDocument();
    modules.release();
    expect(await screen.findByRole('button', { name: 'Registrar licencia' })).toBeInTheDocument();
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a typed federation observation', async () => {
    const { season, athlete } = setup(() => [{ tipo: 'FEDERATIVA', estado: 'SOLICITADA' }]);
    await openPage(athlete.id, season.id);
    const user = userEvent.setup();
    const box = await screen.findByLabelText(/Observación/);
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(box, 'Falta');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
