import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Tabs } from './tabs';

const items = [
  { id: 'datos', label: 'Datos', content: <p>Panel de datos</p> },
  { id: 'docs', label: 'Documentos', content: <p>Panel de documentos</p> },
  { id: 'aptos', label: 'Aptos', content: <p>Panel de aptos</p> },
];

describe('Tabs (WAI-ARIA tabs pattern)', () => {
  it('wires tablist, tabs and the visible panel; only the selected tab is in the tab order', () => {
    render(<Tabs label="Ficha" items={items} />);
    expect(screen.getByRole('tablist', { name: 'Ficha' })).toBeInTheDocument();
    const [first, second] = screen.getAllByRole('tab');
    expect(first).toHaveAttribute('aria-selected', 'true');
    expect(first).toHaveAttribute('tabindex', '0');
    expect(second).toHaveAttribute('aria-selected', 'false');
    expect(second).toHaveAttribute('tabindex', '-1');
    const panel = screen.getByRole('tabpanel');
    expect(panel).toHaveTextContent('Panel de datos');
    expect(panel).toHaveAttribute('aria-labelledby', first?.id);
    expect(first).toHaveAttribute('aria-controls', panel.id);
  });

  it('scrolls the row sideways so that a tab opened from outside is in view', () => {
    // jsdom has no layout: a 100 px row whose tabs are 80 px wide each.
    const rects = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (this: HTMLElement) {
      const index = [...(this.parentElement?.children ?? [])].indexOf(this);
      return this.getAttribute('role') === 'tab' ? new DOMRect(index * 80, 0, 80, 44) : new DOMRect(0, 0, 100, 44);
    });
    const { rerender } = render(<Tabs label="Ficha" items={items} value={items[0]!.id} />);
    expect(screen.getByRole('tablist').scrollLeft).toBe(0);
    rerender(<Tabs label="Ficha" items={items} value={items[2]!.id} />);
    expect(screen.getByRole('tablist').scrollLeft).toBe(140);
    rects.mockRestore();
  });

  it('arrows, Home and End move selection and focus, wrapping around', async () => {
    const user = userEvent.setup();
    render(<Tabs label="Ficha" items={items} />);
    const tabs = screen.getAllByRole('tab');
    tabs[0]?.focus();
    await user.keyboard('{ArrowRight}');
    expect(tabs[1]).toHaveFocus();
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel de documentos');
    await user.keyboard('{End}');
    expect(tabs[2]).toHaveFocus();
    await user.keyboard('{ArrowRight}');
    expect(tabs[0]).toHaveFocus();
    await user.keyboard('{ArrowLeft}');
    expect(tabs[2]).toHaveFocus();
    await user.keyboard('{Home}');
    expect(tabs[0]).toHaveFocus();
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel de datos');
  });

  it('clicking selects, reports the change and supports a controlled value', async () => {
    const onChange = vi.fn();
    const { rerender } = render(<Tabs label="Ficha" items={items} value="datos" onValueChange={onChange} />);
    await userEvent.click(screen.getByRole('tab', { name: 'Aptos' }));
    expect(onChange).toHaveBeenCalledWith('aptos');
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel de datos'); // controlled: parent decides
    rerender(<Tabs label="Ficha" items={items} value="aptos" onValueChange={onChange} />);
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Panel de aptos');
  });
});
