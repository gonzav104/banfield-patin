import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';

// A3: the second factor clears its field after a rejection and takes the keyboard back to it, next to the reason.
describe('feedback after a rejected second factor code', () => {
  it.each(['Enter', 'the button'])('leaves the focus on the code field when sent with %s', async (how) => {
    localStorage.clear();
    sessionStorage.clear();
    createBackend();
    const user = userEvent.setup();
    renderApp('/admin/login');
    await user.type(await screen.findByLabelText(/Correo/), admin.email);
    await user.type(screen.getByLabelText(/^Contraseña/), admin.password);
    await user.click(screen.getByRole('button', { name: 'Continuar' }));
    await user.type(await screen.findByLabelText(/Código de 6 dígitos/), '000000');

    if (how === 'Enter') await user.keyboard('{Enter}');
    else await user.click(screen.getByRole('button', { name: 'Verificar e ingresar' }));

    await screen.findByRole('alert');
    await new Promise((resolve) => setTimeout(resolve, 120));
    const code = screen.getByLabelText(/Código de 6 dígitos/);
    await waitFor(() => expect(code).toHaveFocus());
    expect(code).toHaveValue('');
  });
});
