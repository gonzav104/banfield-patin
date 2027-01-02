import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { fail, harness } from '@/test/adapterHarness';
import { family, renderApp } from '@/test/render';

// M5: the shared text for a service that is down must not replace the one for a switched off module.
describe('reading one request while the module is switched off', () => {
  it('says the requests are not available', async () => {
    const id = '123e4567-e89b-42d3-a456-426614174000';
    const test = harness();
    test.backend.signIn(family.email);
    test.backend.modules = { responsabilidades: 'ACTIVO' }; // switched off after the session read the modules
    test.on('get', `/familia/solicitudes/responsabilidades/${id}`, fail(503, 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO'));
    renderApp(`/familia/responsabilidades/${id}`);
    expect(await screen.findByRole('alert')).toHaveTextContent('Las solicitudes de responsabilidad no están disponibles por ahora.');
  });
});
