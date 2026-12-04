import { Navigate, Outlet, useLocation } from 'react-router-dom';
import type { Rol } from './roles';
import { ForbiddenScreen, LoadingScreen, UnavailableScreen } from './screens';
import { useDiscardOnNavigation } from './retention';
import { homePathFor, useSession, useSignedOutWhileMounted } from './session';
import { UnverifiedSession } from './UnverifiedSession';

export interface RedirectState {
  from?: string;
  expired?: boolean;
  /** Set by the registration screen after a successful sign-up. */
  registered?: boolean;
}

/** Only same-app paths inside the expected area are honoured: never an open redirect. */
export function safeReturnPath(from: string | undefined, area: '/familia' | '/admin'): string | null {
  if (!from || from.startsWith('//')) return null;
  return from === area || from.startsWith(`${area}/`) ? from : null;
}

/**
 * Protects an area by role and MFA state. The decision comes from the server-validated session
 * (`/api/auth/me`), never from hidden UI; the backend still authorises every request.
 */
export function RequireRole({ role }: { role: Rol }) {
  const session = useSession();
  const location = useLocation();
  const loginPath = role === 'ADMIN' ? '/admin/login' : '/login';
  const signedOut = useSignedOutWhileMounted();
  useDiscardOnNavigation(session.status === 'authenticated' && session.sinVerificar, location.pathname);

  switch (session.status) {
    case 'loading':
      return <LoadingScreen />;
    case 'unavailable':
      return <UnavailableScreen {...session} />;
    case 'anonymous':
      // After a sign-out the next account starts from its own home; a lost session returns to where it was.
      return <Navigate to={loginPath} replace state={signedOut ? undefined : ({ from: location.pathname } satisfies RedirectState)} />;
    case 'mfa-pending':
      // Password alone never opens the admin panel (nor any other area): finish the second factor first.
      return <Navigate to="/admin/mfa" replace state={{ from: role === 'ADMIN' ? location.pathname : undefined }} />;
    case 'authenticated':
      // An unverified identity comes first: its role proves nothing, so no screen built on it is offered.
      if (session.sinVerificar) return <UnverifiedSession retry={session.reverificar} />;
      if (session.user.rol !== role) {
        return <ForbiddenScreen homePath={homePathFor(session.user)} logoutRedirect={loginPath} />;
      }
      return <Outlet />;
  }
}

/** Login screens: a user who already holds a valid session is sent to their own area. */
export function PublicOnly({ area }: { area: 'family' | 'admin' }) {
  const session = useSession();
  const location = useLocation();
  const state = (location.state ?? {}) as RedirectState;

  if (session.status === 'loading') return <LoadingScreen />;
  if (session.status === 'mfa-pending' && area === 'admin') {
    return <Navigate to="/admin/mfa" replace state={{ from: state.from }} />;
  }
  if (session.status === 'authenticated') {
    const { user } = session;
    const mine = area === 'family' ? user.rol === 'FAMILIA' : user.rol === 'ADMIN';
    if (mine || area === 'family') {
      const target = safeReturnPath(state.from, user.rol === 'ADMIN' ? '/admin' : '/familia');
      return <Navigate to={target ?? homePathFor(user)} replace />;
    }
  }
  // Anonymous, unavailable (the form itself reports connection problems) or mismatched role: show the form.
  return <Outlet />;
}

/** Second-factor screen: only reachable with an ADMIN password-only session. */
export function RequireMfaPending() {
  const session = useSession();
  const signedOut = useSignedOutWhileMounted();
  const location = useLocation();
  const state = (location.state ?? {}) as RedirectState;

  switch (session.status) {
    case 'loading':
      return <LoadingScreen />;
    case 'unavailable':
      return <UnavailableScreen {...session} />;
    case 'anonymous':
      // Someone on the second-factor screen without a session lost it (the pending token lives only minutes).
      return <Navigate to="/admin/login" replace state={signedOut ? undefined : ({ expired: true } satisfies RedirectState)} />;
    case 'authenticated': {
      const target = safeReturnPath(state.from, '/admin');
      return <Navigate to={session.user.rol === 'ADMIN' ? (target ?? '/admin') : homePathFor(session.user)} replace />;
    }
    case 'mfa-pending':
      return <Outlet />;
  }
}
