import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type * as Normalization from '@/features/familia/image-normalization';
import { createBackend, family, renderApp } from '@/test/render';
import { unsavedPanel } from '@/test/unsaved';

vi.mock('@/features/familia/image-normalization', async (importOriginal) => {
  const real = await importOriginal<typeof Normalization>();
  const blob = new Blob([new Uint8Array([0xff, 0xd8, 0xff, 0xd9])], { type: 'image/jpeg' });
  return {
    ...real,
    prepareDocument: vi.fn(() => Promise.resolve({
      ok: true as const,
      prepared: { kind: 'image' as const, blob, fileName: 'documento.jpg' as const, width: 2400, height: 1800, lowResolution: false },
    })),
  };
});

// M6: the athlete's screen can hold two unsaved pieces of work at once; leaving must still be possible.
describe('two unsaved forms on one screen', () => {
  it('leaves through a link after a single confirmation', async () => {
    localStorage.clear();
    sessionStorage.clear();
    vi.spyOn(URL, 'createObjectURL').mockImplementation(() => 'blob:preview');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const backend = createBackend();
    backend.signIn(family.email);
    const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad: 9, activo: true, vigente: null });
    backend.linkAthlete('familia-1', athlete.id);
    backend.setAthleteContact(athlete.id, { domicilio: 'Calle Uno 1', localidad: 'Lanus' });
    backend.addFamilySeason(athlete.id, backend.addSeason(2026, true));
    backend.enableDocumentUpload();
    const user = userEvent.setup();
    renderApp(`/familia/deportistas/${athlete.id}`);
    const contact = await screen.findByRole('region', { name: 'Datos de contacto' });
    await user.click(within(contact).getByRole('button', { name: 'Ver datos de contacto' }));
    await within(contact).findByText('Calle Uno 1');
    await user.click(within(contact).getByRole('button', { name: 'Editar datos de contacto' }));
    await user.type(within(contact).getByLabelText('Domicilio (opcional)'), ' bis');
    const apto = await screen.findByRole('region', { name: 'Apto físico' });
    await user.upload(await within(apto).findByLabelText(/Sacar foto/), new File(['x'], 'x.jpg', { type: 'image/jpeg' }));
    await within(apto).findByLabelText('Fecha de emisión');

    await user.click(screen.getByRole('link', { name: /Volver a deportistas/ }));
    expect(screen.getAllByRole('group', { name: 'Cambios sin guardar' })).toHaveLength(1);
    await user.click(screen.getByRole('button', { name: 'Descartar y salir' }));

    expect(unsavedPanel()).toBeNull();
    expect(screen.getByTestId('location')).toHaveTextContent('/familia/deportistas');
    expect(screen.getByTestId('location')).not.toHaveTextContent(athlete.id);
  });
});
