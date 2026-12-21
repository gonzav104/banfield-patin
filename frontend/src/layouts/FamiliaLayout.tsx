import { useMemo } from 'react';
import { useMatch } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { useSession } from '@/features/auth/session';
import { useFamilyAccount } from '@/features/familia/account';
import { COMPETITIONS_PAGE_SIZE, COMPETITIONS_SUMMARY_SIZE } from '@/features/familia-competencias/api';
import { useCompetitions } from '@/features/familia-competencias/hooks';
import { COMPETITIONS_PATH, FAMILIA_SHELL, familiaShellWithout } from './familia-nav';
import { useFamilyCompetitionCount } from './nav-counters';
import { AppShell } from './shell/AppShell';
import { withBadges } from './shell/nav';

/** Family portal: the shared AppShell configured with the family entries and the «Competencias» counter. */
export function FamiliaLayout() {
  const session = useSession();
  const account = useFamilyAccount();
  // Share the visible page's query. On direct entry elsewhere, request only the minimum page.
  const home = useMatch('/familia');
  const list = useMatch(COMPETITIONS_PATH);
  const size = home ? COMPETITIONS_SUMMARY_SIZE : list ? COMPETITIONS_PAGE_SIZE : 1;
  const competitions = useCompetitions(account?.identity ?? null, 0, size);
  const showCompetitions = !!competitions.data?.habilitado && !competitions.isError;
  const pendingCompetitions = useFamilyCompetitionCount(account?.identity ?? null, showCompetitions);
  const config = useMemo(
    () => withBadges(showCompetitions ? FAMILIA_SHELL : familiaShellWithout(COMPETITIONS_PATH), { [COMPETITIONS_PATH]: pendingCompetitions }),
    [showCompetitions, pendingCompetitions],
  );
  if (session.status !== 'authenticated') return null;
  const { user } = session;
  return (
    <AppShell
      config={config}
      account={{ name: `${user.nombre} ${user.apellido}`, email: user.email, roleLabel: 'Familia' }}
      logoutRedirect="/login"
      contentWidth="readable"
      notice={
        session.connectionIssue ? (
          <Alert tone="warning" className="mb-4">
            No pudimos actualizar tu sesión. Mostramos la última información conocida.
          </Alert>
        ) : null
      }
    />
  );
}
