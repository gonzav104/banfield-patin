import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import * as extension from './extension';

// MOCK backend. The rules themselves (guardians, one open submission, PRESENTADO only on confirmation) are covered against the
// real backend by PresentacionFederativaDbTest and by the real E2E.
let backend: FakeBackend;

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

const PACKAGE = {
  tramite: 'EMPADRONAMIENTO',
  anio: 2026,
  formulario: 'AG_Padron_2026',
  url: 'https://forms.gle/sintetico',
  estadoTramite: 'LISTO_PARA_PRESENTAR',
  secciones: [{ titulo: 'Datos del federado', campos: [{ codigo: 'deportista.apellidos', rotulo: 'APELLIDOS', valor: 'Alfa', obligatorio: true }] }],
  requisitosIncumplidos: [],
  camposFaltantes: [],
  casos: [],
  responsables: [],
  avisos: [],
  huella: 'a'.repeat(64),
  listo: true,
};

async function open(overrides: Record<string, unknown> = {}) {
  const season = backend.addSeason(2026, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '41999001' });
  backend.setPreparation(athlete.id, season.id, 'EMPADRONAMIENTO', structuredClone({ ...PACKAGE, ...overrides }));
  backend.signIn('marcos@example.com');
  renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/presentacion-federativa/EMPADRONAMIENTO`);
  await screen.findByRole('heading', { name: 'Alfa, Ana' });
  await screen.findByRole('heading', { name: 'Datos del formulario' });
}

const writes = () => backend.requests.filter((r) => r.method === 'post' && /presentacion-federativa/.test(r.url));
const formLink = () => screen.queryByRole('link', { name: 'Abrir el formulario oficial' });
const copyButton = () => screen.queryByRole('button', { name: 'Copiar: APELLIDOS' });

describe('assisted federation submission', () => {
  it('requires the review before offering copy and the official form, and registers only an explicit confirmation', async () => {
    const user = userEvent.setup();
    await open();
    expect(formLink()).not.toBeInTheDocument();
    expect(copyButton()).not.toBeInTheDocument();
    const start = screen.getByRole('button', { name: 'Habilitar el envío' });
    expect(start).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: 'Revisé los datos y los documentos' }));
    await user.click(start);

    expect(await screen.findByRole('heading', { name: 'Envío: En envío' })).toBeInTheDocument();
    expect(formLink()).toHaveAttribute('href', 'https://forms.gle/sintetico');
    expect(formLink()).toHaveAttribute('rel', 'noopener noreferrer');
    expect(copyButton()).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'La federación recibió el formulario' }));
    expect(writes()).toHaveLength(1);
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Registrar como presentado' }));
    expect(await screen.findByText('El trámite ya figura como presentado.')).toBeInTheDocument();
    expect(writes()).toHaveLength(2);
  });

  it('keeps an uncertain result without any way to resend, and resolves it only with an explanation', async () => {
    const user = userEvent.setup();
    await open();
    await user.click(screen.getByRole('checkbox', { name: 'Revisé los datos y los documentos' }));
    await user.click(screen.getByRole('button', { name: 'Habilitar el envío' }));
    await user.click(await screen.findByRole('button', { name: 'No sé si se envió' }));

    expect(await screen.findByRole('heading', { name: 'Envío: Resultado incierto' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Habilitar el envío' })).not.toBeInTheDocument();
    expect(formLink()).not.toBeInTheDocument();
    expect(copyButton()).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Anular el envío' }));
    expect(screen.getByText('Indicá en la observación cómo verificaste el resultado.')).toBeInTheDocument();
    expect(writes()).toHaveLength(2);
    await user.type(screen.getByRole('textbox', { name: 'Cómo verificaste el resultado (obligatorio)' }), 'La federación no lo recibió');
    await user.click(screen.getByRole('button', { name: 'Anular el envío' }));
    expect(writes()).toHaveLength(2);
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Anular el envío' }));
    expect(await screen.findByRole('button', { name: 'Habilitar el envío' })).toBeInTheDocument();
  });

  it('keeps the explanation already written, and says why, when another session changed the submission', async () => {
    const user = userEvent.setup();
    await open({ envio: { id: 'envio-1', estado: 'INCIERTO', version: '1', iniciadoEn: '2026-03-01T10:00:00Z', actualizadoEn: '2026-03-01T10:00:00Z', observacionInicio: null, datosCambiados: false } });
    const path = screen.getByTestId('location').textContent;
    const preparation = backend.preparationOf(path.split('/')[3]!, path.split('/')[5]!, 'EMPADRONAMIENTO')!;
    await user.type(screen.getByRole('textbox', { name: 'Cómo verificaste el resultado (obligatorio)' }), 'Llamé a la federación');
    backend.override('post', `/admin/deportistas/${path.split('/')[3]}/temporadas/${path.split('/')[5]}/presentacion-federativa/EMPADRONAMIENTO/envios/envio-1/resolucion`, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'x' } });
    (preparation.envio as { version: string }).version = '2';
    await user.click(screen.getByRole('button', { name: 'La federación recibió el formulario' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Registrar como presentado' }));
    expect(await screen.findByText(/Otra sesión cambió este envío/)).toBeInTheDocument();
    await waitFor(() => expect(backend.requests.filter((r) => r.method === 'get' && /presentacion-federativa/.test(r.url))).toHaveLength(2));
    expect(screen.getByRole('textbox', { name: 'Cómo verificaste el resultado (obligatorio)' })).toHaveValue('Llamé a la federación');
    expect(screen.getByText(/Otra sesión cambió este envío/)).toBeInTheDocument();
  });

  it('asks for the resolution of a flagged guardian case and blocks what is incomplete', async () => {
    const user = userEvent.setup();
    await open({ casos: ['SOLO_TUTOR_LEGAL'] });
    expect(screen.getByText(/Solo hay un tutor legal/)).toBeInTheDocument();
    await user.click(screen.getByRole('checkbox', { name: 'Revisé los datos y los documentos' }));
    expect(screen.getByRole('button', { name: 'Habilitar el envío' })).toBeDisabled();
    await user.type(screen.getByRole('textbox', { name: 'Cómo se resolvieron los casos (obligatorio)' }), 'Resuelto con la federación');
    expect(screen.getByRole('button', { name: 'Habilitar el envío' })).toBeEnabled();
    cleanup();
    backend = createBackend();
    await open({ listo: false, requisitosIncumplidos: ['PAGO_LICENCIA'] });
    expect(screen.queryByRole('button', { name: 'Habilitar el envío' })).not.toBeInTheDocument();
    expect(screen.getByText(/Requisitos incumplidos/)).toBeInTheDocument();
  });

  describe('with the browser extension', () => {
    const fromExtension = (data: Record<string, unknown>) =>
      act(() => {
        window.dispatchEvent(new MessageEvent('message', { source: window, origin: window.location.origin, data: { canal: 'banfield-federacion', de: 'extension', ...data } }));
      });
    const enable = async (user: ReturnType<typeof userEvent.setup>) => {
      await open();
      await user.click(screen.getByRole('checkbox', { name: 'Revisé los datos y los documentos' }));
      await user.click(screen.getByRole('button', { name: 'Habilitar el envío' }));
      await screen.findByRole('heading', { name: 'Envío: En envío' });
    };
    const complete = () => screen.queryByRole('button', { name: 'Completar en Google Forms' });

    it('keeps the manual route and offers nothing automatic without the extension', async () => {
      await enable(userEvent.setup());
      expect(complete()).not.toBeInTheDocument();
      expect(screen.getByText(/no está instalada en este navegador/)).toBeInTheDocument();
      expect(formLink()).toBeInTheDocument();
    });

    it('ignores messages that do not come from this same page', async () => {
      await enable(userEvent.setup());
      act(() => {
        window.dispatchEvent(new MessageEvent('message', { origin: 'https://otro.invalid', data: { canal: 'banfield-federacion', de: 'extension', tipo: 'presente' } }));
      });
      expect(complete()).not.toBeInTheDocument();
    });

    it('still records that «Enviar» was pressed after the data changed, without offering to complete again', async () => {
      await open({ envio: { id: 'envio-1', estado: 'EN_ENVIO', version: '0', iniciadoEn: '2026-01-01T00:00:00Z', actualizadoEn: '2026-01-01T00:00:00Z', datosCambiados: true } });
      fromExtension({ tipo: 'presente', version: '1.0.0' });
      expect(complete()).not.toBeInTheDocument();
      fromExtension({ tipo: 'envio-iniciado', envioId: 'envio-1' });
      expect(await screen.findByRole('heading', { name: 'Envío: Resultado incierto' })).toBeInTheDocument();
    });

    it('hands nothing to the extension when the screen is left before the delivery arrives', async () => {
      const user = userEvent.setup();
      await enable(user);
      let deliver: (delivery: extension.Delivery) => void = () => {};
      vi.spyOn(extension, 'getDelivery').mockReturnValue(new Promise((resolve) => (deliver = resolve)));
      const told = vi.spyOn(extension, 'tellExtension');
      fromExtension({ tipo: 'presente', version: '1.0.0' });
      await user.click(complete()!);
      await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Abrir y completar' }));
      cleanup();
      await act(() => Promise.resolve(deliver({ formulario: { copiaDePrueba: false } } as extension.Delivery)));
      expect(told).not.toHaveBeenCalledWith(expect.objectContaining({ tipo: 'abrir' }));
      vi.restoreAllMocks();
    });

    it('answers a document request that fails with an error for that same request', async () => {
      await enable(userEvent.setup());
      vi.spyOn(extension, 'getSubmissionDocument').mockRejectedValue(new Error('sin acceso'));
      const told = vi.spyOn(extension, 'tellExtension');
      await act(() => Promise.resolve(fromExtension({ tipo: 'pedir-documento', envioId: 'envio-1', pedido: 'p1', documentoId: 'd1' })));
      await waitFor(() => expect(told).toHaveBeenCalledWith(expect.objectContaining({ tipo: 'documento', pedido: 'p1', error: expect.any(String) as string })));
      vi.restoreAllMocks();
    });

    it('records the result as uncertain when the extension says it had already been sent', async () => {
      await enable(userEvent.setup());
      fromExtension({ tipo: 'presente', version: '1.0.0' });
      fromExtension({ tipo: 'abierto', envioId: 'otro', ok: false, enviado: true });
      expect(writes()).toHaveLength(1);
      fromExtension({ tipo: 'abierto', envioId: 'envio-1', ok: false, enviado: true, mensaje: 'Ya se pulsó «Enviar».' });
      expect(await screen.findByRole('heading', { name: 'Envío: Resultado incierto' })).toBeInTheDocument();
    });

    it('records the result as uncertain when the extension reports that «Enviar» was pressed', async () => {
      const user = userEvent.setup();
      await enable(user);
      fromExtension({ tipo: 'presente', version: '1.0.0' });
      expect(complete()).toBeInTheDocument();
      fromExtension({ tipo: 'envio-iniciado', envioId: 'otro' });
      expect(writes()).toHaveLength(1);
      const submissionId = 'envio-1';
      fromExtension({ tipo: 'envio-iniciado', envioId: submissionId });
      expect(await screen.findByRole('heading', { name: 'Envío: Resultado incierto' })).toBeInTheDocument();
      expect(writes()).toHaveLength(2);
      expect(complete()).not.toBeInTheDocument();
    });
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a typed resolution of the cases', async () => {
    const user = userEvent.setup();
    await open({ casos: ['SOLO_TUTOR_LEGAL'] });
    const box = await screen.findByRole('textbox');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(box, 'Resuelto');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
