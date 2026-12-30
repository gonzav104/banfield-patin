import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, renderApp } from '@/test/render';
import { useSubmitFeedback } from './submit-feedback';

// A3: on a phone the reason of a rejected save stayed above the screen, and the keyboard focus was lost.
let backend: FakeBackend;
const scrolled: Element[] = [];

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  scrolled.length = 0;
  Element.prototype.scrollIntoView = function scrollIntoView(this: Element) {
    scrolled.push(this);
  };
});
afterEach(() => {
  delete (Element.prototype as Partial<Element>).scrollIntoView;
});

async function openForm(user: UserEvent) {
  backend.signIn(admin.email);
  renderApp('/admin/deportistas/nuevo');
  await screen.findByRole('heading', { name: 'Nuevo deportista' });
  await user.type(screen.getByLabelText(/^DNI/), '30111322');
  await user.type(screen.getByLabelText(/^Nombre/), 'Lucía');
  await user.type(screen.getByLabelText(/^Apellido/), 'Sintética');
}

const submit = (user: UserEvent) => user.click(screen.getByRole('button', { name: 'Crear deportista' }));

describe('feedback after sending a form (A3)', () => {
  it('brings the reason of a rejected save into view and focuses it', async () => {
    const user = userEvent.setup();
    await openForm(user);
    backend.override('post', '/admin/deportistas', { status: 409, body: { codigo: 'CONFLICTO_CONCURRENCIA', mensaje: 'x' } }, { once: true });
    await submit(user);
    const alert = await screen.findByRole('alert');
    await waitFor(() => expect(alert).toHaveFocus());
    expect(scrolled).toContain(alert);
  });

  it.each([
    ['its result is unknown', { status: 500 }],
    ['the data changed meanwhile', { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'x' } }],
  ])('also reveals the reason when the save button stays disabled because %s', async (_why, answer) => {
    const user = userEvent.setup();
    backend.signIn(admin.email);
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Paz', dni: '30111322', cuil: '20301113227', fechaNacimiento: '2012-05-04' });
    renderApp(`/admin/deportistas/${athlete.id}/editar`);
    await screen.findByRole('heading', { name: 'Editar deportista' });
    await waitFor(() => expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Ana'));
    await user.type(screen.getByLabelText(/^Nombre/), ' Sintética');
    backend.override('put', `/admin/deportistas/${athlete.id}`, answer, { once: true });
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }));

    const alert = await screen.findByRole('alert');
    expect(screen.getByRole('button', { name: 'Guardar cambios' })).toBeDisabled();
    await waitFor(() => expect(alert).toHaveFocus());
    expect(scrolled).toContain(alert);
  });

  it('goes to the field the server rejected, also when there is no notice above', async () => {
    const user = userEvent.setup();
    await openForm(user);
    backend.override('post', '/admin/deportistas', { status: 409, body: { codigo: 'DNI_DUPLICADO', mensaje: 'x' } }, { once: true });
    await submit(user);
    const dni = screen.getByLabelText(/^DNI/);
    await waitFor(() => expect(dni).toHaveAttribute('aria-invalid', 'true'));
    await waitFor(() => expect(dni).toHaveFocus());
    expect(scrolled).toContain(dni);
  });

  it('goes to the first invalid field when the form itself rejects it, also on a second attempt', async () => {
    const user = userEvent.setup();
    await openForm(user);
    await user.clear(screen.getByLabelText(/^Nombre/));
    await submit(user);
    const nombre = screen.getByLabelText(/^Nombre/);
    await waitFor(() => expect(nombre).toHaveFocus());
    await submit(user);
    await waitFor(() => expect(nombre).toHaveFocus());
  });
});

// The follower on its own, with each state of a form set by hand: what a real screen only goes through for an instant.
function Harness({ sending = false, rejected = false, standing = false, invalid = false }: {
  sending?: boolean; rejected?: boolean; standing?: boolean; invalid?: boolean;
}) {
  useSubmitFeedback();
  return (
    <section data-feedback-scope>
      {standing ? <p role="alert">Standing</p> : null}
      <form onSubmit={(event) => event.preventDefault()}>
        {rejected ? <p role="alert">Rejected</p> : null}
        <input aria-label="Name" aria-invalid={invalid || undefined} />
        <button type="submit" disabled={sending} aria-busy={sending}>
          Save
        </button>
      </form>
    </section>
  );
}

const settle = () => act(() => new Promise<void>((resolve) => setTimeout(resolve, 120)));

async function send(standing = false) {
  const user = userEvent.setup();
  const view = render(<Harness standing={standing} />);
  const button = screen.getByRole('button', { name: 'Save' });
  await user.click(button);
  return { user, view, button };
}

describe('following a form while it sends (A3)', () => {
  it('goes to an invalid field before a notice the form was already showing', async () => {
    const user = userEvent.setup();
    const view = render(<Harness rejected />);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    view.rerender(<Harness rejected invalid />);
    await waitFor(() => expect(screen.getByLabelText('Name')).toHaveFocus());
  });

  it('gives the focus back to the button that was disabled while sending', async () => {
    const { view, button } = await send();
    // A browser drops the focus of a button that gets disabled. jsdom does not, and ignores blur() once it is disabled.
    act(() => button.blur());
    view.rerender(<Harness sending />);
    view.rerender(<Harness />);
    await waitFor(() => expect(button).toHaveFocus());
  });

  it('waits for the sending to end before it goes to the reason', async () => {
    const { view } = await send();
    view.rerender(<Harness sending rejected />);
    await settle();
    expect(screen.getByRole('alert')).not.toHaveFocus();
    view.rerender(<Harness rejected />);
    await waitFor(() => expect(screen.getByRole('alert')).toHaveFocus());
  });

  it('does not take a notice that was already next to the form as the answer', async () => {
    const { view, button } = await send(true);
    view.rerender(<Harness standing sending />);
    view.rerender(<Harness standing />);
    await settle();
    expect(screen.getByRole('alert')).not.toHaveFocus();
    expect(button).toHaveFocus();
  });

  it.each([
    ['pressed a key', (user: UserEvent) => user.keyboard('{Shift}')],
    ['touched the screen', (user: UserEvent) => user.pointer({ keys: '[TouchA]', target: document.body })],
  ])('leaves the person alone once they %s', async (_what, moveOn) => {
    const { user, view } = await send();
    view.rerender(<Harness sending />);
    await moveOn(user);
    view.rerender(<Harness rejected />);
    await settle();
    expect(screen.getByRole('alert')).not.toHaveFocus();
  });
});
