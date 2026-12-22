import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend inside the REAL app: the competition answers are fixed bodies shaped like CompetenciaFamiliaController.

const LIST = '/familia/competencias?page=0&size=10';
const SUMMARY = '/familia/competencias?page=0&size=50';
const ANA = '11111111-1111-4111-8111-111111111111';
const COMP = '22222222-2222-4222-8222-222222222222';
const PUT = `/familia/competencias/${COMP}/deportistas/${ANA}/respuesta`;

let backend: FakeBackend;

type Athlete = Record<string, unknown>;
const athlete = (over: Athlete = {}): Athlete => ({
  deportistaId: ANA, nombre: 'Ana', apellido: 'Paz', respuesta: 'SIN_RESPONDER', convocado: true, puedeResponder: true, version: '3', ...over,
});
const competition = (over: Record<string, unknown> = {}) => ({
  id: COMP, temporadaAnio: 2026, nombre: 'Copa Primavera', tipo: 'APM', lugar: 'San Pedro', fecha: '2026-11-28',
  fechaLimiteConfirmacion: '2026-11-21T02:30:00Z', descripcion: 'Traer patines.', estado: 'ABIERTA', deportistas: [athlete()], cambios: [], ...over,
});

function serve(items: unknown[], habilitado = true) {
  backend.clearOverrides();
  const body = { habilitado, contenido: items, pagina: 0, tamanio: 10, totalElementos: items.length };
  backend.override('get', LIST, { status: 200, body }, { once: false });
  backend.override('get', '/familia/competencias?page=0&size=1', { status: 200, body }, { once: false });
  backend.override('get', SUMMARY, { status: 200, body }, { once: false });
}

const card = () => screen.findByRole('article', { name: 'Copa Primavera' });
const puts = () => backend.requests.filter((r) => r.method === 'put' && r.url === PUT);

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.signIn(family.email);
});

afterEach(() => {
  cleanup();
});

describe('Family competitions', () => {
  it('shows the data, highlights the pending answer and says that confirming is not being cleared to compete', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const region = await card();

    expect(within(region).getByText('San Pedro')).toBeInTheDocument();
    expect(within(region).getByText('28 de noviembre de 2026')).toBeInTheDocument();
    expect(within(region).getByText('APM')).toBeInTheDocument();
    expect(within(region).getByText('Traer patines.')).toBeInTheDocument();
    expect(within(region).getByText('Falta tu respuesta')).toBeInTheDocument();
    expect(screen.getByText('Tenés 1 respuesta pendiente.')).toBeInTheDocument();
    expect(screen.getByText(/no significa que el deportista esté habilitado para competir/)).toBeInTheDocument();
    const group = within(region).getByRole('group', { name: 'Respuesta de Ana Paz' });
    expect(within(group).getByRole('button', { name: 'Participa' })).toHaveAttribute('aria-pressed', 'false');
    expect(within(group).getByRole('button', { name: 'No participa' })).toHaveAttribute('aria-pressed', 'false');
  });

  it('shows the deadline in Argentina time whatever the browser zone is', async () => {
    const previous = process.env.TZ;
    process.env.TZ = 'Asia/Tokyo';
    try {
      serve([competition()]); // 02:30Z on the 21st is still 23:30 of the 20th in Buenos Aires
      renderApp('/familia/competencias');
      expect(within(await card()).getByText('20 de noviembre de 2026 a las 23:30 (hora de Argentina)')).toBeInTheDocument();
    } finally {
      if (previous === undefined) delete process.env.TZ;
      else process.env.TZ = previous;
    }
  });

  it.each([
    ['ABIERTA', { puedeResponder: false }, /Venció el plazo para responder/],
    ['CERRADA', { puedeResponder: false }, /La lista está cerrada/],
    ['FINALIZADA', { puedeResponder: false }, /La competencia ya finalizó/],
    ['CANCELADA', { puedeResponder: false }, /La competencia fue cancelada/],
    ['ABIERTA', { convocado: false, puedeResponder: false }, /Ya no está convocado/],
  ])('explains the state %s %o without actions', async (estado, over, text) => {
    serve([competition({ estado, deportistas: [athlete(over)] })]);
    renderApp('/familia/competencias');
    const region = await card();

    expect(within(region).getByText(text)).toBeInTheDocument();
    expect(within(region).queryByRole('button')).not.toBeInTheDocument();
    expect(within(region).queryByText('Falta tu respuesta')).not.toBeInTheDocument();
  });

  it('shows the changes made after publishing', async () => {
    serve([competition({
      cambios: [
        { campo: 'fechaLimiteConfirmacion', valorAnterior: '2026-11-20T02:30:00.000000Z', valorNuevo: '2026-11-21T02:30:00.000000Z', ocurridoEn: '2026-11-01T12:00:00Z' },
        { campo: 'lugar', valorAnterior: 'Baradero', valorNuevo: 'San Pedro', ocurridoEn: '2026-11-01T12:00:00Z' },
      ],
    })]);
    renderApp('/familia/competencias');
    const changes = within(await card()).getByRole('list', { name: 'Cambios desde la publicación' });

    expect(changes).toHaveTextContent('Lugar: antes «Baradero», ahora «San Pedro»');
    expect(changes).toHaveTextContent('antes «19 de noviembre de 2026 a las 23:30 (hora de Argentina)»');
  });

  it('sends the answer once with the version and CSRF, and shows what the server stored', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    serve([competition({ deportistas: [athlete({ respuesta: 'PARTICIPA', version: '4' })] })]);
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    await userEvent.click(button);

    expect(await screen.findByText('Guardamos la respuesta de Ana Paz.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Participa' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.queryByText('Falta tu respuesta')).not.toBeInTheDocument();
    expect(puts()).toHaveLength(1);
    expect(puts()[0]!.body).toEqual({ respuesta: 'PARTICIPA', versionEsperada: '3' });
    expect(puts()[0]!.csrfHeader).toBeTruthy();

    await userEvent.click(screen.getByRole('button', { name: 'Participa' })); // already the current answer
    expect(puts()).toHaveLength(1);
  });

  it.each([
    ['FECHA_LIMITE_VENCIDA', /Venció el plazo\. Tu respuesta no se guardó/],
    ['EDICION_DESACTUALIZADA', /La información cambió mientras respondías/],
    ['CONVOCATORIA_NO_VIGENTE', /ya no está convocado\. Tu respuesta no se guardó/],
    ['COMPETENCIA_NO_EDITABLE', /ya no admite respuestas/],
  ])('explains %s and reads the server again', async (codigo, text) => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'No participa' });
    backend.override('put', PUT, { status: 409, body: { codigo, mensaje: 'x' } });
    const reads = () => backend.requests.filter((r) => r.url === LIST).length;
    const before = reads();
    await userEvent.click(button);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(text);
    expect(alert.parentElement).toHaveFocus();
    expect(reads()).toBeGreaterThan(before);
    expect(puts()).toHaveLength(1);
  });

  it('never retries an uncertain write: it says so and reads the server again', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    backend.override('put', PUT, 'network');
    const before = backend.requests.filter((r) => r.url === LIST).length;
    await userEvent.click(button);

    expect(await screen.findByRole('alert')).toHaveTextContent('No sabemos si se guardó la respuesta de Ana Paz');
    expect(backend.requests.filter((r) => r.url === LIST).length).toBeGreaterThan(before);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Participa' })).toBeEnabled());
    expect(puts()).toHaveLength(1);
  });

  it('keeps the explanation when the competition is no longer visible', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    serve([]);
    backend.override('put', PUT, { status: 404, body: { codigo: 'COMPETENCIA_NO_ENCONTRADA', mensaje: 'x' } });
    await userEvent.click(button);

    expect(await screen.findByRole('alert')).toHaveTextContent('Esta competencia ya no está disponible');
    expect(screen.getByText('Todavía no hay competencias para tu familia.')).toBeInTheDocument();
  });

  it('with the module off, says so and offers no entry point on the home page', async () => {
    serve([], false);
    renderApp('/familia/competencias');

    expect(await screen.findByText('Las competencias todavía no están disponibles.')).toBeInTheDocument();
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: 'Inicio' }));
    await screen.findByRole('region', { name: 'Tu familia' });
    expect(screen.queryByRole('region', { name: 'Competencias' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Competencias' })).not.toBeInTheDocument();
  });

  it('opens enabled competitions from the family navigation with the keyboard', async () => {
    serve([]);
    renderApp('/familia/deportistas');
    const nav = await screen.findByRole('navigation', { name: 'Principal' });
    const link = await within(nav).findByRole('link', { name: 'Competencias' });
    expect(link).toHaveAttribute('href', '/familia/competencias');
    expect(link).not.toHaveAttribute('aria-current');
    within(nav).getByRole('link', { name: 'Deportistas' }).focus();
    await userEvent.tab();
    expect(link).toHaveFocus();
    await userEvent.keyboard('{Enter}');
    expect(await screen.findByRole('heading', { name: 'Competencias', level: 1 })).toBeInTheDocument();
    expect(await within(nav).findByRole('link', { name: 'Competencias', current: 'page' })).toBeInTheDocument();
  });

  it('goes from the home straight to the competition that was asked for', async () => {
    serve([competition()]);
    renderApp('/familia');
    const home = await screen.findByRole('region', { name: 'Competencias' });

    await userEvent.click(within(home).getByRole('link', { name: /^Responder/ }));
    const { id, nombre } = competition();
    const heading = await screen.findByRole('heading', { name: nombre });
    expect(heading).toHaveAttribute('id', `competencia-${id}`);
    await waitFor(() => expect(heading).toHaveFocus());
  });

  it('opens the asked competition even when it is not on the first page, and lets the family answer it', async () => {
    backend.clearOverrides(); // the first page does not carry the asked competition
    const other = competition({ id: '33333333-3333-4333-8333-333333333333', nombre: 'Copa Otoño', deportistas: [athlete({ respuesta: 'PARTICIPA' })] });
    backend.override('get', LIST, { status: 200, body: { habilitado: true, contenido: [other], pagina: 0, tamanio: 10, totalElementos: 11 } }, { once: false });
    backend.override('get', `/familia/competencias/${COMP}`, { status: 200, body: { habilitado: true, competencia: competition() } }, { once: false });
    renderApp(`/familia/competencias#competencia-${COMP}`);

    const heading = await screen.findByRole('heading', { name: 'Copa Primavera' });
    await waitFor(() => expect(heading).toHaveFocus());
    expect(screen.getByRole('article', { name: 'Copa Otoño' })).toBeInTheDocument();
    backend.clearOverrides(); // the first override registered wins: replace them to make the re-read fail
    backend.override('get', LIST, { status: 200, body: { habilitado: true, contenido: [other], pagina: 0, tamanio: 10, totalElementos: 11 } }, { once: false });
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    backend.override('get', `/familia/competencias/${COMP}`, { status: 404, body: { codigo: 'COMPETENCIA_NO_ENCONTRADA', mensaje: 'x', detalles: [] } }, { once: false });
    await userEvent.click(within(await card()).getByRole('button', { name: 'Participa' }));

    expect(await screen.findByText('Guardamos la respuesta de Ana Paz.')).toBeInTheDocument();
    expect(puts()[0]!.body).toEqual({ respuesta: 'PARTICIPA', versionEsperada: '3' });
    // The re-read failed: what is on screen is old, so it says so and takes no further answer.
    expect(await screen.findByText(/No pudimos abrir esa competencia/)).toBeInTheDocument();
    for (const button of within(await card()).getAllByRole('button')) expect(button).toBeDisabled();
  });

  it('says so when the asked competition is not available to this family', async () => {
    serve([]);
    backend.override('get', `/familia/competencias/${COMP}`, { status: 404, body: { codigo: 'COMPETENCIA_NO_ENCONTRADA', mensaje: 'La competencia no existe.', detalles: [] } }, { once: false });
    renderApp(`/familia/competencias#competencia-${COMP}`);

    expect(await screen.findByText('No pudimos abrir esa competencia. Puede que ya no esté disponible.')).toBeInTheDocument();
  });

  it('goes from a pending task to its competition by id, wherever it falls in the list', async () => {
    const other = competition({ id: '33333333-3333-4333-8333-333333333333', deportistas: [athlete({ respuesta: 'PARTICIPA' })] });
    const list = { status: 200, body: { habilitado: true, contenido: [other], pagina: 0, tamanio: 10, totalElementos: 60 } };
    backend.clearOverrides(); // the asked competition has the same name as the listed one and is in neither list
    backend.override('get', LIST, list, { once: false });
    backend.override('get', SUMMARY, list, { once: false });
    backend.override('get', `/familia/competencias/${COMP}`, { status: 200, body: { habilitado: true, competencia: competition() } }, { once: false });
    backend.override('get', '/familia/deportistas?page=0&size=3', { status: 200, body: { contenido: [{ id: ANA, nombre: 'Ana', apellido: 'Paz', edad: 10, activo: true }], pagina: 0, tamanio: 3, totalElementos: 1 } }, { once: false });
    backend.override('get', '/familia/pendientes', {
      status: 200,
      body: { habilitado: true, deportistas: [{ deportistaId: ANA, nombre: 'Ana', apellido: 'Paz', tareas: [{ tipo: 'COMPETENCIA_SIN_RESPONDER', referencia: 'Copa Primavera', competenciaId: COMP }] }] },
    }, { once: false });
    renderApp('/familia');

    await userEvent.click(await screen.findByRole('link', { name: 'Responder la convocatoria: Copa Primavera' }));
    await waitFor(() => expect(document.getElementById(`competencia-${COMP}`)).toHaveFocus());
  });

  it('highlights the pending answers on the home page and links to the section', async () => {
    serve([competition()]);
    renderApp('/familia');
    const home = await screen.findByRole('region', { name: 'Competencias' });

    expect(within(home).getByText('Tenés 1 respuesta pendiente.')).toBeInTheDocument();
    await userEvent.click(within(home).getByRole('link', { name: 'Ver competencias' }));
    expect(await card()).toBeInTheDocument();
  });
});
