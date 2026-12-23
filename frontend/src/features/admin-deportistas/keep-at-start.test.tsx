import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createBackend, renderApp } from '@/test/render';

// «Ver apto» lands on a section that the blocks above it push down while they load.
let resize: () => void = () => {};
let observing = false;

class FakeResizeObserver {
  constructor(callback: () => void) {
    resize = () => observing && callback();
  }
  observe() {
    observing = true;
  }
  unobserve() {}
  disconnect() {
    observing = false;
  }
}

afterEach(() => vi.unstubAllGlobals());

describe('athlete sheet: «Ver apto»', () => {
  it('scrolls to the section again when the content above grows, until the user takes over', async () => {
    vi.stubGlobal('ResizeObserver', FakeResizeObserver);
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    const backend = createBackend();
    backend.signIn('marcos@example.com');
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '30000001' });
    backend.override('get', `/admin/deportistas/${athlete.id}/resumen`, {
      status: 200,
      body: { deportistaId: athlete.id, temporadas: [], temporadaId: null, familiasActivas: 0, deportivo: null, documentacion: null, apto: 'FALTA', empadronamiento: null, participaciones: null },
    }, { once: false });
    const user = userEvent.setup();
    renderApp(`/admin/deportistas/${athlete.id}`);

    await user.click(await screen.findByRole('button', { name: 'Ver apto' }));
    await waitFor(() => expect(scroll).toHaveBeenCalled());
    const landed = scroll.mock.calls.length;
    resize();
    expect(scroll.mock.calls.length).toBe(landed + 1);

    window.dispatchEvent(new Event('wheel'));
    resize();
    expect(scroll.mock.calls.length).toBe(landed + 1);
    delete (Element.prototype as { scrollIntoView?: unknown }).scrollIntoView;
  });
});
