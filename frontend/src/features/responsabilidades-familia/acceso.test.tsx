import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it } from 'vitest';
import { createBackend, family, renderApp } from '@/test/render';

it('mantiene el acceso desde el panel familiar y respeta la bandera apagada', async () => {
  const backend = createBackend().signIn(family.email);
  backend.modules = { responsabilidades: 'ACTIVO' };
  backend.override('get', '/familia/solicitudes/responsabilidades?page=0&size=20',
    { status: 503, body: { codigo: 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO' } });
  renderApp('/familia');
  const acceso = await screen.findByRole('link', { name: 'Ver solicitudes de responsabilidad' });
  expect(acceso).toHaveAttribute('href', '/familia/responsabilidades');
  await userEvent.click(acceso);
  expect(await screen.findByText('Las solicitudes de responsabilidad no están disponibles por ahora.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Solicitar responsabilidad' })).not.toBeInTheDocument();
});
