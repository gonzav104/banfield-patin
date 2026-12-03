import { useState } from 'react';
import { useReplacedRetention } from './retention';

/** True once the signed-in account has been replaced while this screen, or what it had prepared, was still held. */
export function useAccountChanged(account: string | null): boolean {
  const replaced = useReplacedRetention();
  const [previous, remember] = useState(account);
  const [changed, mark] = useState(false);
  if (account && account !== previous) {
    remember(account);
    if (previous) mark(true);
  }
  return changed || replaced;
}

export const accountChangedNotice = 'Cambió la cuenta de esta sesión. Descartamos lo que no se había enviado con la anterior.';
