import { warnsBeforeLeaving, tryToLeave } from '@/test/unsaved';
import { cleanup, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts mirrors the tariff, receipt and payment routes). The real-backend rules are covered by
// ArancelHttpDbTest and the payment tests of U22-7a; the E2E of the screens against the real backend is T5-7.
let backend: FakeBackend;
let dni = 43_000_000;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.modules = { cargaDocumentos: 'ACTIVO' };
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterEach(() => {
  cleanup();
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

function setup() {
  dni += 1;
  const season = backend.addSeason(2027, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: String(dni) });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  return { season, athlete };
}

const pdf = (name = 'transferencia.pdf') => new File(['%PDF-1.4 fake receipt'], name, { type: 'application/pdf' });
const posts = (re: RegExp) => backend.requests.filter((r) => r.method === 'post' && re.test(r.url));

async function openLicenses(athleteId: string, seasonId: string) {
  backend.signIn('marcos@example.com');
  renderApp(`/admin/deportistas/${athleteId}/temporadas/${seasonId}/licencias`);
  await screen.findByRole('heading', { name: 'Alfa, Ana' });
}

describe('payment of a license (mock backend)', () => {
  it('uploads the receipt privately and then records the full payment with the receipt id', async () => {
    const { season, athlete } = setup();
    const license = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA' });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    expect(await screen.findByText('Sin pago registrado')).toBeInTheDocument();
    await user.upload(screen.getByLabelText(/Comprobante de pago/), pdf());
    expect(await screen.findByText('Archivo elegido: transferencia.pdf')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Fecha del pago'), { target: { value: '2026-12-01' } });
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    await waitFor(() => expect(screen.getByText(/Pago completo registrado el/)).toBeInTheDocument());
    const upload = posts(/comprobantes-pago$/);
    expect(upload).toHaveLength(1);
    expect(upload[0]!.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    const payment = posts(/\/pago$/);
    expect(payment).toHaveLength(1);
    expect(payment[0]!.body).toMatchObject({ fechaPago: '2026-12-01' });
    expect((payment[0]!.body as { comprobanteId: string }).comprobanteId).toMatch(/^rec-/);
    expect(backend.licensesOf(athlete.id, season.id)[0]!.pagoFecha).toBe('2026-12-01');
    expect(license.pagoFecha).toBe('2026-12-01');
    expect(screen.queryByRole('button', { name: 'Registrar el pago' })).not.toBeInTheDocument();
  });

  it('asks for the file and the date before sending anything', async () => {
    const { season, athlete } = setup();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar el pago' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Elegí el comprobante de pago.');
    await user.upload(screen.getByLabelText(/Comprobante de pago/), pdf());
    await screen.findByText('Archivo elegido: transferencia.pdf');
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Indicá la fecha del pago.');
    expect(posts(/comprobantes-pago$|\/pago$/)).toHaveLength(0);
  });

  it('retries a failed payment with the receipt already stored, never uploading it twice', async () => {
    const { season, athlete } = setup();
    const license = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    backend.override('post', `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias/${license.id}/pago`, 'network', { once: true });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    await user.upload(await screen.findByLabelText(/Comprobante de pago/), pdf());
    await screen.findByText('Archivo elegido: transferencia.pdf');
    fireEvent.change(screen.getByLabelText('Fecha del pago'), { target: { value: '2026-12-02' } });
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos confirmar si el pago se registró.');
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    await waitFor(() => expect(screen.getByText(/Pago completo registrado el/)).toBeInTheDocument());
    expect(posts(/comprobantes-pago$/)).toHaveLength(1);
  });

  it('drops an unusable receipt and asks for the file again', async () => {
    const { season, athlete } = setup();
    const license = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    backend.override('post', `/admin/deportistas/${athlete.id}/temporadas/${season.id}/licencias/${license.id}/pago`, { status: 409, body: { codigo: 'COMPROBANTE_PAGO_INVALIDO', mensaje: 'detalle interno' } }, { once: true });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    await user.upload(await screen.findByLabelText(/Comprobante de pago/), pdf());
    await screen.findByText('Archivo elegido: transferencia.pdf');
    fireEvent.change(screen.getByLabelText('Fecha del pago'), { target: { value: '2026-12-02' } });
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Elegí el archivo de nuevo.');
    expect(alert).not.toHaveTextContent('detalle interno');
    expect(screen.queryByText('Archivo elegido: transferencia.pdf')).not.toBeInTheDocument();
  });

  it('refuses a file that is neither an image nor a PDF without contacting the server', async () => {
    const { season, athlete } = setup();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA' });
    await openLicenses(athlete.id, season.id);
    await userEvent.setup({ applyAccept: false }).upload(await screen.findByLabelText(/Comprobante de pago/), new File(['x'], 'nota.txt', { type: 'text/plain' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Elegí una foto (JPG o PNG) o un PDF.');
    expect(posts(/comprobantes-pago$/)).toHaveLength(0);
  });

  it('does not offer the payment form on a paid or replaced license', async () => {
    const { season, athlete } = setup();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    await openLicenses(athlete.id, season.id);
    expect(await screen.findByText(/Pago completo registrado el/)).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Registrar el pago' })).not.toBeInTheDocument();
  });

  it('lets «make effective» through once the Nacional is paid', async () => {
    const { season, athlete } = setup();
    const current = backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', pagoFecha: '2026-03-01' });
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', estado: 'APROBADA', reemplazaA: current.id });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    expect(await screen.findByRole('button', { name: 'Hacer efectivo el cambio' })).toBeDisabled();
    await user.upload(screen.getByLabelText(/Comprobante de pago/), pdf());
    await screen.findByText('Archivo elegido: transferencia.pdf');
    fireEvent.change(screen.getByLabelText('Fecha del pago'), { target: { value: '2026-12-03' } });
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Hacer efectivo el cambio' })).toBeEnabled());
  });
});

describe('tariffs page (mock backend)', () => {
  async function openTariffs(seasonId: string) {
    backend.signIn('marcos@example.com');
    renderApp(`/admin/temporadas/${seasonId}/aranceles`);
    await screen.findByRole('heading', { name: 'Aranceles de licencias' });
  }

  it('shows the configured amount and «Sin configurar» for the other type', async () => {
    const { season } = setup();
    backend.setTariff(season.id, 'FEDERATIVA', '15000.00');
    await openTariffs(season.id);
    expect(await screen.findByText(/15\.000,00/)).toBeInTheDocument();
    expect(screen.getByText('Sin configurar')).toBeInTheDocument();
  });

  it('configures a tariff the first time with no revision, then changes it with the one seen', async () => {
    const { season } = setup();
    await openTariffs(season.id);
    const user = userEvent.setup();
    const [federativa] = await screen.findAllByLabelText('Importe en pesos');
    await user.type(federativa!, '15000,5');
    await user.click(screen.getAllByRole('button', { name: 'Guardar el arancel' })[0]!);
    await waitFor(() => expect(screen.getByText(/15\.000,50/)).toBeInTheDocument());
    expect(screen.getByText('Arancel guardado.')).toBeInTheDocument();
    const put = backend.requests.filter((r) => r.method === 'put');
    expect(put[0]!.url).toBe(`/admin/temporadas/${season.id}/aranceles/FEDERATIVA`);
    expect(put[0]!.body).toEqual({ importe: '15000.5', versionEsperada: null });
    await user.type((await screen.findAllByLabelText('Importe en pesos'))[0]!, '16000');
    await user.click(screen.getAllByRole('button', { name: 'Guardar el arancel' })[0]!);
    await waitFor(() => expect(screen.getByText(/16\.000,00/)).toBeInTheDocument());
    expect(backend.requests.filter((r) => r.method === 'put')[1]!.body).toEqual({ importe: '16000', versionEsperada: '0' });
  });

  it('rejects an amount that is zero or has more than two decimals before sending it', async () => {
    const { season } = setup();
    await openTariffs(season.id);
    const user = userEvent.setup();
    for (const bad of ['0', '12,345', 'abc', '']) {
      await user.clear((await screen.findAllByLabelText('Importe en pesos'))[0]!);
      if (bad) await user.type(screen.getAllByLabelText('Importe en pesos')[0]!, bad);
      await user.click(screen.getAllByRole('button', { name: 'Guardar el arancel' })[0]!);
      expect(await screen.findByRole('alert')).toHaveTextContent('Ingresá un importe mayor que cero');
    }
    expect(backend.requests.filter((r) => r.method === 'put')).toHaveLength(0);
  });

  it('explains a revision conflict with a fixed text and shows the current value', async () => {
    const { season } = setup();
    backend.setTariff(season.id, 'FEDERATIVA', '15000.00');
    await openTariffs(season.id);
    backend.setTariff(season.id, 'FEDERATIVA', '17000.00'); // another administrator changed it, same revision
    const rows = backend.tariffsOf(season.id);
    rows[0]!.version = 0;
    backend.override('put', `/admin/temporadas/${season.id}/aranceles/FEDERATIVA`, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'detalle interno' } }, { once: true });
    const user = userEvent.setup();
    await user.type((await screen.findAllByLabelText('Importe en pesos'))[0]!, '18000');
    await user.click(screen.getAllByRole('button', { name: 'Guardar el arancel' })[0]!);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Otro administrador cambió este arancel.');
    expect(alert).not.toHaveTextContent('detalle interno');
    await waitFor(() => expect(screen.getByText(/17\.000,00/)).toBeInTheDocument());
  });

  it('saves with Enter, and goes back to the panel as it was left', async () => {
    const { season } = setup();
    backend.signIn('marcos@example.com');
    renderApp('/admin/empadronamiento?estado=SIN_TERMINAR');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('link', { name: 'Configurar los aranceles de la temporada' }));
    await user.type((await screen.findAllByLabelText('Importe en pesos'))[0]!, '15000{Enter}');
    expect(await screen.findByText('Arancel guardado.')).toBeInTheDocument();
    expect(backend.tariffsOf(season.id)).toHaveLength(1);
    await user.click(screen.getByRole('link', { name: 'Volver al panel de empadronamiento' }));
    expect(await screen.findByRole('button', { name: /^Sin terminar/ })).toHaveAttribute('aria-pressed', 'true');
  });

  it('is reachable from the panel and shows a calm screen for an unknown season', async () => {
    const { season } = setup();
    backend.signIn('marcos@example.com');
    renderApp('/admin/empadronamiento');
    await userEvent.setup().click(await screen.findByRole('link', { name: 'Configurar los aranceles de la temporada' }));
    expect(await screen.findByRole('heading', { name: 'Aranceles de licencias' })).toBeInTheDocument();
    cleanup();
    renderApp(`/admin/temporadas/no-existe-${season.id}/aranceles`);
    expect(await screen.findByRole('heading', { name: 'No encontramos este deportista o esta temporada' })).toBeInTheDocument();
  });
});

describe('unsaved changes of a tariff (M6)', () => {
  it('warns while an amount is typed and not saved', async () => {
    const { season } = setup();
    backend.signIn('marcos@example.com');
    renderApp(`/admin/temporadas/${season.id}/aranceles`);
    const amounts = await screen.findAllByRole('textbox');
    expect(warnsBeforeLeaving()).toBe(false);
    const user = userEvent.setup();
    await user.type(amounts[0]!, '100');
    expect(warnsBeforeLeaving()).toBe(true);
    // Once stored there is nothing left to lose.
    await user.click(screen.getAllByRole('button', { name: 'Guardar el arancel' })[0]!);
    expect(await screen.findByText('Arancel guardado.')).toBeInTheDocument();
    await waitFor(() => expect(warnsBeforeLeaving()).toBe(false));
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a chosen receipt, and not once the payment is recorded', async () => {
    const { season, athlete } = setup();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA' });
    await openLicenses(athlete.id, season.id);
    const user = userEvent.setup();
    const picker = await screen.findByLabelText(/Comprobante de pago/);
    expect(warnsBeforeLeaving()).toBe(false);
    await user.upload(picker, pdf());
    await screen.findByText('Archivo elegido: transferencia.pdf');
    expect(await tryToLeave(user)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Seguir editando' }));
    fireEvent.change(screen.getByLabelText('Fecha del pago'), { target: { value: '2026-12-01' } });
    await user.click(screen.getByRole('button', { name: 'Registrar el pago' }));
    await screen.findByText(/Pago completo registrado el/);
    expect(warnsBeforeLeaving()).toBe(false);
  });
});
