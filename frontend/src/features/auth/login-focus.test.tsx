import { screen, waitFor } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { createBackend, renderApp } from '@/test/render';
import type { FakeBackend } from '@/test/fakeBackend';

// Regression of A3: after a refused login, the next attempt with an invalid field went back to the old server notice.
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  Element.prototype.scrollIntoView = () => {};
});
afterEach(() => {
  delete (Element.prototype as Partial<Element>).scrollIntoView;
});

const email = () => screen.getByLabelText(/^Correo/);
const password = () => screen.getByLabelText(/^Contraseña/, { selector: 'input' });
/** Longer than the follower's settle time, so a late move of the focus would be seen. */
const settle = () => new Promise<void>((resolve) => setTimeout(resolve, 150));

async function refusedOnce(user: UserEvent, route: string, url: string, button: string) {
  renderApp(route);
  await user.type(await screen.findByLabelText(/^Correo/), 'nadie@example.test');
  await user.type(password(), 'incorrecta');
  backend.override('post', url, { status: 401, body: { codigo: 'CREDENCIALES_INVALIDAS', mensaje: 'x' } }, { once: true });
  await user.click(screen.getByRole('button', { name: button }));
  const notice = await screen.findByRole('alert');
  await waitFor(() => expect(notice).toHaveFocus());
}

describe.each([
  ['family', '/login', '/auth/login', 'Ingresar'],
  ['administration', '/admin/login', '/auth/admin/login', 'Continuar'],
])('a new attempt after a refused %s login', (_access, route, url, button) => {
  it('goes to the first invalid field and drops the old notice', async () => {
    const user = userEvent.setup();
    await refusedOnce(user, route, url, button);
    await user.clear(email());
    await user.click(screen.getByRole('button', { name: button }));
    await waitFor(() => expect(email()).toHaveFocus());
    await settle();
    expect(email()).toHaveFocus();
    expect(email()).toHaveAttribute('aria-invalid', 'true');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('goes to the password when it is the only invalid field', async () => {
    const user = userEvent.setup();
    await refusedOnce(user, route, url, button);
    await user.clear(password());
    await user.click(screen.getByRole('button', { name: button }));
    await waitFor(() => expect(password()).toHaveFocus());
    await settle();
    expect(password()).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('behaves the same from the keyboard, and Tab goes on from that field', async () => {
    const user = userEvent.setup();
    await refusedOnce(user, route, url, button);
    await user.clear(email());
    await user.type(email(), '{Enter}');
    await settle();
    expect(email()).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    await user.tab();
    expect(password()).toHaveFocus();
  });

  it('focuses the notice of this attempt, not the one before, when the next one is also refused', async () => {
    const user = userEvent.setup();
    await refusedOnce(user, route, url, button);
    const earlier = screen.getByRole('alert');
    // No override here: it would answer at once and skip the hold. The server itself refuses these credentials.
    const held = backend.hold('post', url);

    await user.type(password(), '{Enter}');

    // While it is on its way there is no notice to go to: the one before is gone and the focus stays where the person is.
    await waitFor(() => expect(earlier).not.toBeInTheDocument());
    await settle();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(password()).toHaveFocus();

    held.release();

    const latest = await screen.findByRole('alert');
    expect(latest).not.toBe(earlier);
    await waitFor(() => expect(latest).toHaveFocus());
    await settle();
    expect(latest).toHaveFocus();
  });

  it('says why this attempt failed, not the one before, when the connection drops', async () => {
    const user = userEvent.setup();
    await refusedOnce(user, route, url, button);
    const refusal = screen.getByRole('alert').textContent!;
    backend.override('post', url, 'network', { once: true });

    await user.type(password(), '{Enter}');

    await waitFor(() => expect(screen.getByRole('alert').textContent).not.toBe(refusal));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveFocus());
  });
});
