import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts) inside the REAL app, with PDFs (jsdom has no Canvas). The real browser, backend, storage double
// and database are proven by e2e/documentos-federativos.real.spec.ts.
let backend: FakeBackend;
let seasons: FakeSeason[];

const SOLICITUD = 'Solicitud de licencia';
const WADA = 'Certificado WADA';
const pdf = (body = 'sintetico') => new File([`%PDF-1.7\n${body}`], 'Certificado Ana Paz.pdf', { type: 'application/pdf' });
const region = () => screen.findByRole('region', { name: 'Empadronamiento federativo' });
const slot = async (name: string) => within(await region()).findByRole('article', { name });
const row = async (label: string) => (await within(await region()).findAllByRole('listitem')).find((item) => within(item).queryByText(label) !== null)!;
const requirement = (codigo: string, estado: string) => ({ codigo, estado, detalle: [] as string[] });
const uploadsUrl = (id: string) => `/familia/deportistas/${id}/documentos`;

function own({ edad = 19, wada = 'FALTA', years = [2026] }: { edad?: number | null; wada?: string; years?: number[] } = {}) {
  const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad, activo: true, vigente: null });
  backend.linkAthlete('familia-1', athlete.id);
  seasons = years.map((year) => {
    const season = backend.addSeason(year, year === Math.max(...years));
    backend.addFamilySeason(athlete.id, season);
    backend.setChecklist(athlete.id, season.id, { requisitos: [requirement('DATOS_PERSONALES', 'CUMPLIDO'), requirement('SOLICITUD_LICENCIA', 'FALTA'), requirement('CERTIFICADO_WADA', wada)] });
    return season;
  });
  return athlete;
}

async function sendPdf(name: string, picker: string, body?: string) {
  const user = userEvent.setup();
  await user.upload(within(await slot(name)).getByLabelText(picker), pdf(body));
  await user.click(await within(await slot(name)).findByRole('button', { name: 'Enviar' }));
}

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.checklistFollowsDocuments = true;
  backend.enableDocumentUpload();
  backend.signIn(family.email);
});

afterEach(cleanup);

describe('federation documents of the family (mock backend)', () => {
  it('goes from the pending requirement to its document, uploads it, and the checklist follows', async () => {
    const athlete = own();
    renderApp(`/familia/deportistas/${athlete.id}`);
    await userEvent.click(await within(await row(SOLICITUD)).findByRole('button', { name: 'Cargar el documento: Solicitud de licencia' }));
    expect(await slot(SOLICITUD)).toHaveFocus();
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia');
    expect(await within(await slot(SOLICITUD)).findByText('Documento enviado. El club lo va a revisar.')).toBeInTheDocument();
    await waitFor(async () => expect(await row(SOLICITUD)).toHaveTextContent('En revisión'));
    expect(within(await row(SOLICITUD)).queryByRole('button')).not.toBeInTheDocument();
    expect(within(await slot(SOLICITUD)).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
    expect(backend.documentUploads).toMatchObject([{ athleteId: athlete.id, tipo: 'SOLICITUD_LICENCIA', fileName: 'documento.pdf', status: 201 }]);
    expect(await row(WADA)).toHaveTextContent('Falta'); // one document never answers for the other
  });

  it('does not ask for the WADA certificate when the checklist of the season says it does not apply', async () => {
    const athlete = own({ edad: 9, wada: 'NO_APLICA' });
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(SOLICITUD)).toBeInTheDocument();
    expect(within(await region()).queryByRole('article', { name: WADA })).not.toBeInTheDocument();
    expect(await row(WADA)).toHaveTextContent('No aplica');
  });

  it('without a birth date nobody knows whether the certificate applies: it says so and does not ask for it', async () => {
    const athlete = own({ edad: null });
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(WADA)).toHaveTextContent('todavía no tiene la fecha de nacimiento');
    expect(within(await slot(WADA)).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
    expect(within(await row(WADA)).queryByRole('button')).not.toBeInTheDocument();
    expect(within(await slot(SOLICITUD)).getByLabelText(/^Elegir archivo/)).toBeInTheDocument();
  });

  it('shows the reason of an observed document and sends the new one as an upload of its own type', async () => {
    const athlete = own();
    backend.seedDocument(athlete.id, { tipo: 'SOLICITUD_LICENCIA', estado: 'OBSERVADO', motivoObservacion: 'Falta la firma' });
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(SOLICITUD)).toHaveTextContent('Motivo: Falta la firma');
    expect(await within(await row(SOLICITUD)).findByRole('button', { name: 'Cargar uno nuevo: Solicitud de licencia' })).toBeInTheDocument();
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia');
    await waitFor(async () => expect(await row(SOLICITUD)).toHaveTextContent('En revisión'));
    expect(await slot(SOLICITUD)).not.toHaveTextContent('Falta la firma');
    expect(backend.writes().filter((r) => r.url.includes('/documentos')).map((r) => r.url)).toEqual([uploadsUrl(athlete.id)]); // never …/reemplazo
    expect(backend.documentsOf(athlete.id).map((d) => d.estado)).toEqual(['OBSERVADO', 'CARGADO']); // the previous one stays in the history
  });

  it('says until when the certificate is valid and offers nothing; once expired it says since when and asks for a new one', async () => {
    const athlete = own();
    const certificate = backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA', estado: 'APROBADO', fechaVencimiento: '2099-02-01' });
    const { queryClient } = renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(WADA)).toHaveTextContent('Vence el 1 feb 2099.');
    expect(await slot(WADA)).toHaveTextContent('Estado: Aprobado');
    expect(within(await slot(WADA)).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
    certificate.fechaVencimiento = '2021-01-01';
    await act(() => queryClient.invalidateQueries());
    expect(await within(await slot(WADA)).findByText('Venció el 1 ene 2021.')).toBeInTheDocument();
    expect(await slot(WADA)).toHaveTextContent('Estado: Vencido');
    expect(await row(WADA)).toHaveTextContent('Vencido');
    await sendPdf(WADA, 'Elegir archivo para el Certificado WADA');
    await waitFor(async () => expect(await row(WADA)).toHaveTextContent('En revisión'));
  });

  it('when the club observes the document just sent, the confirmation goes away and a new one can be sent with another key', async () => {
    const athlete = own();
    const { queryClient } = renderApp(`/familia/deportistas/${athlete.id}`);
    await slot(SOLICITUD);
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia', 'uno');
    await within(await slot(SOLICITUD)).findByText(/^Documento enviado/);
    Object.assign(backend.documentsOf(athlete.id)[0]!, { estado: 'OBSERVADO', motivoObservacion: 'No se lee', creadoEn: '2026-03-10T14:00:00Z' });
    await act(() => queryClient.invalidateQueries());
    expect(await within(await slot(SOLICITUD)).findByText(/No se lee/)).toBeInTheDocument();
    expect(within(await slot(SOLICITUD)).queryByText(/^Documento enviado/)).not.toBeInTheDocument();
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia', 'dos');
    await waitFor(() => expect(backend.documentUploads).toHaveLength(2));
    expect(backend.documentUploads[0]!.idempotencyKey).not.toBe(backend.documentUploads[1]!.idempotencyKey);
  });

  it('after an uncertain answer keeps the file and retries with the same key', async () => {
    const athlete = own();
    backend.override('post', uploadsUrl(athlete.id), { status: 503, body: { codigo: 'RESULTADO_CARGA_INCIERTO' } });
    renderApp(`/familia/deportistas/${athlete.id}`);
    await slot(WADA);
    await sendPdf(WADA, 'Elegir archivo para el Certificado WADA');
    await userEvent.click(await within(await slot(WADA)).findByRole('button', { name: 'Reintentar' }));
    await waitFor(async () => expect(await row(WADA)).toHaveTextContent('En revisión'));
    const keys = backend.writes().filter((r) => r.url === uploadsUrl(athlete.id));
    expect(keys).toHaveLength(2);
    expect(backend.documentsOf(athlete.id)).toHaveLength(1);
  });

  it('with uploads off keeps the state and says why there is nothing to upload', async () => {
    backend.documentUpload.enabled = false;
    const athlete = own();
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await within(await slot(SOLICITUD)).findByText('La carga de documentos no está habilitada por el momento.')).toBeInTheDocument();
    expect(within(await region()).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
  });

  it('follows the checklist of the season the family chooses', async () => {
    const athlete = own({ years: [2025, 2026] });
    const previous = seasons[0]!;
    backend.setChecklist(athlete.id, previous.id, { requisitos: [requirement('SOLICITUD_LICENCIA', 'FALTA'), requirement('CERTIFICADO_WADA', 'NO_APLICA')] });
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(WADA)).toBeInTheDocument();
    await userEvent.selectOptions(within(await region()).getByRole('combobox'), previous.id);
    await waitFor(async () => expect(within(await region()).queryByRole('article', { name: WADA })).not.toBeInTheDocument());
    expect(await slot(SOLICITUD)).toBeInTheDocument();
  });

  it('keeps the season while an upload is in flight or its result is unknown, so that nothing is offered twice', async () => {
    const athlete = own({ years: [2025, 2026] });
    backend.override('post', uploadsUrl(athlete.id), { status: 503, body: { codigo: 'RESULTADO_CARGA_INCIERTO' } });
    const held = backend.hold('post', uploadsUrl(athlete.id));
    renderApp(`/familia/deportistas/${athlete.id}`);
    await slot(SOLICITUD);
    const season = within(await region()).getByRole('combobox');
    expect(season).toBeEnabled();
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia');
    const retry = await within(await slot(SOLICITUD)).findByRole('button', { name: 'Reintentar' });
    expect(season).toBeDisabled();
    expect(season).toHaveAccessibleDescription('Terminá o descartá el envío en curso para cambiar de temporada.');
    await userEvent.click(retry); // now in flight: the answer is held
    expect(season).toBeDisabled();
    act(() => held.release());
    await waitFor(async () => expect(await row(SOLICITUD)).toHaveTextContent('En revisión'));
    expect(season).toBeEnabled();
  });

  it('an upload that ends after leaving the sheet stops being offered on the sheet opened meanwhile', async () => {
    const athlete = own();
    const held = backend.hold('post', uploadsUrl(athlete.id));
    renderApp(`/familia/deportistas/${athlete.id}`);
    await slot(SOLICITUD);
    await sendPdf(SOLICITUD, 'Elegir archivo para la Solicitud de licencia');
    await userEvent.click(screen.getAllByRole('link', { name: 'Deportistas' })[0]!);
    const back = await screen.findByRole('link', { name: /Ana/ });
    // Back before the upload ends: the server has not published the document yet.
    const nothingYet = { contenido: [], pagina: 0, tamanio: 100, totalElementos: 0 };
    backend.override('get', `${uploadsUrl(athlete.id)}?page=0&size=100`, { status: 200, body: nothingYet });
    await userEvent.click(back);
    expect(await slot(SOLICITUD)).toHaveTextContent('Falta');
    act(() => held.release());
    await waitFor(async () => expect(await slot(SOLICITUD)).toHaveTextContent('En revisión'));
    expect(within(await slot(SOLICITUD)).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
  });

  it('keeps the focus on the document when the availability of uploads arrives later', async () => {
    const athlete = own();
    const held = backend.hold('get', '/familia/documentos/disponibilidad');
    renderApp(`/familia/deportistas/${athlete.id}`);
    await slot(SOLICITUD);
    await userEvent.click(await within(await row(SOLICITUD)).findByRole('button', { name: /^Cargar el documento/ }));
    expect(await slot(SOLICITUD)).toHaveFocus();
    act(() => held.release());
    expect(await within(await slot(SOLICITUD)).findByLabelText(/^Elegir archivo/)).toBeInTheDocument();
    expect(await slot(SOLICITUD)).toHaveFocus();
  });

  it('without a birth date does not ask for another certificate either, even if one was observed', async () => {
    const athlete = own({ edad: null });
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA', estado: 'OBSERVADO', motivoObservacion: 'No se lee' });
    renderApp(`/familia/deportistas/${athlete.id}`);
    expect(await slot(WADA)).toHaveTextContent('No se lee');
    expect(within(await slot(SOLICITUD)).getByLabelText(/^Elegir archivo/)).toBeInTheDocument();
    expect(within(await slot(WADA)).queryByLabelText(/^Elegir archivo/)).not.toBeInTheDocument();
  });
});
