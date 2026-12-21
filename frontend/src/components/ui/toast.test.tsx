import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ToastProvider, useToast } from './toast';

function Trigger() {
  const toast = useToast();
  return <button type="button" onClick={() => toast('Guardado')}>Guardar</button>;
}

describe('Toast', () => {
  beforeEach(() => vi.useFakeTimers({ shouldAdvanceTime: true }));
  afterEach(() => vi.useRealTimers());

  it('announces politely through a persistent role=status region and disappears by itself', () => {
    render(<ToastProvider><Trigger /></ToastProvider>);
    const region = screen.getByRole('status');
    expect(region).toHaveAttribute('aria-live', 'polite');
    expect(region).toBeEmptyDOMElement();
    act(() => screen.getByRole('button').click());
    expect(region).toHaveTextContent('Guardado');
    act(() => { vi.advanceTimersByTime(4600); });
    expect(region).toBeEmptyDOMElement();
  });

  it('is a no-op without a provider', () => {
    render(<Trigger />);
    act(() => screen.getByRole('button').click());
    expect(screen.queryByText('Guardado')).toBeNull();
  });
});
