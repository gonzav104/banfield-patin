import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '@/lib/api-error';
import { endSessionEpoch } from '@/lib/http';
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

/** Per client: `change` moves whenever a session check is superseded; `signOuts` counts explicit sign-outs. */
const marks = new WeakMap<QueryClient, { change: number; signOuts: number }>();

function marksOf(queryClient: QueryClient) {
  let value = marks.get(queryClient);
  if (!value) marks.set(queryClient, (value = { change: 0, signOuts: 0 }));
  return value;
}

/** True once the session was signed out while the calling guard was mounted: that redirect carries nothing over. */
export function useSignedOutWhileMounted(): boolean {
  const queryClient = useQueryClient();
  const [seen] = useState(() => marksOf(queryClient).signOuts);
  return marksOf(queryClient).signOuts !== seen;
}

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
  const state = marksOf(queryClient);
  const ticket = ++state.change;
  // A newer check, a sign-in or the end of the session leaves this one without effect: its late answer changes nothing.
  const superseded = () => state.change !== ticket;
  const current = () => queryClient.getQueryData<AuthUser | null>(sessionKey) ?? null;
  let user: AuthUser | null;
  try {
    user = await (known && !known.mfaPendiente ? verificarSesion() : fetchSession());
    if (superseded()) return current();
  } catch (error) {
    if (superseded()) return current();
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

/**
 * The server said the session is gone: drop the identity and every cached private value. The session entry stays, since
 * mounted guards observe it. An anonymous visitor has no session to end, so public requests in flight are left alone.
 */
export function endSession(queryClient: QueryClient): void {
  marksOf(queryClient).change += 1;
  if (queryClient.getQueryData(sessionKey)) endSessionEpoch();
  discardRetained(queryClient);
  clearPrivateState(queryClient);
  queryClient.setQueryData(sessionKey, null);
}

/**
 * The session was signed out, here or in another tab: end it, drop pending mutations too and cancel a session check in
 * flight, so that its late answer cannot restore it.
 */
export function resetSessionCache(queryClient: QueryClient): void {
  const cancelled = queryClient.cancelQueries({ queryKey: sessionKey });
  marksOf(queryClient).signOuts += 1;
  endSession(queryClient);
  queryClient.getMutationCache().clear();
  // Cancelling restores what the entry held before that check, so anonymous is set again once it has settled.
  void cancelled.then(() => queryClient.setQueryData(sessionKey, null));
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
  if (previous) endSessionEpoch();
  clearPrivateState(queryClient); // removing a query also aborts its in-flight request, so late responses are discarded
}

/** A new identity (or a privilege upgrade) starts from an empty cache, and other tabs are told to re-check. */
function startSession(queryClient: QueryClient, user: AuthUser): void {
  marksOf(queryClient).change += 1;
  dropPrivateStateIfIdentityChanged(queryClient, user);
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
