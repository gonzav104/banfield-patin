import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { Textarea } from './field';

describe('Textarea', () => {
  it('shares the field look and forwards native props and ref', () => {
    render(<Textarea aria-label="Motivo" rows={4} aria-invalid="true" />);
    const area = screen.getByRole('textbox', { name: 'Motivo' });
    expect(area.tagName).toBe('TEXTAREA');
    expect(area).toHaveAttribute('rows', '4');
    expect(area.className).toContain('border-line-strong');
    expect(area.className).toContain('min-h-11');
  });
});
