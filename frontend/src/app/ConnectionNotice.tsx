import { onlineManager, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useSyncExternalStore } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { sessionKey } from '@/features/auth/session';
import { isServerSilent, subscribeServerSilence } from '@/lib/connection';
import { apiGet } from '@/lib/http';

/** Waits between checks while the server is silent: they grow and stay at the last one. */
const CHECK_DELAYS_MS = [5_000, 10_000, 20_000, 30_000];
/** A server that stayed up this long starts again from the shortest wait. */
const STEADY_MS = 60_000;

const subscribeOnline = (notify: () => void) => onlineManager.subscribe(notify);
const isOnline = () => onlineManager.isOnline();

/** The token read is public, changes nothing and is what every write asks for first; its answer updates the state by itself. */
const checkServer = () => apiGet('/auth/csrf').catch(() => undefined);

/**
 * Reads again what failed, the session first. When the connection itself returns, `refetchOnReconnect` may already have started
 * reads before the session answers. Writes are never sent again.
 */
async function readAgain(queryClient: QueryClient): Promise<void> {
  await queryClient.refetchQueries({ queryKey: sessionKey, type: 'active' });
  await queryClient.refetchQueries({ type: 'active', predicate: (query) => query.state.status === 'error' });
}

/** One notice for the whole application: no connection, or a server that does not answer. */
export function ConnectionNotice() {
  const queryClient = useQueryClient();
  const online = useSyncExternalStore(subscribeOnline, isOnline);
  const silent = useSyncExternalStore(subscribeServerSilence, isServerSilent);
  const down = !online || silent;

  const wasDown = useRef(down);
  const recoveredAt = useRef(0);
  const checks = useRef(0);
  useEffect(() => {
    if (wasDown.current && !down) {
      recoveredAt.current = Date.now();
      void readAgain(queryClient);
    } else if (!wasDown.current && down && Date.now() - recoveredAt.current > STEADY_MS) {
      checks.current = 0;
    }
    wasDown.current = down;
  }, [down, queryClient]);

  useEffect(() => {
    if (!online || !silent) return undefined;
    let timer = 0;
    let stopped = false; // a check may still be under way when this loop ends: it must not schedule another one
    const schedule = () => {
      timer = window.setTimeout(() => {
        checks.current += 1;
        void checkServer().then(() => {
          if (!stopped && isServerSilent()) schedule();
        });
      }, CHECK_DELAYS_MS[Math.min(checks.current, CHECK_DELAYS_MS.length - 1)]);
    };
    schedule();
    return () => {
      stopped = true;
      window.clearTimeout(timer);
    };
  }, [online, silent]);

  if (!down) return null;
  // A strip of the whole width, above everything: it pushes the screen down and never covers it.
  return (
    <Alert tone="warning" className="rounded-none border-x-0 border-t-0 py-2">
      <div className="flex flex-col items-start gap-2 sm:flex-row sm:items-center sm:justify-center sm:gap-4">
        <p>
          {online
            ? 'El servidor no está respondiendo. Volvemos a comprobarlo solos; lo que ves puede estar desactualizado.'
            : 'Estás sin conexión a internet. Lo que ves puede estar desactualizado y no se puede guardar.'}
        </p>
        <Button
          variant="outline"
          className="shrink-0 whitespace-nowrap"
          onClick={() => {
            onlineManager.setOnline(navigator.onLine);
            void checkServer();
          }}
        >
          Reintentar ahora
        </Button>
      </div>
    </Alert>
  );
}
