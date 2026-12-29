import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts) inside the REAL app. The real browser, backend and database are proven by
// e2e/empadronamiento-familia.real.spec.ts.

const INTERNAL_OBSERVATION = 'OBSERVACION-INTERNA-DEL-CLUB';
const INTERNAL_DETAIL = 'DETALLE-INTERNO-DEL-CHECKLIST';
let backend: FakeBackend;
let season: FakeSeason;

const section = () => screen.findByRole('region', { name: 'Empadronamiento federativo' });
const enrollmentUrl = (athleteId: string, seasonId: string) => `/familia/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;

function own(seasons: number[] = [2026]) {
  const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad: 9, activo: true, vigente: null });
  backend.linkAthlete('familia-1', athlete.id);
  const created = seasons.map((year) => {
    const s = backend.addSeason(year, year === Math.max(...seasons));
    backend.addFamilySeason(athlete.id, s);
    return s;
  });
  season = created[created.length - 1]!;
  return { athlete, seasons: created };
}

const requirement = (codigo: string, estado: string) => ({ codigo, estado, detalle: [INTERNAL_DETAIL] });

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.signIn(family.email);
});

afterEach(() => {
  cleanup();
});

describe('Family enrollment section', () => {
  it('shows the state of the procedure, the progress and every requirement as text', async () => {
    const { athlete } = own();
    backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, estado: 'PRESENTADO', fechaPresentacion: '2026-05-02', observacion: INTERNAL_OBSERVATION });
    backend.setChecklist(athlete.id, season.id, {
      requisitos: [
        requirement('DATOS_PERSONALES', 'CUMPLIDO'),
        requirement('DNI_DEPORTISTA_FRENTE', 'FALTA'),
        requirement('APTO_FISICO', 'OBSERVADO'),
        requirement('CERTIFICADO_WADA', 'VENCIDO'),
        requirement('SOLICITUD_LICENCIA', 'EN_REVISION'),
        requirement('RESPONSABLES', 'NO_APLICA'),
      ],
    });

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();

    expect(await within(region).findByText('Presentado')).toBeInTheDocument();
    expect(within(region).getByText('El club presentó el trámite ante la federación.')).toBeInTheDocument();
    expect(within(region).getByText(/Presentado el/)).toHaveTextContent('2 may 2026');
    expect(within(region).getByText('1 de 5 requisitos cumplidos')).toBeInTheDocument(); // «no aplica» is not counted
    const items = within(region).getAllByRole('listitem');
    const row = (label: string) => items.find((item) => within(item).queryByText(label) !== null)!;
    expect(row('Datos personales completos')).toHaveTextContent('Cumplido');
    expect(row('DNI del deportista (frente)')).toHaveTextContent('Falta');
    expect(row('Apto físico vigente y aprobado')).toHaveTextContent('Observado');
    expect(row('Certificado WADA')).toHaveTextContent('Vencido');
    expect(row('Solicitud de licencia')).toHaveTextContent('En revisión');
    expect(row('Responsables del menor')).toHaveTextContent('No aplica');
    // What is missing comes first.
    expect(within(region).getByRole('list', { name: 'Por resolver' })).not.toHaveTextContent('Datos personales completos');
    expect(within(region).getByRole('list', { name: 'Cumplidos o que no aplican' })).toHaveTextContent('Datos personales completos');
  });

  it('never shows an internal observation or the club detail of a requirement', async () => {
    const { athlete } = own();
    backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, estado: 'OBSERVADO', observacion: INTERNAL_OBSERVATION });
    backend.setChecklist(athlete.id, season.id, { requisitos: [requirement('DATOS_PERSONALES', 'FALTA')], avisos: ['MATRICULA_MEDICO_NO_NUMERICA'] });

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();

    expect(await within(region).findByText('Observado', { selector: 'span' })).toBeInTheDocument();
    expect(within(region).getByText(/La federación observó el trámite/)).toBeInTheDocument();
    expect(document.body.textContent).not.toContain(INTERNAL_OBSERVATION);
    expect(document.body.textContent).not.toContain(INTERNAL_DETAIL);
    expect(document.body.textContent).not.toContain('MATRICULA_MEDICO_NO_NUMERICA');
  });

  it('says so when the club has not opened the procedure and there is no license', async () => {
    const { athlete } = own();

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();

    expect(await within(region).findByText('Sin iniciar')).toBeInTheDocument();
    expect(within(region).getByText('El club todavía no abrió el trámite de esta temporada.')).toBeInTheDocument();
    expect(within(region).getByText('Todavía no hay una licencia registrada para esta temporada.')).toBeInTheDocument();
  });

  it('shows the frozen amount and the payment of the current license, and the change request apart', async () => {
    const { athlete } = own();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', situacion: 'VIGENTE', importe: '15000.50', pagoFecha: '2026-03-01' });
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', estado: 'PENDIENTE', situacion: 'PENDIENTE_REEMPLAZO', importe: '42000.00', pagoFecha: null });
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', estado: 'PENDIENTE', situacion: 'CANCELADA', importe: '40000.00', pagoFecha: null });

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();

    const current = (await within(region).findByRole('heading', { name: 'Licencia de la temporada', level: 4 })).parentElement!;
    expect(within(current).getByText('Licencia Federativa')).toBeInTheDocument();
    expect(within(current).getByText(/15\.000,50/)).toBeInTheDocument();
    expect(within(current).getByText('Pago completo registrado el 1 mar 2026')).toBeInTheDocument();
    const requests = within(region).getByRole('heading', { name: 'Solicitudes de cambio', level: 4 }).parentElement!;
    expect(within(requests).getByText('Licencia Nacional')).toBeInTheDocument();
    expect(within(requests).getByText(/42\.000,00/)).toBeInTheDocument(); // the amount of the change is not hidden…
    expect(within(requests).getByText('Pago pendiente')).toBeInTheDocument();
    expect(within(region).getByRole('heading', { name: 'Anteriores y canceladas', level: 4 })).toBeInTheDocument();
    // …and nothing is added up: no total is ever computed or shown.
    expect(region.textContent).not.toMatch(/57\.000|55\.000|Total|Deuda|Adeudado/i);
  });

  it('offers only the existing circuits, and only where the family can act', async () => {
    backend.correctionsEnabled = true;
    backend.documentUpload.enabled = true; // the actions under test only exist with uploads on
    const { athlete } = own();
    backend.setChecklist(athlete.id, season.id, {
      requisitos: [
        requirement('DATOS_PERSONALES', 'FALTA'),
        requirement('DNI_DEPORTISTA_DORSO', 'OBSERVADO'),
        requirement('APTO_FISICO', 'VENCIDO'),
        requirement('LICENCIA_COMPETITIVA', 'FALTA'),
        requirement('PAGO_LICENCIA', 'FALTA'),
        requirement('CERTIFICADO_WADA', 'FALTA'),
        requirement('DNI_DEPORTISTA_FRENTE', 'CUMPLIDO'),
      ],
    });

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();
    await within(region).findByText('Requisitos');
    const row = (label: string) => within(region).getAllByRole('listitem').find((item) => within(item).queryByText(label) !== null)!;

    expect(within(row('Datos personales completos')).getByRole('button', { name: 'Ir a los datos de contacto' })).toBeInTheDocument();
    expect(await within(row('Datos personales completos')).findByRole('button', { name: 'Pedir una corrección de datos' })).toBeInTheDocument();
    expect(within(row('DNI del deportista (dorso)')).getByRole('button', { name: 'Ir a los documentos' })).toBeInTheDocument();
    expect(within(row('Apto físico vigente y aprobado')).getByRole('button', { name: 'Ir al apto físico' })).toBeInTheDocument();
    expect(within(row('Certificado WADA')).getByRole('button', { name: 'Cargar el documento: Certificado WADA' })).toBeInTheDocument();
    for (const label of ['Licencia competitiva vigente', 'Pago de la licencia', 'DNI del deportista (frente)']) {
      expect(within(row(label)).queryByRole('button')).toBeNull(); // the club manages them, or there is nothing left to do
    }
  });

  it('with uploads off, offers no document or apto upload among the requirements', async () => {
    const { athlete } = own();
    backend.setChecklist(athlete.id, season.id, {
      requisitos: [
        requirement('DATOS_PERSONALES', 'FALTA'),
        requirement('DNI_DEPORTISTA_DORSO', 'OBSERVADO'),
        requirement('APTO_FISICO', 'VENCIDO'),
        requirement('LICENCIA_COMPETITIVA', 'FALTA'),
        requirement('PAGO_LICENCIA', 'FALTA'),
        requirement('CERTIFICADO_WADA', 'FALTA'),
        requirement('DNI_DEPORTISTA_FRENTE', 'CUMPLIDO'),
      ],
    });

    backend.documentUpload.enabled = false;
    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();
    await within(region).findByText('Requisitos');

    await within(region).findByRole('button', { name: 'Ir a los datos de contacto' });
    await waitFor(() => expect(within(region).queryByRole('button', { name: 'Ir a los documentos' })).not.toBeInTheDocument());
    expect(within(region).queryByRole('button', { name: 'Ir al apto físico' })).not.toBeInTheDocument();
    expect(within(region).queryByRole('button', { name: /^Cargar el documento/ })).not.toBeInTheDocument();
  });

  it('the procedure is read-only: no form, no field and no request other than GET', async () => {
    const { athlete } = own();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', situacion: 'VIGENTE', pagoFecha: '2026-03-01' });

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();
    await within(region).findByText('Licencia Federativa');

    expect(within(region).queryByRole('textbox')).toBeNull();
    expect(within(region).queryByLabelText(/comprobante/i)).toBeNull();
    expect(within(region).queryByRole('button', { name: /registrar|confirmar|pagar|presentar|cancelar|aprobar/i })).toBeNull();
    expect(backend.requests.filter((r) => r.method !== 'get' && r.url.includes('empadronamiento'))).toEqual([]);
  });

  it('asks the server once per season, with no per-row requests', async () => {
    const { athlete } = own();
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'FEDERATIVA', estado: 'APROBADA', situacion: 'VIGENTE', pagoFecha: '2026-03-01' });
    backend.addLicense({ deportistaId: athlete.id, temporadaId: season.id, tipo: 'NACIONAL', estado: 'PENDIENTE', situacion: 'PENDIENTE_REEMPLAZO' });

    renderApp(`/familia/deportistas/${athlete.id}`);
    await within(await section()).findByText('Licencia Federativa');

    expect(backend.requests.filter((r) => r.url === enrollmentUrl(athlete.id, season.id))).toHaveLength(1);
    expect(backend.requests.filter((r) => r.url.includes('/licencias') || r.url.includes('checklist-federativo'))).toEqual([]);
  });

  it('lets the family choose the season and reads that season only', async () => {
    const { athlete, seasons } = own([2025, 2026]);
    const [previous, current] = seasons as [FakeSeason, FakeSeason];
    backend.setEnrollment({ deportistaId: athlete.id, temporadaId: previous.id, estado: 'EMPADRONADO', fechaConfirmacion: '2025-06-10' });
    backend.setEnrollment({ deportistaId: athlete.id, temporadaId: current.id, estado: 'PENDIENTE' });
    const user = userEvent.setup();

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();
    expect(await within(region).findByText('En preparación')).toBeInTheDocument(); // the active season is the default

    await user.selectOptions(within(region).getByLabelText('Temporada'), previous.id);

    expect(await within(region).findByText('Empadronado', { selector: 'span' })).toBeInTheDocument();
    expect(within(region).getByText(/Confirmado el/)).toHaveTextContent('10 jun 2025');
    expect(backend.requests.some((r) => r.url === enrollmentUrl(athlete.id, previous.id))).toBe(true);
  });

  it('is not shown while the module is switched off', async () => {
    const { athlete } = own();
    backend.setFamilyEnrollmentEnabled(false);

    renderApp(`/familia/deportistas/${athlete.id}`);
    await screen.findByRole('heading', { name: /Ana Paz/ });
    await waitFor(() => expect(backend.requests.some((r) => r.url === enrollmentUrl(athlete.id, season.id))).toBe(true));
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 20)); // the answer is processed
    });

    expect(screen.queryByRole('region', { name: 'Empadronamiento federativo' })).toBeNull();
    expect(screen.queryByText('Cargando el empadronamiento…')).toBeNull();
  });

  it('keeps the rest of the sheet when the server fails, and retries in place', async () => {
    const { athlete } = own();
    backend.override('get', enrollmentUrl(athlete.id, season.id), { status: 503, body: { codigo: 'SERVICIO_NO_DISPONIBLE', mensaje: 'x', detalles: [] } }, { once: true });
    const user = userEvent.setup();

    renderApp(`/familia/deportistas/${athlete.id}`);
    const region = await section();
    expect(await within(region).findByRole('alert')).toHaveTextContent(/no está disponible/i);
    expect(screen.getByRole('heading', { name: 'Datos del deportista' })).toBeInTheDocument();

    await user.click(within(region).getByRole('button', { name: 'Reintentar' }));

    expect(await within(region).findByText('Sin iniciar')).toBeInTheDocument();
  });

  it('an athlete of another family is the same «not found» and shows no section', async () => {
    const other = backend.addAthlete({ nombre: 'Nico', apellido: 'Ajeno', edad: 8, activo: true, vigente: null });

    renderApp(`/familia/deportistas/${other.id}`);

    expect(await screen.findByText(/No encontramos este deportista/i)).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Empadronamiento federativo' })).toBeNull();
    expect(backend.requests.some((r) => r.url.includes('/empadronamiento'))).toBe(false);
  });
});
