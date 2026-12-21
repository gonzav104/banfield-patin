import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { Dialog } from './dialog';

function Harness({ onClose = () => undefined, busy = false }: { onClose?: () => void; busy?: boolean }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>Abrir</button>
      {open ? (
        <Dialog title="Confirmar baja" description="Esta acción no se puede deshacer." onClose={() => { onClose(); setOpen(false); }} dismissible={!busy}>
          <button type="button">Cancelar</button>
          <button type="button">Confirmar</button>
        </Dialog>
      ) : null}
    </>
  );
}

describe('Dialog (native <dialog>)', () => {
  it('is a modal named by its title and described by its description, focus goes inside', async () => {
    render(<Harness />);
    await userEvent.click(screen.getByRole('button', { name: 'Abrir' }));
    const dialog = screen.getByRole('dialog', { name: 'Confirmar baja' });
    expect(dialog).toHaveAccessibleDescription('Esta acción no se puede deshacer.');
    expect(dialog).toHaveAttribute('open');
    expect(dialog.contains(document.activeElement)).toBe(true);
  });

  it('Escape closes it and the focus returns to the control that opened it', async () => {
    const onClose = vi.fn();
    render(<Harness onClose={onClose} />);
    const opener = screen.getByRole('button', { name: 'Abrir' });
    await userEvent.click(opener);
    await userEvent.keyboard('{Escape}');
    expect(onClose).toHaveBeenCalledOnce();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(opener).toHaveFocus();
  });

  it('a non-dismissible dialog (work in progress) ignores Escape', async () => {
    const onClose = vi.fn();
    render(<Harness onClose={onClose} busy />);
    await userEvent.click(screen.getByRole('button', { name: 'Abrir' }));
    await userEvent.keyboard('{Escape}');
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});
