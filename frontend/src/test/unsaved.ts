import { screen } from '@testing-library/react';
import type userEvent from '@testing-library/user-event';

/** Whether the browser would warn before closing or reloading the tab (M6: unsaved changes). */
export function warnsBeforeLeaving(): boolean {
  const event = new Event('beforeunload', { cancelable: true });
  window.dispatchEvent(event);
  return event.defaultPrevented;
}

export const unsavedPanel = () => screen.queryByRole('group', { name: 'Cambios sin guardar' });

/** Follows an in-app link, as a person leaving the screen would; returns the question that stopped them. */
export async function tryToLeave(user: ReturnType<typeof userEvent.setup>): Promise<HTMLElement> {
  await user.click(document.querySelector<HTMLAnchorElement>('a[href^="/"]')!);
  return screen.getByRole('group', { name: 'Cambios sin guardar' });
}
