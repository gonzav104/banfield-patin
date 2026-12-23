import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeAdminAthlete, FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import { isExpired, wadaDatesSchema } from './federation-documents';

// MOCK backend (src/test/fakeBackend.ts mirrors the review of U22-2). The real circuit is proven by e2e/documentos-federativos.real.spec.ts.
let backend: FakeBackend;
let athlete: FakeAdminAthlete;
let season: FakeSeason;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  athlete = backend.addAdminAthlete({ nombre: 'Lucía', apellido: 'Sintética', dni: '30111322' });
  season = backend.addSeason(2026, true);
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  backend.signIn('marcos@example.com');
});

const section = () => screen.findByRole('region', { name: 'Documentos' });
const open = async () => {
  renderApp(`/admin/deportistas/${athlete.id}?pestana=documentacion`);
  return section();
};
const reviews = () => backend.writes().filter((r) => r.url.endsWith('/revision'));
const button = async (name: string) => within(await section()).findByRole('button', { name });
const fillDates = (dialog: HTMLElement, issued: string, expires: string) => {
  fireEvent.change(within(dialog).getByLabelText(/^Fecha de emisión/), { target: { value: issued } });
  fireEvent.change(within(dialog).getByLabelText(/^Fecha de vencimiento/), { target: { value: expires } });
};

describe('admin review of the federation documents (mock backend)', () => {
  it('approves the license form like a DNI, without asking for any date', async () => {
    const form = backend.seedDocument(athlete.id, { tipo: 'SOLICITUD_LICENCIA' });
    await open();
    await userEvent.click(await button('Aprobar documento: Solicitud de licencia'));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).queryByLabelText(/^Fecha/)).not.toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar aprobación' }));
    expect(await within(await section()).findByText('Documento aprobado.')).toBeInTheDocument();
    expect(reviews().map((r) => r.body)).toEqual([{ estado: 'APROBADO', versionEsperada: '0' }]);
    expect(form.estado).toBe('APROBADO');
  });

  it('asks for both dates to approve a WADA certificate, sends them with the version, and shows until when it is valid', async () => {
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA' });
    await open();
    await userEvent.click(await button('Aprobar documento: Certificado WADA'));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByLabelText(/^Fecha de emisión/)).toHaveFocus();
    expect(dialog).toHaveTextContent('Después de aprobarlo no se pueden cambiar');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar aprobación' }));
    expect(await within(dialog).findByText('Ingresá la fecha de emisión.')).toBeInTheDocument();
    expect(within(dialog).getByText('Ingresá la fecha de vencimiento.')).toBeInTheDocument();
    fillDates(dialog, '2026-02-01', '2026-01-31');
    expect(await within(dialog).findByText('El vencimiento debe ser posterior a la emisión.')).toBeInTheDocument();
    expect(reviews()).toHaveLength(0);
    fillDates(dialog, '2026-02-01', '2099-02-01');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar aprobación' }));
    const region = await section();
    expect(await within(region).findByText('Vence el 1 feb 2099.')).toBeInTheDocument();
    expect(reviews().map((r) => r.body)).toEqual([{ estado: 'APROBADO', versionEsperada: '0', fechaEmision: '2026-02-01', fechaVencimiento: '2099-02-01' }]);
  });

  it('observing a certificate asks for the reason and never for dates', async () => {
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA' });
    await open();
    await userEvent.click(await button('Observar documento: Certificado WADA'));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).queryByLabelText(/^Fecha/)).not.toBeInTheDocument();
    await userEvent.type(within(dialog).getByRole('textbox'), 'No se lee la fecha');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar observación' }));
    expect(await within(await section()).findByText('Motivo de la observación: No se lee la fecha')).toBeInTheDocument();
    expect(reviews().map((r) => r.body)).toEqual([{ estado: 'OBSERVADO', versionEsperada: '0', motivoObservacion: 'No se lee la fecha' }]);
  });

  it('says beforehand that the certificate is already expired, and after approving shows it as expired', async () => {
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA' });
    await open();
    await userEvent.click(await button('Aprobar documento: Certificado WADA'));
    const dialog = screen.getByRole('dialog');
    fillDates(dialog, '2020-01-01', '2021-01-01');
    expect(await within(dialog).findByText(/el certificado ya está vencido/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar aprobación' }));
    const row = (await within(await section()).findByText('Venció el 1 ene 2021.')).closest('li')!;
    expect(row).toHaveTextContent('Estado: Vencido');
    expect(row).toHaveTextContent('Falta que la familia cargue un archivo nuevo.');
  });

  it('keeps the dates already typed when the approval fails', async () => {
    const document = backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA' });
    backend.override('post', `/admin/deportistas/${athlete.id}/documentos/${document.id}/revision`, { status: 503, body: { codigo: 'SERVICIO_NO_DISPONIBLE' } });
    await open();
    await userEvent.click(await button('Aprobar documento: Certificado WADA'));
    fillDates(screen.getByRole('dialog'), '2026-02-01', '2099-02-01');
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Confirmar aprobación' }));
    expect(await within(await section()).findByRole('alert')).toHaveTextContent('No se pudo confirmar la revisión');
    await waitFor(async () => expect(await button('Aprobar documento: Certificado WADA')).toBeEnabled());
    await userEvent.click(await button('Aprobar documento: Certificado WADA'));
    expect(within(screen.getByRole('dialog')).getByLabelText(/^Fecha de emisión/)).toHaveValue('2026-02-01');
    expect(within(screen.getByRole('dialog')).getByLabelText(/^Fecha de vencimiento/)).toHaveValue('2099-02-01');
  });

  it('an observed document that already has a later upload no longer waits for the family', async () => {
    backend.seedDocument(athlete.id, { tipo: 'SOLICITUD_LICENCIA', estado: 'OBSERVADO', motivoObservacion: 'Falta la firma', creadoEn: '2026-03-10T14:00:00Z' });
    backend.seedDocument(athlete.id, { tipo: 'SOLICITUD_LICENCIA', creadoEn: '2026-03-12T14:00:00Z' });
    const region = await open();
    const observed = (await within(region).findByText(/Falta la firma/)).closest('li')!;
    expect(observed).toHaveTextContent('La familia ya cargó uno más nuevo.');
    expect(observed).not.toHaveTextContent('Falta que la familia');
    // two rows of the same type: every button says which one it is
    expect(within(region).getAllByRole('button', { name: /^Abrir documento/ }).map((b) => b.getAttribute('aria-label'))).toEqual([
      'Abrir documento: Solicitud de licencia, cargado el 10 mar 2026, 11:00',
      'Abrir documento: Solicitud de licencia, cargado el 12 mar 2026, 11:00',
    ]);
  });

  it('an observed or expired document asks for nothing when another one is approved and valid', async () => {
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA', estado: 'APROBADO', fechaVencimiento: '2099-01-01', creadoEn: '2026-03-10T14:00:00Z' });
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA', estado: 'OBSERVADO', motivoObservacion: 'Repetido', creadoEn: '2026-03-12T14:00:00Z' });
    const region = await open();
    expect((await within(region).findByText(/Repetido/)).closest('li')).toHaveTextContent('Hay otro vigente y aprobado.');
    expect(region).not.toHaveTextContent('Falta que la familia');
  });

  it('goes from the checklist to the certificate and back, and the requirement is met after approving it', async () => {
    backend.checklistFollowsDocuments = true;
    backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, licenciaTipo: 'FEDERATIVA', estado: 'PENDIENTE' });
    backend.setChecklist(athlete.id, season.id, { requisitos: [{ codigo: 'DEPORTISTA_ACTIVO', estado: 'CUMPLIDO', detalle: [] }, { codigo: 'CERTIFICADO_WADA', estado: 'FALTA', detalle: [] }] });
    backend.seedDocument(athlete.id, { tipo: 'CERTIFICADO_WADA' });
    renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await userEvent.click(await screen.findByRole('link', { name: /^Revisar el documento/ }));
    await userEvent.click(await button('Aprobar documento: Certificado WADA'));
    fillDates(screen.getByRole('dialog'), '2026-02-01', '2099-02-01');
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Confirmar aprobación' }));
    await within(await section()).findByText('Vence el 1 feb 2099.');
    await userEvent.click(screen.getByRole('link', { name: 'Volver al empadronamiento' }));
    const checklist = await screen.findByRole('region', { name: 'Checklist federativo' });
    expect(await within(checklist).findByText('Todos los requisitos están cumplidos.')).toBeInTheDocument();
  });
});

describe('WADA dates', () => {
  const problems = (fechaEmision: string, fechaVencimiento: string) => {
    const result = wadaDatesSchema('2026-06-15').safeParse({ fechaEmision, fechaVencimiento });
    return result.success ? [] : result.error.issues.map((issue) => issue.message);
  };

  it('accepts today as the issue date and refuses a future one, one before 2000 and a five-digit year', () => {
    expect(problems('2026-06-15', '2026-06-16')).toEqual([]);
    expect(problems('2026-06-16', '2027-01-01')).toEqual(['La fecha de emisión no puede ser futura.']);
    expect(problems('1999-12-31', '2027-01-01')).toEqual(['La fecha de emisión no es válida.']);
    expect(problems('2026-01-01', '20270-01-01')).toEqual(['La fecha de vencimiento no es válida.']);
    expect(problems('2026-01-01', '2026-01-01')).toEqual(['El vencimiento debe ser posterior a la emisión.']);
  });

  it('is valid until the end of its last day', () => {
    const document = { id: 'w', tipo: 'CERTIFICADO_WADA', estado: 'APROBADO', creadoEn: '2026-01-01T00:00:00Z', fechaVencimiento: '2026-06-15' };
    expect(isExpired(document, '2026-06-15')).toBe(false);
    expect(isExpired(document, '2026-06-16')).toBe(true);
  });
});
