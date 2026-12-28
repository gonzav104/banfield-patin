import { screen } from '@testing-library/react';

/** Whether the browser would warn before closing or reloading the tab (M6: unsaved changes). */
export function warnsBeforeLeaving(): boolean {
  const event = new Event('beforeunload', { cancelable: true });
  window.dispatchEvent(event);
  return event.defaultPrevented;
}

export const unsavedPanel = () => screen.queryByRole('group', { name: 'Cambios sin guardar' });
