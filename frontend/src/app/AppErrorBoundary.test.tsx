import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AppErrorBoundary } from './AppErrorBoundary';

function Broken(): never {
  throw new Error('TypeError: detalle interno');
}

describe('unexpected error (A2)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows a way out instead of a blank page, without technical details', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const reload = vi.fn();
    render(
      <AppErrorBoundary reload={reload}>
        <Broken />
      </AppErrorBoundary>,
    );
    const heading = screen.getByRole('heading', { name: 'Algo salió mal' });
    expect(heading).toHaveFocus();
    expect(document.title).toBe('Algo salió mal · Banfield Patín');
    expect(document.body).not.toHaveTextContent('detalle interno');
    expect(screen.getByRole('link', { name: 'Ir al inicio' })).toHaveAttribute('href', '/');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Volver a cargar' }));
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('renders its content while nothing fails', () => {
    render(
      <AppErrorBoundary>
        <p>contenido</p>
      </AppErrorBoundary>,
    );
    expect(screen.getByText('contenido')).toBeInTheDocument();
  });
});
