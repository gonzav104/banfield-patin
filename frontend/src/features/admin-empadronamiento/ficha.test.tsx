import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { BackToListLink } from '@/features/admin-deportistas/AthleteNotFound';
import type { FakeBackend } from '@/test/fakeBackend';
import { anotherAdminSignsIn, createBackend, renderApp } from '@/test/render';

// MOCK backend (see src/test/fakeBackend.ts, which mirrors GET/POST …/empadronamiento[/transicion] and …/checklist-federativo).
// The same rules against the real backend are covered by the db tests of U22-1 and U22-2; the real-backend E2E of the screens is T5-7.
let backend: FakeBackend;
let dni = 41_000_000;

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

function setup(enrollment: Parameters<FakeBackend['setEnrollment']>[0] extends infer T ? Partial<T> : never = {}, checklist?: Parameters<FakeBackend['setChecklist']>[2]) {
  dni += 1;
  const season = backend.addSeason(2027, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: String(dni) });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, licenciaTipo: 'FEDERATIVA', ...enrollment });
  if (checklist) backend.setChecklist(athlete.id, season.id, checklist);
  return { season, athlete };
}

const path = (athleteId: string, seasonId: string) => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;
const writes = () => backend.requests.filter((r) => r.method === 'post' && /empadronamiento/.test(r.url));

async function openFicha(athleteId: string, seasonId: string) {
  backend.signIn('marcos@example.com');
  const rendered = renderApp(path(athleteId, seasonId));
  await screen.findByRole('heading', { name: 'Alfa, Ana' });
  return rendered;
}

describe('enrollment ficha: access and absence', () => {
  it('sends anonymous visitors to the admin login without requesting anything', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    renderApp(path(athlete.id, season.id));
    expect(await screen.findByRole('heading', { name: 'Acceso administrativo' })).toBeInTheDocument();
    expect(backend.requests.filter((r) => /empadronamiento|checklist/.test(r.url))).toHaveLength(0);
  });

  it('shows a calm not-found screen for an athlete or season that does not exist', async () => {
    const { season } = setup({ estado: 'PENDIENTE' });
    backend.signIn('marcos@example.com');
    renderApp(path('no-existe', season.id));
    expect(await screen.findByRole('heading', { name: 'No encontramos este deportista o esta temporada' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver al panel' })).toHaveAttribute('href', '/admin/empadronamiento');
  });
});

describe('enrollment ficha (mock backend)', () => {
  it('shows the procedure, the checklist with its notices and the history, newest first', async () => {
    const { season, athlete } = setup(
      { estado: 'LISTO_PARA_PRESENTAR', version: 2, historial: [
        { estadoAnterior: null, estadoNuevo: 'PENDIENTE', ocurridoEn: '2026-12-01T10:00:00Z', observacion: null },
        { estadoAnterior: 'PENDIENTE', estadoNuevo: 'LISTO_PARA_PRESENTAR', ocurridoEn: '2026-12-02T10:00:00Z', observacion: 'Todo listo' },
      ] },
      { avisos: ['CORREO_INSTITUCIONAL_COMPARTIDO'], requisitos: [
        { codigo: 'DATOS_PERSONALES', estado: 'CUMPLIDO', detalle: [] },
        { codigo: 'APTO_FISICO', estado: 'VENCIDO', detalle: ['CODIGO_NUEVO'] },
        { codigo: 'CERTIFICADO_WADA', estado: 'NO_APLICA', detalle: [] },
      ] },
    );
    await openFicha(athlete.id, season.id);
    expect(screen.getByText('Empadronamiento · Temporada 2027')).toBeInTheDocument();
    const procedure = screen.getByRole('region', { name: 'Trámite' });
    expect(within(procedure).getByText('Listo para presentar')).toBeInTheDocument();
    const checklist = await screen.findByRole('region', { name: 'Checklist federativo' });
    expect(within(checklist).getByText('Falta resolver 1 requisito.')).toBeInTheDocument();
    expect(within(checklist).getByText('Apto físico vigente y aprobado')).toBeInTheDocument();
    expect(within(checklist).getByText('Vencido')).toBeInTheDocument();
    expect(checklist).toHaveTextContent('1 de 2 requisitos cumplidos'); // «no aplica» is not counted
    expect(checklist).not.toHaveTextContent('CODIGO_NUEVO'); // a code is never shown to a person
    expect(within(checklist).getByText(/el club usa el institucional para todos/)).toBeInTheDocument();
    const entries = within(screen.getByRole('region', { name: 'Historial' })).getAllByRole('listitem');
    expect(entries).toHaveLength(2);
    expect(entries[0]).toHaveTextContent('Pendiente → Listo para presentar');
    expect(entries[0]).toHaveTextContent('Todo listo');
    expect(entries[1]).toHaveTextContent('Apertura → Pendiente');
  });

  it('lists first what is missing, in words and with the way to solve it, and comes back from there', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' }, { requisitos: [
      { codigo: 'DEPORTISTA_ACTIVO', estado: 'CUMPLIDO', detalle: [] },
      { codigo: 'DATOS_PERSONALES', estado: 'FALTA', detalle: ['domicilio', 'codigoPostal'] },
      { codigo: 'DNI_DEPORTISTA_FRENTE', estado: 'EN_REVISION', detalle: [] },
      { codigo: 'DNI_DEPORTISTA_DORSO', estado: 'FALTA', detalle: [] },
      { codigo: 'LICENCIA_COMPETITIVA', estado: 'CUMPLIDO', detalle: ['FEDERATIVA'] },
      { codigo: 'PAGO_LICENCIA', estado: 'OBSERVADO', detalle: ['COMPROBANTE_INVALIDO'] },
      { codigo: 'APTO_FISICO', estado: 'EN_REVISION', detalle: [] },
      { codigo: 'RESPONSABLES', estado: 'FALTA', detalle: ['OTRO_RESPONSABLE_NO_ALCANZA'] },
      { codigo: 'CORREO_FEDERATIVO', estado: 'FALTA', detalle: ['CORREO_INSTITUCIONAL_NO_CONFIGURADO'] },
    ] });
    await openFicha(athlete.id, season.id);
    const checklist = await screen.findByRole('region', { name: 'Checklist federativo' });
    const rows = within(within(checklist).getByRole('list', { name: 'Por resolver' })).getAllByRole('listitem');
    expect(rows).toHaveLength(7);
    const sheet = `/admin/deportistas/${athlete.id}`;
    const expected: [string, string, string | null][] = [
      ['Datos personales completos', 'Falta: domicilio, código postal.', `${sheet}/editar`],
      ['DNI del deportista (frente)', 'falta que el club lo apruebe', `${sheet}?pestana=documentacion&temporada=${season.id}`],
      ['DNI del deportista (dorso)', 'La familia todavía no lo cargó.', null],
      ['Pago de la licencia', 'El comprobante ya no es válido', `${sheet}/temporadas/${season.id}/licencias`],
      ['Apto físico vigente y aprobado', 'falta que el club lo apruebe', `${sheet}?pestana=documentacion&temporada=${season.id}`],
      ['Responsables del menor', 'madre, padre o tutor legal', `${sheet}?pestana=familia&temporada=${season.id}`],
      ['Correo federativo', 'correo institucional', null],
    ];
    expected.forEach(([label, text, href], i) => {
      expect(rows[i]).toHaveTextContent(label);
      expect(rows[i]).toHaveTextContent(text);
      if (href === null) expect(within(rows[i]!).queryByRole('link')).not.toBeInTheDocument();
      else expect(within(rows[i]!).getByRole('link')).toHaveAttribute('href', href);
    });
    expect(checklist).not.toHaveTextContent(/codigoPostal|COMPROBANTE_INVALIDO|NO_ALCANZA|FEDERATIVA/);
    expect(within(checklist).getByRole('list', { name: 'Cumplidos o que no aplican' })).toHaveTextContent('Licencia competitiva vigente');

    const user = userEvent.setup();
    await user.click(within(rows[1]!).getByRole('link'));
    await user.click(await screen.findByRole('link', { name: 'Volver al empadronamiento' }));
    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(`${sheet}/temporadas/${season.id}/empadronamiento`));
  });

  it('sends the administrator to review the license form and the WADA certificate, and says what an expired one needs', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' }, { requisitos: [
      { codigo: 'SOLICITUD_LICENCIA', estado: 'EN_REVISION', detalle: [] },
      { codigo: 'CERTIFICADO_WADA', estado: 'VENCIDO', detalle: [] },
    ] });
    await openFicha(athlete.id, season.id);
    const rows = within(await screen.findByRole('list', { name: 'Por resolver' })).getAllByRole('listitem');
    const documents = `/admin/deportistas/${athlete.id}?pestana=documentacion&temporada=${season.id}`;
    expect(within(rows[0]!).getByRole('link', { name: /^Revisar el documento/ })).toHaveAttribute('href', documents);
    expect(rows[1]).toHaveTextContent('El certificado venció: la familia tiene que cargar uno nuevo.');
    expect(within(rows[1]!).getByRole('link', { name: /^Ver los documentos/ })).toHaveAttribute('href', documents);
  });

  it('goes back to the procedure remembering the list and the panel the administrator came from', async () => {
    function Arrived() {
      return <output>{JSON.stringify(useLocation().state)}</output>;
    }
    const state = { listSearch: 'estado=INACTIVOS', panelSearch: 'estado=SIN_TERMINAR', procedure: { athleteId: 'a-1', seasonId: 's-1' }, nombre: 'Ana' };
    render(
      <MemoryRouter initialEntries={[{ pathname: '/admin/deportistas/a-1', state }]}>
        <Routes>
          <Route path="/admin/deportistas/a-1" element={<BackToListLink />} />
          <Route path="/admin/deportistas/a-1/temporadas/s-1/empadronamiento" element={<Arrived />} />
        </Routes>
      </MemoryRouter>,
    );
    await userEvent.setup().click(screen.getByRole('link', { name: 'Volver al empadronamiento' }));
    const arrived: unknown = JSON.parse(screen.getByRole('status').textContent);
    expect(arrived).toEqual({ listSearch: 'estado=INACTIVOS', panelSearch: 'estado=SIN_TERMINAR' });
  });

  it('says in which step the procedure is and what comes next', async () => {
    const { season, athlete } = setup({ estado: 'PRESENTADO', version: 3, fechaPresentacion: '2026-12-03T10:00:00Z' });
    await openFicha(athlete.id, season.id);
    const procedure = await screen.findByRole('region', { name: 'Trámite' });
    const steps = within(within(procedure).getByRole('list', { name: 'Pasos del trámite' })).getAllByRole('listitem');
    expect(steps.map((s) => s.getAttribute('aria-current'))).toEqual([null, null, 'step']);
    expect(procedure).toHaveTextContent('Falta la respuesta de la federación');
    expect(procedure).toHaveTextContent('3 dic 2026');
    expect(procedure).not.toHaveTextContent('Sin dato'); // a date that does not exist yet is not shown as missing
  });

  it('disables the actions that need a complete checklist and explains why', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' }, { requisitos: [{ codigo: 'APTO_FISICO', estado: 'FALTA', detalle: [] }] });
    await openFicha(athlete.id, season.id);
    expect(await screen.findByRole('button', { name: 'Marcar listo para presentar' })).toBeDisabled();
    expect(screen.getByText('Completá el checklist para poder avanzar.')).toBeInTheDocument();
  });

  it('walks the procedure forward with the revision it is showing, and keeps the history', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    await openFicha(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Marcar listo para presentar' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Listo para presentar')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'MARCAR_LISTO', versionEsperada: '0' });
    await user.type(screen.getByLabelText(/Observación/), 'Se envía hoy');
    await user.click(screen.getByRole('button', { name: 'Registrar presentación' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Presentado')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'REGISTRAR_PRESENTACION', versionEsperada: '1', observacion: 'Se envía hoy' });
    expect(screen.getByLabelText(/Observación/)).toHaveValue('');
    expect(within(screen.getByRole('region', { name: 'Historial' })).getAllByRole('listitem')).toHaveLength(2);
  });

  it('requires the observation to register the federation observation, then lets the administrator retake the procedure', async () => {
    const { season, athlete } = setup({ estado: 'PRESENTADO', version: 3 });
    await openFicha(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar observación de la federación' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Escribí la observación de la federación.');
    expect(writes()).toHaveLength(0);
    await user.type(screen.getByLabelText(/Observación/), 'Falta firma');
    await user.click(screen.getByRole('button', { name: 'Registrar observación de la federación' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Observado')).toBeInTheDocument());
    expect(screen.getByText('Falta firma', { selector: 'dd' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Retomar el trámite' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Pendiente')).toBeInTheDocument());
  });

  it('asks for confirmation before the final state and offers no action once it is reached', async () => {
    const { season, athlete } = setup({ estado: 'PRESENTADO', version: 3 });
    await openFicha(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Registrar confirmación federativa' }));
    const dialog = await screen.findByRole('dialog', { name: 'Registrar la confirmación federativa' });
    expect(writes()).toHaveLength(0);
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Registrar confirmación federativa' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Confirmar empadronamiento' }));
    await waitFor(() => expect(screen.getByText('El trámite está empadronado: es el estado final de la temporada.')).toBeInTheDocument());
    expect(screen.queryByRole('button', { name: /Registrar|Marcar|Retomar|Volver/ })).not.toBeInTheDocument();
  });

  it('refreshes from the server and explains when another administrator changed the procedure (revision conflict)', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    await openFicha(athlete.id, season.id);
    backend.enrollmentOf(athlete.id, season.id)!.version = 5; // another administrator wrote meanwhile
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Marcar listo para presentar' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Otro administrador cambió el trámite.');
    expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Pendiente')).toBeInTheDocument();
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Marcar listo para presentar' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Listo para presentar')).toBeInTheDocument());
    expect(writes().at(-1)!.body).toEqual({ accion: 'MARCAR_LISTO', versionEsperada: '5' });
  });

  it('shows fixed texts for the other write failures: flag off, incomplete checklist at the server and an unknown failure', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    backend.signIn('marcos@example.com');
    const url = `/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento/transicion`;
    backend.override('post', url, { status: 503, body: { codigo: 'EMPADRONAMIENTO_DESHABILITADO', mensaje: 'detalle interno' } }, { once: true });
    renderApp(path(athlete.id, season.id));
    await screen.findByRole('heading', { name: 'Alfa, Ana' });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Marcar listo para presentar' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('El empadronamiento está deshabilitado en este momento.');
    expect(alert).not.toHaveTextContent('detalle interno');
    backend.override('post', url, { status: 409, body: { codigo: 'REQUISITOS_INCOMPLETOS', mensaje: 'x' } }, { once: true });
    await user.click(screen.getByRole('button', { name: 'Marcar listo para presentar' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('El checklist federativo no está completo.'));
  });
});

describe('enrollment ficha: opening the procedure', () => {
  it('offers to open it when there is none, and shows the procedure once opened', async () => {
    const { season, athlete } = setup();
    await openFicha(athlete.id, season.id);
    expect(await screen.findByRole('heading', { name: 'Todavía no se abrió el trámite' })).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Abrir trámite' }));
    await waitFor(() => expect(within(screen.getByRole('region', { name: 'Trámite' })).getByText('Pendiente')).toBeInTheDocument());
    expect(writes().at(-1)!.url).toMatch(/\/empadronamiento$/);
  });

  it('explains that a competitive license is required to open it', async () => {
    const { season, athlete } = setup({ licenciaTipo: null });
    await openFicha(athlete.id, season.id);
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Abrir trámite' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('El deportista necesita una licencia competitiva vigente para abrir el trámite.');
    expect(screen.getByRole('heading', { name: 'Todavía no se abrió el trámite' })).toBeInTheDocument();
  });
});

describe('enrollment ficha with the module read only (M14)', () => {
  it('keeps the procedure readable, with the notice and no action', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    backend.modules = { empadronamiento: 'CONSULTA' };
    await openFicha(athlete.id, season.id);
    expect(await screen.findByText('El empadronamiento está deshabilitado. Podés consultar, pero no registrar cambios.')).toBeInTheDocument();
    const main = within(screen.getByRole('main'));
    expect(main.queryByRole('button', { name: /Registrar|Marcar|Iniciar|Cambiar|Anular|Observar|Confirmar/ })).not.toBeInTheDocument();
    expect(main.queryByRole('textbox')).not.toBeInTheDocument();
    expect(writes()).toHaveLength(0);
  });

  const unpaid = { requisitos: [
    { codigo: 'LICENCIA_COMPETITIVA' as const, estado: 'FALTA' as const, detalle: [] },
    { codigo: 'PAGO_LICENCIA' as const, estado: 'FALTA' as const, detalle: [] },
  ] };

  it('the checklist of a read-only procedure leads to the licences to look, never to register', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' }, unpaid);
    backend.modules = { empadronamiento: 'CONSULTA' };
    await openFicha(athlete.id, season.id);
    const checklist = await screen.findByRole('region', { name: 'Checklist federativo' });
    expect(within(checklist).getAllByRole('link', { name: 'Ver las licencias' })).toHaveLength(2);
    expect(within(checklist).queryByRole('link', { name: /Registrar/ })).not.toBeInTheDocument();
  });

  it('without receipt uploads the checklist does not offer to register a payment', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' }, unpaid);
    backend.modules = { cargaDocumentos: 'AUSENTE' };
    await openFicha(athlete.id, season.id);
    const checklist = await screen.findByRole('region', { name: 'Checklist federativo' });
    expect(await within(checklist).findByRole('link', { name: 'Registrar la licencia' })).toBeInTheDocument();
    expect(within(checklist).queryByRole('link', { name: 'Registrar el pago' })).not.toBeInTheDocument();
  });
});

describe('enrollment ficha while another account reads its modules (M14)', () => {
  const CHECKING = 'Comprobando qué funciones están disponibles…';

  it('checks instead of wording the procedure as read only', async () => {
    const { season, athlete } = setup();
    await openFicha(athlete.id, season.id);
    await screen.findByRole('button', { name: 'Abrir trámite' });
    const modules = backend.hold('get', '/modulos');
    anotherAdminSignsIn(backend);
    expect(await screen.findAllByText(CHECKING)).not.toHaveLength(0);
    expect(screen.queryByText('El trámite de esta temporada no se abrió.')).not.toBeInTheDocument();
    modules.release();
    expect(await screen.findByRole('button', { name: 'Abrir trámite' })).toBeInTheDocument();
  });

  it('checks instead of wording the apto presentation as read only', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    await openFicha(athlete.id, season.id);
    await screen.findByText(/presentación del apto/i, { selector: 'h2, h3' });
    const modules = backend.hold('get', '/modulos');
    anotherAdminSignsIn(backend);
    expect(await screen.findAllByText(CHECKING)).not.toHaveLength(0);
    expect(screen.queryByText('La presentación del apto no se abrió.')).not.toBeInTheDocument();
    modules.release();
    await waitFor(() => expect(screen.queryByText(CHECKING)).not.toBeInTheDocument());
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a typed observation of the procedure', async () => {
    const { season, athlete } = setup({ estado: 'PENDIENTE' });
    await openFicha(athlete.id, season.id);
    const user = userEvent.setup();
    const box = await screen.findByLabelText(/^Observación/);
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(box, 'Nota');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
