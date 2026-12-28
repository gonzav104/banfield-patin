import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/lib/api-error';
import { ReadFailure } from './read-failure';

const show = (error: unknown, onRetry = vi.fn()) => {
  render(<ReadFailure error={error} fallback="No pudimos cargar los indicadores." onRetry={onRetry} />);
  return onRetry;
};

describe('failed read (M5)', () => {
  it.each([
    ['network', null, 'No pudimos conectar con el servidor. Revisá tu conexión e intentá de nuevo.'],
    ['server', 500, 'Ocurrió un problema en el servidor. Intentá de nuevo en unos minutos.'],
    ['unavailable', 503, 'El servicio no está disponible por el momento. Intentá de nuevo en unos instantes.'],
    ['unknown', 418, 'No pudimos cargar los indicadores.'],
  ] as const)('says a %s failure with its text and lets the person retry', async (kind, status, text) => {
    const onRetry = show(new ApiError(kind, 'x', { status }));
    expect(screen.getByRole('alert')).toHaveTextContent(text);
    await userEvent.setup().click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it.each([
    ['forbidden', 403, 'No pudimos cargar los indicadores.'],
    ['unknown', 404, 'No pudimos cargar los indicadores.'],
  ] as const)('does not offer to retry what a retry cannot change (%s %i)', (kind, status, text) => {
    show(new ApiError(kind, 'x', { status }));
    expect(screen.getByRole('alert')).toHaveTextContent(text);
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
