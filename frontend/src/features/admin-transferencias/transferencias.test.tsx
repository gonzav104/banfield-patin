import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts mirrors the summary and the transfer marks). The real rules are covered by
// TransferenciaFederacionHttpDbTest (U22-7b); the real-backend E2E of the screens is T5-7.
let backend: FakeBackend;
let dni = 44_000_000;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterEach(() => {
  cleanup();
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

function athleteIn(seasonId: string, nombre: string, apellido: string) {
  dni += 1;
  const athlete = backend.addAdminAthlete({ nombre, apellido, dni: String(dni) });
  backend.addSportsRow(athlete.id, seasonId, { categoria: 'Mayores' });
  return athlete;
}

async function open(seasonId: string) {
  backend.signIn('marcos@example.com');
  renderApp(`/admin/temporadas/${seasonId}/transferencias`);
  await screen.findByRole('heading', { name: 'Transferencias a la federación' });
}

const posts = () => backend.requests.filter((r) => r.method === 'post' && /transferencia-federacion/.test(r.url));

describe('economic summary and transfers (mock backend)', () => {
  it('shows the totals the server computed and one row per license, without inventing figures', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const bruno = athleteIn(season.id, 'Bruno', 'Beta');
    const paid = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addTransfer(paid.id);
    backend.addLicense({ deportistaId: bruno.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    await open(season.id);
    const totals = await screen.findByLabelText('Totales de la temporada');
    expect(within(totals).getByText('Recaudado').nextSibling).toHaveTextContent(/15\.000,00/);
    expect(within(totals).getByText('Pendiente de cobro').nextSibling).toHaveTextContent(/15\.000,00/);
    expect(within(totals).getByText('Transferido a la federación').nextSibling).toHaveTextContent(/15\.000,00/);
    expect(within(totals).getByText('Pendiente de transferir').nextSibling).toHaveTextContent(/0,00/);
    expect(screen.getByText('2 licencias')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Alfa, Ana' })).toBeInTheDocument();
    expect(screen.getByText('Transferida', { selector: 'span' })).toBeInTheDocument();
    expect(screen.getByText('Cobro pendiente', { selector: 'span' })).toBeInTheDocument();
  });

  it('shows the amount of an unpaid change request apart: not added to what is owed and not hidden', async () => {
    const season = backend.addSeason(2027, true);
    const bruno = athleteIn(season.id, 'Bruno', 'Beta');
    const current = backend.addLicense({ deportistaId: bruno.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    backend.addLicense({ deportistaId: bruno.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', reemplazaA: current.id });
    await open(season.id);
    const totals = await screen.findByLabelText('Totales de la temporada');
    expect(within(totals).getByText('Pendiente de cobro').nextSibling).toHaveTextContent(/15\.000,00/); // the current license only
    const change = screen.getByLabelText('Cambios de licencia pendientes de cobro');
    expect(within(change).getByText('Cambio a Nacional pendiente de cobro').nextSibling).toHaveTextContent(/42\.000,50/); // the change, apart
    expect(within(change).getByText(/No se suma a «Pendiente de cobro»/)).toBeInTheDocument();
    expect(screen.getByText('2 licencias')).toBeInTheDocument();
    expect(screen.getAllByText('Cobro pendiente', { selector: 'span' })).toHaveLength(2);
  });

  it('registers a transfer for a paid license with its date and note, then shows it as transferred', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog', { name: 'Registrar la transferencia a la federación' });
    await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
    expect(await within(dialog).findByText('Indicá la fecha de la transferencia.')).toBeInTheDocument();
    expect(posts()).toHaveLength(0);
    fireEvent.change(within(dialog).getByLabelText('Fecha de la transferencia'), { target: { value: '2026-03-05' } });
    await user.type(within(dialog).getByLabelText('Nota (opcional)'), 'Carpeta marzo');
    await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(posts()[0]!.body).toEqual({ fechaTransferencia: '2026-03-05', nota: 'Carpeta marzo' });
    expect(await screen.findByText('Transferida', { selector: 'span' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Anular transferencia: Alfa, Ana' })).toBeInTheDocument();
  });

  it('annuls a transfer with the revision it showed and a reason, and offers to register again', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const license = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addTransfer(license.id);
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Anular transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog', { name: 'Anular la transferencia' });
    await user.click(within(dialog).getByRole('button', { name: 'Anular transferencia' }));
    expect(await within(dialog).findByText('Escribí el motivo de la anulación.')).toBeInTheDocument();
    expect(posts()).toHaveLength(0);
    await user.type(within(dialog).getByLabelText('Motivo de la anulación'), 'Fecha equivocada');
    await user.click(within(dialog).getByRole('button', { name: 'Anular transferencia' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(posts()[0]!.body).toEqual({ versionEsperada: '0', motivo: 'Fecha equivocada' });
    expect(await screen.findByRole('button', { name: 'Registrar transferencia: Alfa, Ana' })).toBeInTheDocument();
  });

  it('explains a conflict with fixed text and shows what the server has', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const license = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addTransfer(license.id);
    await open(season.id);
    backend.override('post', `/admin/deportistas/${ana.id}/temporadas/${season.id}/licencias/${license.id}/transferencia-federacion/${backend.transferIdOf(license.id)}/anulacion`,
      { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'detalle interno' } }, { once: true });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Anular transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo de la anulación'), 'Error');
    await user.click(within(dialog).getByRole('button', { name: 'Anular transferencia' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Otro administrador cambió esta transferencia.');
    expect(alert).not.toHaveTextContent('detalle interno');
  });

  it('keeps the draft of one license while another one is saved', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const bruno = athleteIn(season.id, 'Bruno', 'Beta');
    const paid = { temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' } as const;
    const first = backend.addLicense({ ...paid, deportistaId: ana.id });
    backend.addLicense({ ...paid, deportistaId: bruno.id });
    backend.override('post', `/admin/deportistas/${ana.id}/temporadas/${season.id}/licencias/${first.id}/transferencia-federacion`, 'network', { once: true });
    await open(season.id);
    const user = userEvent.setup();
    for (const name of ['Alfa, Ana', 'Beta, Bruno']) {
      await user.click(await screen.findByRole('button', { name: `Registrar transferencia: ${name}` }));
      const dialog = await screen.findByRole('dialog');
      expect(within(dialog).getByLabelText('Nota (opcional)')).toHaveValue('');
      fireEvent.change(within(dialog).getByLabelText('Fecha de la transferencia'), { target: { value: '2026-03-05' } });
      await user.type(within(dialog).getByLabelText('Nota (opcional)'), `Nota de ${name}`);
      await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    }
    await user.click(screen.getByRole('button', { name: 'Registrar transferencia: Alfa, Ana' }));
    expect(within(await screen.findByRole('dialog')).getByLabelText('Nota (opcional)')).toHaveValue('Nota de Alfa, Ana');
  });

  it('takes the amounts away when the server stops allowing this session to read them', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const license = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addTransfer(license.id);
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Anular transferencia: Alfa, Ana' }));
    backend.override('get', `/admin/temporadas/${season.id}/transferencias-federacion`, { status: 403, body: { codigo: 'ACCESO_DENEGADO', mensaje: 'x' } });
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo de la anulación'), 'Error');
    await user.click(within(dialog).getByRole('button', { name: 'Anular transferencia' }));
    expect(await screen.findByText('No tenés permiso para ver las transferencias.')).toBeInTheDocument();
    expect(screen.queryByText('Recaudado')).not.toBeInTheDocument();
  });

  it('filters by state without another request', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const bruno = athleteIn(season.id, 'Bruno', 'Beta');
    backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addLicense({ deportistaId: bruno.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    await open(season.id);
    await screen.findByText('2 licencias');
    const before = backend.requests.length;
    await userEvent.setup().selectOptions(screen.getByLabelText('Estado'), 'COBRO_PENDIENTE');
    expect(screen.getByText('1 licencia')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Alfa, Ana' })).not.toBeInTheDocument();
    expect(backend.requests.length).toBe(before);
  });

  it('keeps the filter and the panel left behind while going to a license and back', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const bruno = athleteIn(season.id, 'Bruno', 'Beta');
    backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addLicense({ deportistaId: bruno.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    backend.signIn('marcos@example.com');
    renderApp('/admin/empadronamiento?estado=SIN_TERMINAR');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('link', { name: 'Resumen económico y transferencias' }));
    await user.selectOptions(await screen.findByLabelText('Estado'), 'TRANSFERENCIA_PENDIENTE');
    await user.click(screen.getByRole('link', { name: 'Alfa, Ana' }));
    await user.click(await screen.findByRole('link', { name: 'Volver a las transferencias' }));
    expect(await screen.findByLabelText('Estado')).toHaveValue('TRANSFERENCIA_PENDIENTE');
    expect(screen.queryByRole('heading', { name: 'Beta, Bruno' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'Volver al panel de empadronamiento' }));
    expect(await screen.findByRole('button', { name: /^Sin terminar/ })).toHaveAttribute('aria-pressed', 'true');
  });

  it('names the license in the dialog and refuses a date before its payment without asking the server', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-10' });
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('Alfa, Ana');
    expect(dialog).toHaveTextContent(/Licencia Federativa · \$\s?15\.000,00/);
    fireEvent.change(within(dialog).getByLabelText('Fecha de la transferencia'), { target: { value: '2026-03-09' } });
    await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
    expect(within(dialog).getByRole('alert')).toHaveTextContent('La transferencia no puede ser anterior al pago, registrado el 10 mar 2026.');
    expect(posts()).toHaveLength(0);
  });

  it('keeps the dialog and what was typed when the server refuses, and saves it on the next attempt', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const license = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.override('post', `/admin/deportistas/${ana.id}/temporadas/${season.id}/licencias/${license.id}/transferencia-federacion`,
      { status: 409, body: { codigo: 'CONFLICTO_CONCURRENCIA', mensaje: 'detalle interno' } }, { once: true });
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Fecha de la transferencia'), { target: { value: '2026-03-05' } });
    await user.type(within(dialog).getByLabelText('Nota (opcional)'), 'Carpeta marzo');
    await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Otra operación estaba modificando la licencia.');
    expect(within(dialog).getByLabelText('Nota (opcional)')).toHaveValue('Carpeta marzo');
    await user.click(within(dialog).getByRole('button', { name: 'Registrar transferencia' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(posts().at(-1)!.body).toEqual({ fechaTransferencia: '2026-03-05', nota: 'Carpeta marzo' });
    expect(screen.getByText('Transferencia registrada.')).toBeInTheDocument();
  });

  it('shows what the server has after an uncertain answer and gives the typed text back on reopening, even if the reading fails too', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    const license = backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addTransfer(license.id);
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Anular transferencia: Alfa, Ana' }));
    backend.override('post', `/admin/deportistas/${ana.id}/temporadas/${season.id}/licencias/${license.id}/transferencia-federacion/${backend.transferIdOf(license.id)}/anulacion`, 'network', { once: true });
    backend.override('get', `/admin/temporadas/${season.id}/transferencias-federacion`, 'network', { once: true });
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo de la anulación'), 'Fecha equivocada');
    await user.click(within(dialog).getByRole('button', { name: 'Anular transferencia' }));
    // Nothing was read back: the screen says so and does not offer to act on what may be old.
    const retry = await screen.findByRole('button', { name: 'Reintentar' });
    expect(screen.getByRole('alert')).toHaveTextContent('lo que se ve puede estar desactualizado');
    expect(screen.getByRole('button', { name: 'Anular transferencia: Alfa, Ana' })).toBeDisabled();
    await user.click(retry);
    expect(await screen.findByText(/No pudimos confirmar si el cambio se guardó/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Anular transferencia: Alfa, Ana' }));
    expect(within(await screen.findByRole('dialog')).getByLabelText('Motivo de la anulación')).toHaveValue('Fecha equivocada');
  });

  it('shows an empty state, a calm not-found for an unknown season, and is reachable from the panel', async () => {
    const season = backend.addSeason(2027, true);
    await open(season.id);
    expect(await screen.findByRole('heading', { name: 'Todavía no hay licencias registradas en esta temporada' })).toBeInTheDocument();
    cleanup();
    renderApp('/admin/empadronamiento');
    await userEvent.setup().click(await screen.findByRole('link', { name: 'Resumen económico y transferencias' }));
    expect(await screen.findByRole('heading', { name: 'Transferencias a la federación' })).toBeInTheDocument();
    cleanup();
    renderApp('/admin/temporadas/no-existe/transferencias');
    expect(await screen.findByRole('heading', { name: 'No encontramos esta temporada' })).toBeInTheDocument();
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving what was typed in a transfer, also after the dialog is closed over an unconfirmed save', async () => {
    const season = backend.addSeason(2027, true);
    const ana = athleteIn(season.id, 'Ana', 'Alfa');
    backend.addLicense({ deportistaId: ana.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    await open(season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar transferencia: Alfa, Ana' }));
    const dialog = await screen.findByRole('dialog');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(within(dialog).getByRole('textbox'), 'Lote uno');
    expect(dialog).toContainElement(await tryToLeave(user));
  });
});
