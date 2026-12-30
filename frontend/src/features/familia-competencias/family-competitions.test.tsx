import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend inside the REAL app: the competition answers are fixed bodies shaped like CompetenciaFamiliaController.

const url = (situation: string, page = 0, size = 10) => `/familia/competencias?situacion=${situation}&page=${page}&size=${size}`;
const LIST = url('PENDIENTES');
const SUMMARY = url('PENDIENTES', 0, 3); // the read the menu, the home card and the tab counts share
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

type Item = ReturnType<typeof competition>;
const open = (a: Athlete) => a.puedeResponder === true;
/** The server's rule, reduced to what these fixtures need: the screen never decides where a competition goes. */
function situationOf(item: Item): string {
  if (item.estado === 'FINALIZADA') return 'HISTORIAL';
  if (item.deportistas.some((a) => open(a) && a.respuesta === 'SIN_RESPONDER')) return 'PENDIENTES';
  return item.deportistas.some(open) ? 'RESPONDIDAS' : 'CERRADAS';
}

function serve(items: Item[], habilitado = true) {
  backend.clearOverrides();
  const by = (situation: string) => items.filter((item) => situationOf(item) === situation);
  const resumen = {
    pendientes: by('PENDIENTES').length, respondidas: by('RESPONDIDAS').length, cerradas: by('CERRADAS').length, historial: by('HISTORIAL').length,
    respuestasPendientes: items.flatMap((item) => item.deportistas).filter((a) => open(a) && a.respuesta === 'SIN_RESPONDER').length,
  };
  for (const item of items) backend.override('get', `/familia/competencias/${item.id}`, { status: 200, body: { habilitado, competencia: item } }, { once: false });
  for (const situation of ['PENDIENTES', 'RESPONDIDAS', 'CERRADAS', 'HISTORIAL']) {
    const found = by(situation);
    for (const size of [3, 10]) {
      for (let page = 0; page === 0 || page * size < found.length; page += 1) {
        const body = { habilitado, contenido: habilitado ? found.slice(page * size, (page + 1) * size) : [], pagina: page, tamanio: size, totalElementos: found.length, ...(habilitado ? { resumen } : {}) };
        backend.override('get', url(situation, page, size), { status: 200, body }, { once: false });
      }
    }
  }
}

const card = () => screen.findByRole('article', { name: 'Copa Primavera' });
const puts = () => backend.requests.filter((r) => r.method === 'put' && r.url === PUT);

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.modules = { competencias: 'ACTIVO' };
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
    ['ABIERTA', { puedeResponder: false }, /Venció el plazo para responder/, 'Límite vencido', 'cerradas'],
    ['CERRADA', { puedeResponder: false }, /La lista está cerrada/, 'Cerrada', 'cerradas'],
    ['FINALIZADA', { puedeResponder: false }, /La competencia ya finalizó/, 'Finalizada', 'historial'],
    ['CANCELADA', { puedeResponder: false }, /La competencia fue cancelada/, 'Cancelada', 'cerradas'],
    ['ABIERTA', { convocado: false, puedeResponder: false }, /Ya no está convocado/, null, 'cerradas'],
  ])('explains the state %s %o without actions', async (estado, over, text, badge, situation) => {
    serve([competition({ estado, deportistas: [athlete(over)] })]);
    renderApp(`/familia/competencias?situacion=${situation}`);
    const region = await card();

    if (badge) expect(within(region).getByText(badge)).toBeInTheDocument();
    expect(within(region).queryByText('Respondida')).not.toBeInTheDocument();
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

  it('sends the answer once with the version and CSRF, and says where the competition went', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    serve([competition({ deportistas: [athlete({ respuesta: 'PARTICIPA', version: '4' })] })]);
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    await userEvent.click(button);

    const saved = await screen.findByText(/^Guardamos la respuesta de Ana Paz\. La competencia pasó a «Respondidas»/);
    expect(saved.closest('[tabindex="-1"]')).toHaveFocus();
    expect(screen.getByText('No tenés respuestas pendientes.')).toBeInTheDocument();
    expect(puts()).toHaveLength(1);
    expect(puts()[0]!.body).toEqual({ respuesta: 'PARTICIPA', versionEsperada: '3' });
    expect(puts()[0]!.csrfHeader).toBeTruthy();
    // Menu, tabs and list agree again without reloading.
    expect(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: 'Competencias' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Respondidas (1)' }));
    const region = await card();
    expect(within(region).getByText('Respondida')).toBeInTheDocument();
    expect(within(region).getByRole('button', { name: 'Participa' })).toHaveAttribute('aria-pressed', 'true');

    await userEvent.click(within(region).getByRole('button', { name: 'Participa' })); // already the current answer
    expect(puts()).toHaveLength(1);
  });

  it('keeps the competition pending until every sibling has an answer, each with their own', async () => {
    const BRUNO = '44444444-4444-4444-8444-444444444444';
    const bruno = athlete({ deportistaId: BRUNO, nombre: 'Bruno' });
    serve([competition({ deportistas: [athlete(), bruno] })]);
    renderApp('/familia/competencias');
    const region = await card();
    expect(screen.getByText('Tenés 2 respuestas pendientes.')).toBeInTheDocument();
    // One competition, two answers: the menu counts answers, as the text does.
    expect(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: /^Competencias.*2/ })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Pendientes (1)' })).toBeInTheDocument();
    const button = within(within(region).getByRole('group', { name: 'Respuesta de Ana Paz' })).getByRole('button', { name: 'Participa' });
    serve([competition({ deportistas: [athlete({ respuesta: 'PARTICIPA', version: '4' }), bruno] })]);
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    await userEvent.click(button);

    expect(await within(region).findByText('Guardamos la respuesta de Ana Paz.')).toBeInTheDocument();
    expect(within(region).getByText('Falta tu respuesta')).toBeInTheDocument();
    expect(screen.getByText('Tenés 1 respuesta pendiente.')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Pendientes (1)' })).toHaveAttribute('aria-selected', 'true');
    expect(within(within(region).getByRole('group', { name: 'Respuesta de Bruno Paz' })).getByRole('button', { name: 'Participa' })).toHaveAttribute('aria-pressed', 'false');
  });

  it('tells the four situations apart with the server counts, beyond 50 competitions, and keeps them in the address', async () => {
    const many = (count: number, name: string, over: Record<string, unknown>) =>
      Array.from({ length: count }, (_, i) => competition({ id: `${name}-${i}`, nombre: `${name} ${i + 1}`, ...over }));
    const closed = { deportistas: [athlete({ puedeResponder: false })] };
    serve([
      ...many(53, 'Pendiente', {}), ...many(1, 'Respondida', { deportistas: [athlete({ respuesta: 'PARTICIPA' })] }),
      ...many(2, 'Vencida', closed), ...many(12, 'Pasada', { ...closed, estado: 'FINALIZADA' }),
    ]);
    renderApp('/familia/competencias?situacion=historial&pagina=2');

    expect(await screen.findByRole('article', { name: 'Pasada 12' })).toBeInTheDocument();
    expect(screen.getAllByRole('article')).toHaveLength(2);
    expect(screen.getAllByRole('tab').map((tab) => tab.textContent)).toEqual(['Pendientes (53)', 'Respondidas (1)', 'Cerradas (2)', 'Historial (12)']);
    expect(await within(screen.getByRole('navigation', { name: 'Principal' })).findByRole('link', { name: /^Competencias.*53/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('tab', { name: 'Pendientes (53)' })); // starts at its first page
    expect(await screen.findByRole('article', { name: 'Pendiente 1' })).toBeInTheDocument();
    expect(screen.queryByRole('article', { name: /Pasada/ })).not.toBeInTheDocument();
    expect(screen.getByText('Tenés 53 respuestas pendientes.')).toBeInTheDocument();
    expect(screen.getByText('Página 1 de 6 · 53 en total')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(await screen.findByRole('article', { name: 'Pendiente 11' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Pendientes (53)' })).toHaveAttribute('aria-selected', 'true');
  });

  it.each(['pagina=9', 'pagina=6'])('goes back to the last page when the address points past the end (%s)', async (query) => {
    serve(Array.from({ length: 12 }, (_, i) => competition({ id: `c-${i}`, nombre: `Copa ${i + 1}` })));
    const page = Number(query.split('=')[1]) - 1;
    const resumen = { pendientes: 12, respondidas: 0, cerradas: 0, historial: 0, respuestasPendientes: 12 };
    backend.override('get', url('PENDIENTES', page), { status: 200, body: { habilitado: true, contenido: [], pagina: page, tamanio: 10, totalElementos: 12, resumen } }, { once: false });
    renderApp(`/familia/competencias?${query}`);

    expect(await screen.findByRole('article', { name: 'Copa 12' })).toBeInTheDocument();
    expect(screen.getByText('Página 2 de 2 · 12 en total')).toBeInTheDocument();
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
    backend.modules.competencias = 'AUSENTE';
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

  it.each(['on the first page', 'beyond it'])('answering a competition opened from the home (%s) takes it out of the pending ones', async (where) => {
    const others = where === 'beyond it' ? Array.from({ length: 10 }, (_, i) => competition({ id: `c-${i}`, nombre: `Copa ${i + 1}` })) : [];
    serve([...others, competition()]);
    renderApp(`/familia/competencias#competencia-${COMP}`);
    const heading = await screen.findByRole('heading', { name: 'Copa Primavera' });
    await waitFor(() => expect(heading).toHaveFocus());
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    const answered = competition({ deportistas: [athlete({ respuesta: 'PARTICIPA', version: '4' })] });
    serve([...others, answered]);
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    await userEvent.click(button);

    expect(await screen.findByText(/^Guardamos la respuesta de Ana Paz\. La competencia pasó a «Respondidas»/)).toBeInTheDocument();
    expect(screen.queryByRole('article', { name: 'Copa Primavera' })).not.toBeInTheDocument();
    expect(screen.getByRole('tab', { name: `Pendientes (${others.length})` })).toHaveAttribute('aria-selected', 'true');
  });

  it('says that a competition opened from an old link is no longer pending', async () => {
    serve([competition({ deportistas: [athlete({ respuesta: 'PARTICIPA' })] })]);
    renderApp(`/familia/competencias#competencia-${COMP}`);

    expect(within(await card()).getByText('Respondida')).toBeInTheDocument();
    expect(screen.getByText('La competencia que abriste ya no está entre las pendientes.')).toBeInTheDocument();
    expect(screen.queryByText(/Falta al menos una respuesta/)).not.toBeInTheDocument();
  });

  it('answering the last one of the last page goes back a page without ever saying that nothing is pending', async () => {
    const others = Array.from({ length: 10 }, (_, i) => competition({ id: `c-${i}`, nombre: `Copa ${i + 1}` }));
    serve([...others, competition()]);
    renderApp('/familia/competencias?pagina=2');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    serve([...others, competition({ deportistas: [athlete({ respuesta: 'PARTICIPA', version: '4' })] })]);
    const resumen = { pendientes: 10, respondidas: 1, cerradas: 0, historial: 0, respuestasPendientes: 10 };
    backend.override('get', url('PENDIENTES', 1), { status: 200, body: { habilitado: true, contenido: [], pagina: 1, tamanio: 10, totalElementos: 10, resumen } }, { once: false });
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    let claimed = false; // the wrong text would only flash while the previous page loads
    const observer = new MutationObserver(() => { claimed ||= document.body.textContent.includes('No tenés respuestas pendientes.'); });
    observer.observe(document.body, { childList: true, subtree: true, characterData: true });
    await userEvent.click(button);

    expect(await screen.findByRole('tab', { name: 'Pendientes (10)' })).toBeInTheDocument();
    expect(await screen.findByRole('article', { name: 'Copa 1' })).toBeInTheDocument();
    observer.disconnect();
    expect(claimed).toBe(false);
    expect(screen.getByText(/^Guardamos la respuesta de Ana Paz/)).toBeInTheDocument();
  });

  it('when the club calls up again meanwhile, tabs, text and menu move to the new numbers together', async () => {
    serve([competition()]);
    renderApp('/familia/competencias?situacion=respondidas');
    await userEvent.click(await screen.findByRole('tab', { name: 'Respondidas (0)' }));
    serve([competition(), competition({ id: 'c-2', nombre: 'Copa Nueva' })]);
    await userEvent.click(screen.getByRole('tab', { name: 'Pendientes (1)' }));

    expect(await screen.findByRole('article', { name: 'Copa Nueva' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Pendientes (2)' })).toBeInTheDocument();
    expect(screen.getByText('Tenés 2 respuestas pendientes.')).toBeInTheDocument();
    expect(await within(screen.getByRole('navigation', { name: 'Principal' })).findByRole('link', { name: /^Competencias.*2/ })).toBeInTheDocument();
  });

  it('keeps the menu entry, without its number, when the counts cannot be read again after an answer', async () => {
    serve([competition()]);
    renderApp('/familia/competencias');
    const button = within(await card()).getByRole('button', { name: 'Participa' });
    backend.clearOverrides();
    backend.override('get', SUMMARY, { status: 503, body: { codigo: 'SERVICIO_NO_DISPONIBLE', mensaje: 'x' } }, { once: false });
    const resumen = { pendientes: 0, respondidas: 1, cerradas: 0, historial: 0, respuestasPendientes: 0 };
    backend.override('get', LIST, { status: 200, body: { habilitado: true, contenido: [], pagina: 0, tamanio: 10, totalElementos: 0, resumen } }, { once: false });
    backend.override('put', PUT, { status: 200, body: athlete({ respuesta: 'PARTICIPA', version: '4' }) });
    await userEvent.click(button);

    expect(await screen.findByText(/^Guardamos la respuesta de Ana Paz/)).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Pendientes (0)' })).toBeInTheDocument();
    expect(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: 'Competencias' })).toBeInTheDocument();
    const reads = backend.requests.filter((r) => r.url === SUMMARY).length;
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(backend.requests.filter((r) => r.url === SUMMARY)).toHaveLength(reads); // it does not insist
  });

  it('opens the asked competition even when it is not on the first page, and lets the family answer it', async () => {
    backend.clearOverrides(); // the first page does not carry the asked competition
    const other = competition({ id: '33333333-3333-4333-8333-333333333333', nombre: 'Copa Otoño' });
    const resumen = { pendientes: 11, respondidas: 0, cerradas: 0, historial: 0, respuestasPendientes: 11 };
    const list = { status: 200, body: { habilitado: true, contenido: [other], pagina: 0, tamanio: 10, totalElementos: 11, resumen } };
    backend.override('get', LIST, list, { once: false });
    backend.override('get', SUMMARY, list, { once: false });
    backend.override('get', `/familia/competencias/${COMP}`, { status: 200, body: { habilitado: true, competencia: competition() } }, { once: false });
    renderApp(`/familia/competencias#competencia-${COMP}`);

    const heading = await screen.findByRole('heading', { name: 'Copa Primavera' });
    await waitFor(() => expect(heading).toHaveFocus());
    expect(screen.getByRole('article', { name: 'Copa Otoño' })).toBeInTheDocument();
    backend.clearOverrides(); // the first override registered wins: replace them to make the re-read fail
    backend.override('get', LIST, list, { once: false });
    backend.override('get', SUMMARY, list, { once: false });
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

  it('opens a competition by id, wherever it falls in the list', async () => {
    const other = competition({ id: '33333333-3333-4333-8333-333333333333', deportistas: [athlete({ respuesta: 'PARTICIPA' })] });
    const list = { status: 200, body: { habilitado: true, contenido: [other], pagina: 0, tamanio: 10, totalElementos: 60 } };
    backend.clearOverrides(); // the asked competition has the same name as the listed one and is in neither list
    backend.override('get', LIST, list, { once: false });
    backend.override('get', SUMMARY, list, { once: false });
    backend.override('get', `/familia/competencias/${COMP}`, { status: 200, body: { habilitado: true, competencia: competition() } }, { once: false });
    renderApp(`/familia/competencias#competencia-${COMP}`);

    await waitFor(() => expect(document.getElementById(`competencia-${COMP}`)).toHaveFocus());
  });

  it('links each pending competition from the home card to itself, even with identical names', async () => {
    const otherId = '33333333-3333-4333-8333-333333333333';
    serve([competition(), competition({ id: otherId })]);
    renderApp('/familia');
    const home = await screen.findByRole('region', { name: 'Competencias' });

    const links = await within(home).findAllByRole('link', { name: /^Responder\s*por Copa Primavera$/ });
    expect(links.map((link) => link.getAttribute('href'))).toEqual([`/familia/competencias#competencia-${COMP}`, `/familia/competencias#competencia-${otherId}`]);
    await userEvent.click(links[1]!);
    await waitFor(() => expect(document.getElementById(`competencia-${otherId}`)).toHaveFocus());
  });

  it('previews the first pending ones on the home page and says how many there are in all, beyond 50', async () => {
    serve(Array.from({ length: 53 }, (_, i) => competition({ id: `c-${i}`, nombre: `Copa ${i + 1}` })));
    renderApp('/familia');
    const home = await screen.findByRole('region', { name: 'Competencias' });

    expect(within(home).getByText('Tenés 53 respuestas pendientes.')).toBeInTheDocument();
    expect(within(home).getAllByRole('listitem')).toHaveLength(3);
    expect(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: /^Competencias.*53/ })).toBeInTheDocument();
    // The menu and the home share one read.
    expect(backend.requests.filter((r) => r.url.startsWith('/familia/competencias')).map((r) => r.url)).toEqual([SUMMARY]);
    await userEvent.click(within(home).getByRole('link', { name: 'Ver todas las pendientes (53)' }));
    expect(await screen.findByRole('tab', { name: 'Pendientes (53)' })).toHaveAttribute('aria-selected', 'true');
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
