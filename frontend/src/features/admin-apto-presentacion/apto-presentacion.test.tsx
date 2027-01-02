import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';

// MOCK backend (src/test/fakeBackend.ts mirrors the apto presentation routes). The real rules are covered by
// PresentacionAptoHttpDbTest (U22-4); the real-backend E2E of the screens is T5-7.
let backend: FakeBackend;
let dni = 45_000_000;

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

function setup(options: { estadoTramite?: 'EMPADRONADO' | 'PENDIENTE'; approved?: boolean } = {}) {
  dni += 1;
  const season = backend.addSeason(2027, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: String(dni) });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, estado: options.estadoTramite ?? 'EMPADRONADO', licenciaTipo: 'FEDERATIVA' });
  backend.approveApto(athlete.id, options.approved ?? true);
  return { season, athlete };
}

async function open(athleteId: string, seasonId: string) {
  backend.signIn('marcos@example.com');
  renderApp(`/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`);
  return screen.findByRole('region', { name: 'Presentación del apto físico' });
}

const posts = () => backend.requests.filter((r) => r.method === 'post' && /apto-presentacion/.test(r.url));

describe('apto presentation inside the ficha (mock backend)', () => {
  it('shows «not opened» and opens the presentation as pending', async () => {
    const { season, athlete } = setup();
    const section = await open(athlete.id, season.id);
    expect(await within(section).findByText('Todavía no se abrió la presentación del apto de esta temporada.')).toBeInTheDocument();
    await userEvent.setup().click(within(section).getByRole('button', { name: 'Abrir la presentación' }));
    expect(await within(section).findByText('Pendiente')).toBeInTheDocument();
    expect(posts()).toHaveLength(1);
    expect(within(section).getByText('Sin datos todavía: se completan al marcarla como lista.')).toBeInTheDocument();
  });

  it('explains with fixed texts why it cannot be opened', async () => {
    const { season, athlete } = setup({ approved: false });
    const section = await open(athlete.id, season.id);
    await userEvent.setup().click(await within(section).findByRole('button', { name: 'Abrir la presentación' }));
    expect(await within(section).findByRole('alert')).toHaveTextContent('El deportista no tiene un apto físico vigente y aprobado.');
    expect(within(section).getByRole('button', { name: 'Abrir la presentación' })).toBeInTheDocument();
  });

  it('marks it ready with the revision it shows, shows the prepared data, and can go back to pending', async () => {
    const { season, athlete } = setup();
    backend.addAptoPresentation(athlete.id, season.id);
    const section = await open(athlete.id, season.id);
    const user = userEvent.setup();
    await user.type(await within(section).findByLabelText('Observación (opcional)'), 'Listo para marzo');
    await user.click(within(section).getByRole('button', { name: 'Marcar como lista para presentar' }));
    expect(await within(section).findByText('Lista para presentar')).toBeInTheDocument();
    expect(posts().at(-1)!.body).toEqual({ accion: 'MARCAR_LISTO', versionEsperada: '0', observacion: 'Listo para marzo' });
    expect(within(section).getByText('Dra. Prueba')).toBeInTheDocument();
    expect(within(section).getByText('MP-123')).toBeInTheDocument();
    await user.click(within(section).getByRole('button', { name: 'Volver a pendiente' }));
    expect(await within(section).findByText('Pendiente')).toBeInTheDocument();
    expect(posts().at(-1)!.body).toMatchObject({ accion: 'VOLVER_A_PENDIENTE', versionEsperada: '1' });
  });

  it('registers the presentation only after an explicit confirmation, and then offers nothing more', async () => {
    const { season, athlete } = setup();
    backend.addAptoPresentation(athlete.id, season.id, 'LISTO_PARA_PRESENTAR');
    const section = await open(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await within(section).findByRole('button', { name: 'Registrar la presentación' }));
    const dialog = await screen.findByRole('dialog', { name: 'Registrar la presentación del apto' });
    expect(posts()).toHaveLength(0);
    await user.click(within(dialog).getByRole('button', { name: 'Registrar la presentación' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(posts()[0]!.body).toMatchObject({ accion: 'REGISTRAR_PRESENTACION', versionEsperada: '0' });
    expect(await within(section).findByText('Presentado')).toBeInTheDocument();
    expect(within(section).queryByRole('button')).toBeNull();
  });

  it('explains a revision conflict with fixed text and refreshes', async () => {
    const { season, athlete } = setup();
    backend.addAptoPresentation(athlete.id, season.id);
    const section = await open(athlete.id, season.id);
    backend.aptoPresentationOf(athlete.id, season.id)!.version = 5;
    await userEvent.setup().click(await within(section).findByRole('button', { name: 'Marcar como lista para presentar' }));
    expect(await within(section).findByRole('alert')).toHaveTextContent('Otro administrador cambió la presentación.');
    await userEvent.setup().click(await within(section).findByRole('button', { name: 'Marcar como lista para presentar' }));
    await waitFor(() => expect(within(section).getByText('Lista para presentar')).toBeInTheDocument());
    expect(posts().at(-1)!.body).toMatchObject({ versionEsperada: '5' });
  });

  it('shows the apto section only when the procedure exists', async () => {
    const season = backend.addSeason(2027, true);
    dni += 1;
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: String(dni) });
    backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
    backend.signIn('marcos@example.com');
    renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await screen.findByRole('heading', { name: 'Alfa, Ana' });
    await screen.findByText(/Todavía no/);
    expect(screen.queryByRole('region', { name: 'Presentación del apto físico' })).not.toBeInTheDocument();
    expect(backend.requests.filter((r) => /apto-presentacion/.test(r.url))).toHaveLength(0);
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a typed observation', async () => {
    const { season, athlete } = setup();
    const section = await open(athlete.id, season.id);
    const user = userEvent.setup();
    await user.click(await within(section).findByRole('button', { name: 'Abrir la presentación' }));
    const box = await within(section).findByRole('textbox');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(box, 'Nota');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
