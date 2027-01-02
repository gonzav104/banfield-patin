import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { useEffect, useState, type ReactNode } from 'react';
import { SesionSinVerificar } from '@/features/auth/api';
import { clearPrivateState, endSession, identityInDoubt, resetSessionCache, sessionKey } from '@/features/auth/session';
import { subscribeSessionSignals } from '@/features/auth/sessionSync';
import { modulesKey } from '@/features/modulos/modules';
import { reportAnswer } from '@/lib/connection';
import { setModuleOffListener, setSessionEventListener, setWriteBarrier } from '@/lib/http';
import { ThemeProvider } from '@/lib/theme';

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      // `always`: nothing is paused while offline. A paused read loads forever, and a paused write is sent on its own later.
      queries: { retry: false, refetchOnWindowFocus: true, refetchOnReconnect: true, networkMode: 'always' },
      // Mutation variables hold passwords, TOTP codes and the enrolment secret: never keep them cached after use.
      mutations: { retry: false, gcTime: 0, networkMode: 'always' },
    },
  });
}

/**
 * Wires the HTTP client and the other tabs to the session cache:
 * - 401 NO_AUTENTICADO on any request, or a logout in another tab: drop the identity and every cached private value,
 *   so route guards send the user to login.
 * - 401 without a code on an authenticated request: re-check /api/auth/me (503 or no connection keep the session).
 * - No write is dispatched while the identity is waiting to be verified, except signing out.
 * - A sign-in in another tab: the shared cookie may now belong to someone else; drop private data and re-check.
 */
export function AppProviders({ children, client }: { children: ReactNode; client?: QueryClient }) {
  const [queryClient] = useState(() => client ?? createQueryClient());

  useEffect(() => {
    setSessionEventListener((event) => {
      if (event === 'lost') {
        endSession(queryClient);
      } else {
        void queryClient.invalidateQueries({ queryKey: sessionKey });
      }
    });
    setModuleOffListener(() => void queryClient.invalidateQueries({ queryKey: modulesKey }));
    setWriteBarrier(() => {
      if (identityInDoubt(queryClient)) throw new SesionSinVerificar();
    });
    const unsubscribe = subscribeSessionSignals((signal) => {
      if (signal.type === 'logout') {
        resetSessionCache(queryClient);
      } else {
        clearPrivateState(queryClient);
        void queryClient.invalidateQueries({ queryKey: sessionKey });
      }
    });
    return () => {
      setSessionEventListener(null);
      setWriteBarrier(null);
      setModuleOffListener(null);
      unsubscribe();
      reportAnswer();
    };
  }, [queryClient]);

  return (
    <ThemeProvider>
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    </ThemeProvider>
  );
}
