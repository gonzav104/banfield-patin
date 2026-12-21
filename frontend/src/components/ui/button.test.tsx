import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Button } from './button';

describe('Button', () => {
  it('keeps its previous behavior: type=button by default, primary look, clickable', async () => {
    const onClick = vi.fn();
    render(<Button onClick={onClick}>Guardar</Button>);
    const button = screen.getByRole('button', { name: 'Guardar' });
    expect(button).toHaveAttribute('type', 'button');
    expect(button.className).toContain('bg-accent');
    await userEvent.click(button);
    expect(onClick).toHaveBeenCalledOnce();
  });

  it.each([['danger', 'border-red-300'], ['soft', 'text-accent-fg'], ['dark', 'bg-night'], ['outline', 'border-line']] as const)(
    'renders the %s variant',
    (variant, expected) => {
      render(<Button variant={variant}>Acción</Button>);
      expect(screen.getByRole('button').className).toContain(expected);
    },
  );

  it('icon size is a square 44 px target that needs an accessible name', () => {
    render(<Button size="icon" variant="ghost" aria-label="Cerrar"><span aria-hidden="true">×</span></Button>);
    const button = screen.getByRole('button', { name: 'Cerrar' });
    expect(button.className).toContain('size-11');
  });

  it('loading disables the button, announces the busy state, shows a spinner and does not fire clicks', async () => {
    const onClick = vi.fn();
    render(<Button loading onClick={onClick}>Guardar</Button>);
    const button = screen.getByRole('button', { name: /Guardar/ });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute('aria-busy', 'true');
    expect(button.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
    await userEvent.click(button);
    expect(onClick).not.toHaveBeenCalled();
  });

  it('asChild keeps styling a link without forcing a button type, and forwards props', () => {
    render(<Button asChild><a href="/deportistas" data-probe="x">Ir</a></Button>);
    const link = screen.getByRole('link', { name: 'Ir' });
    expect(link).not.toHaveAttribute('type');
    expect(link).toHaveAttribute('data-probe', 'x');
    expect(link.className).toContain('bg-accent');
  });

  it('not loading leaves aria-busy off', () => {
    render(<Button>Guardar</Button>);
    expect(screen.getByRole('button')).not.toHaveAttribute('aria-busy');
  });
});
