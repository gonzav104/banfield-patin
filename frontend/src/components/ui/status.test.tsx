import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { Status } from './status';

describe('Status', () => {
  it.each(['ok', 'warning', 'error', 'info', 'neutral'] as const)('%s always pairs an icon with the text (never color alone)', (tone) => {
    const { container } = render(<Status tone={tone}>Aprobado</Status>);
    expect(screen.getByText('Aprobado')).toBeInTheDocument();
    expect(container.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
    expect(container.firstElementChild).toHaveAttribute('data-tone', tone);
  });

  it('has no live-region role: it labels a state, it does not announce changes', () => {
    render(<Status tone="ok">Activo</Status>);
    expect(screen.queryByRole('status')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });
});
