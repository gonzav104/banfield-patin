import { useEffect, useRef } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';

/**
 * Shown instead of the whole protected area while the identity cannot be verified: no screen, dialog or private value
 * stays mounted. Only the operations a responsibility screen had prepared are preserved, out of the document.
 */
export function UnverifiedSession({ retry }: { retry: () => void }) {
  const notice = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const focused = document.activeElement;
    if (!focused || focused === document.body) notice.current?.focus();
  }, []);

  return (
    <div ref={notice} tabIndex={-1} className="mx-auto max-w-xl space-y-3 p-4">
      <Alert tone="warning">
        No pudimos confirmar tu sesión. Lo que estabas preparando se conserva, pero no se muestra ni se envía hasta
        confirmarla.
      </Alert>
      <Button onClick={() => { notice.current?.focus(); retry(); }}>Volver a confirmar la sesión</Button>
    </div>
  );
}
