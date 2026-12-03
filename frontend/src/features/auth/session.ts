import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '@/lib/api-error';
import { captureRetained, discardRetained, replaceRetained } from './retention';
import { broadcastSessionSignal } from './sessionSync';
import {
  confirmMfa,
  enrollMfa,
  fetchSession,
  loginAdmin,
  loginFamily,
  logout,
  SesionSinVerificar,
  verificarSesion,
  verifyMfa,
  type AuthUser,
  type Credentials,
  type MfaEnrollment,
} from './api';

export const sessionKey = ['session'] as const;

export type SessionState =
  | { status: 'loading' }
  | { status: 'anonymous' }
  | { status: 'unavailable'; error: ApiError; retry: () => void }
  | { status: 'mfa-pending'; user: AuthUser; connectionIssue: boolean }
  | { status: 'authenticated'; user: AuthUser; connectionIssue: boolean; sinVerificar: boolean; reverificar: () => void };

/**
 * Server state for the session. A failed refresh (503, no connection) never discards a known user:
 * the session state is unknown, not closed, so we keep the last known identity and flag the problem. A 401 closes the
 * session, with one exception: a 401 without a code while a screen holds a prepared operation leaves the identity
 * unverified until a check succeeds or a definitive answer arrives.
 */
export function useSession(): SessionState {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: sessionKey,
    queryFn: () => readSession(queryClient),
    staleTime: 60_000,
    retry: false,
  });

  if (query.data) {
    const connectionIssue = query.isError;
    return query.data.mfaPendiente
      ? { status: 'mfa-pending', user: query.data, connectionIssue }
      : {
          status: 'authenticated', user: query.data, connectionIssue,
          sinVerificar: query.error instanceof SesionSinVerificar, reverificar: () => void query.refetch(),
        };
  }
  if (query.isError) {
    const error = query.error instanceof ApiError ? query.error : ApiError.from(query.error);
    return { status: 'unavailable', error, retry: () => void query.refetch() };
  }
  if (query.data === null) return { status: 'anonymous' };
  return { status: 'loading' };
}

/** True while the known identity is waiting to be verified again: nothing may be shown or written. */
export function identityInDoubt(queryClient: QueryClient): boolean {
  return queryClient.getQueryState(sessionKey)?.error instanceof SesionSinVerificar;
}

async function readSession(queryClient: QueryClient): Promise<AuthUser | null> {
  const known = queryClient.getQueryData<AuthUser | null>(sessionKey);
  const doubted = identityInDoubt(queryClient);
  let user: AuthUser | null;
  try {
    user = await (known && !known.mfaPendiente ? verificarSesion() : fetchSession());
  } catch (error) {
    // Only a successful or definitive answer ends the doubt: a later 503 or lost connection reveals nothing.
    if (doubted) throw new SesionSinVerificar();
    if (!(error instanceof SesionSinVerificar)) throw error;
    if (captureRetained(queryClient)) {
      clearPrivateState(queryClient);
      throw error;
    }
    user = null; // Nothing to preserve: this 401 closes the session like any other.
  }
  if (!user || user.mfaPendiente) discardRetained(queryClient);
  else if (known && identityOf(known) !== identityOf(user)) replaceRetained(queryClient);
  dropPrivateStateIfIdentityChanged(queryClient, user);
  return user;
}

/** Drops every cached server value: used when the session ends so nothing leaks to the next user. */
export function resetSessionCache(queryClient: QueryClient): void {
  discardRetained(queryClient);
  queryClient.clear();
  queryClient.setQueryData(sessionKey, null);
}

const isPrivateQuery = (query: { queryKey: readonly unknown[] }) => query.queryKey[0] !== sessionKey[0];

/** Drops cached private data but keeps the session entry (identity is about to be replaced or re-checked). */
export function clearPrivateState(queryClient: QueryClient): void {
  queryClient.removeQueries({ predicate: isPrivateQuery });
}

/** Who the session belongs to. mfaPendiente is excluded on purpose: a privilege upgrade is handled by startSession. */
export function identityOf(user: AuthUser | null | undefined): string {
  return user ? [user.id, user.rol, user.escuelaId ?? '', user.familiaId ?? ''].join('|') : 'anonymous';
}

/**
 * A /api/auth/me re-check can reveal that the shared cookie now belongs to someone else (another tab signed in)
 * while this tab still has private screens mounted. When the identity differs from the one in cache, every private
 * query is removed, which also aborts the ones in flight (their late responses are discarded).
 * The session entry is untouched, so this never triggers another /me.
 */
export function dropPrivateStateIfIdentityChanged(queryClient: QueryClient, next: AuthUser | null): void {
  const previous = queryClient.getQueryData<AuthUser | null>(sessionKey);
  if (previous === undefined || identityOf(previous) === identityOf(next)) return;
  clearPrivateState(queryClient); // removing a query also aborts its in-flight request, so late responses are discarded
}

/** A new identity (or a privilege upgrade) starts from an empty cache, and other tabs are told to re-check. */
function startSession(queryClient: QueryClient, user: AuthUser): void {
  discardRetained(queryClient);
  clearPrivateState(queryClient);
  queryClient.setQueryData(sessionKey, user);
  broadcastSessionSignal({ type: 'login' });
}

export function homePathFor(user: AuthUser): string {
  if (user.rol === 'ADMIN') return user.mfaPendiente ? '/admin/mfa' : '/admin';
  return '/familia';
}

export function useFamilyLogin() {
  const queryClient = useQueryClient();
  return useMutation<AuthUser, ApiError, Credentials>({
    mutationFn: loginFamily,
    onSuccess: (user) => startSession(queryClient, user),
  });
}

export function useAdminLogin() {
  const queryClient = useQueryClient();
  return useMutation<AuthUser, ApiError, Credentials>({
    mutationFn: loginAdmin,
    onSuccess: (user) => startSession(queryClient, user),
  });
}

const currentIdentity = (queryClient: QueryClient) => identityOf(queryClient.getQueryData<AuthUser | null>(sessionKey));

/** Captures who asks for a second-factor step; the returned check stops its dispatch for anyone else. */
function sameAccountGuard(queryClient: QueryClient): () => void {
  const actor = currentIdentity(queryClient);
  return () => {
    if (currentIdentity(queryClient) !== actor) throw new ApiError('unauthenticated', 'La identidad de la sesión cambió.', { code: 'IDENTIDAD_CAMBIADA' });
  };
}

export function useEnrollMfa() {
  const queryClient = useQueryClient();
  return useMutation<MfaEnrollment, ApiError, void>({ mutationFn: () => enrollMfa(sameAccountGuard(queryClient)) });
}

/** A code step completes the session of the account that sent it: a late answer never replaces or reopens another one. */
function useCodeStep(send: (code: string, beforeWrite: () => void) => Promise<AuthUser>) {
  const queryClient = useQueryClient();
  return useMutation<AuthUser, ApiError, string, string>({
    onMutate: () => currentIdentity(queryClient),
    mutationFn: (code) => send(code, sameAccountGuard(queryClient)),
    onSuccess: (user, _code, actor) => {
      if (currentIdentity(queryClient) === actor) startSession(queryClient, user);
    },
  });
}

export function useConfirmMfa() {
  return useCodeStep(confirmMfa);
}

export function useVerifyMfa() {
  return useCodeStep(verifyMfa);
}

/** Ends the session on the server first; local state is cleared only once the server confirmed it. */
export function useLogout(redirectTo: string) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  return useMutation<void, ApiError>({
    mutationFn: logout,
    onSuccess: () => {
      resetSessionCache(queryClient);
      broadcastSessionSignal({ type: 'logout' });
      void navigate(redirectTo, { replace: true });
    },
  });
}
