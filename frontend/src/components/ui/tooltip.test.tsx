import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { TooltipProvider, useTooltip } from './tooltip';

function Item({ active }: { active: boolean }) {
  return <button type="button" {...useTooltip('Deportistas', active)}>D</button>;
}

describe('Tooltip', () => {
  it('shows on hover and keyboard focus, hides on leave/blur and on Escape', async () => {
    const user = userEvent.setup();
    render(<TooltipProvider><Item active /></TooltipProvider>);
    expect(screen.queryByRole('tooltip')).toBeNull();
    await user.hover(screen.getByRole('button'));
    expect(screen.getByRole('tooltip')).toHaveTextContent('Deportistas');
    await user.unhover(screen.getByRole('button'));
    expect(screen.queryByRole('tooltip')).toBeNull();
    await user.tab();
    expect(screen.getByRole('tooltip')).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('tooltip')).toBeNull();
  });

  it('flips to the left of its control when there is no room on the right (narrow screens)', async () => {
    const user = userEvent.setup();
    vi.spyOn(window, 'innerWidth', 'get').mockReturnValue(390);
    render(<TooltipProvider><Item active /></TooltipProvider>);
    vi.spyOn(screen.getByRole('button'), 'getBoundingClientRect').mockReturnValue({ left: 300, right: 344, top: 10, height: 44 } as DOMRect);
    await user.hover(screen.getByRole('button'));
    expect(screen.getByRole('tooltip').className).toContain('-translate-x-full');
  });

  it('renders in <body> (not clipped by scrolling containers) and does nothing when inactive or without a provider', async () => {
    const user = userEvent.setup();
    const { container, rerender } = render(<TooltipProvider><div style={{ overflow: 'hidden' }}><Item active /></div></TooltipProvider>);
    await user.hover(screen.getByRole('button'));
    expect(container.contains(screen.getByRole('tooltip'))).toBe(false);
    await user.unhover(screen.getByRole('button'));
    rerender(<TooltipProvider><Item active={false} /></TooltipProvider>);
    await user.hover(screen.getByRole('button'));
    expect(screen.queryByRole('tooltip')).toBeNull();
    rerender(<Item active />);
    await user.hover(screen.getByRole('button'));
    expect(screen.queryByRole('tooltip')).toBeNull();
  });
});
