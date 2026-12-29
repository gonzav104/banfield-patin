import { useMemo } from 'react';
import { Alert } from '@/components/ui/alert';
import { useSession } from '@/features/auth/session';
import { useFamilyAccount } from '@/features/familia/account';
import { useFamilyModules } from '@/features/familia/modules';
import { useCompetitionsSummary } from '@/features/familia-competencias/hooks';
import { COMPETITIONS_PATH, FAMILIA_SHELL, familiaShellWithout } from './familia-nav';
import { AppShell } from './shell/AppShell';
import { withBadges } from './shell/nav';

/** Family portal: the shared AppShell configured with the family entries and the «Competencias» counter. */
export function FamiliaLayout() {
  const session = useSession();
  const account = useFamilyAccount();
  // The same read as the home card and the section counts, so the three always show the same number.
  const competitions = useCompetitionsSummary(account?.identity ?? null);
  // A failed update keeps the entry; only the number, which may be old, goes away.
  const showCompetitions = !!competitions.data?.habilitado;
  const pendingCompetitions = competitions.isError ? 0 : (competitions.data?.resumen?.respuestasPendientes ?? 0);
  const { solicitudes, responsabilidades, correcciones } = useFamilyModules(account?.identity ?? null);
  const config = useMemo(() => {
    const off = [
      !showCompetitions && COMPETITIONS_PATH,
      !solicitudes && '/familia/solicitudes',
      !responsabilidades && '/familia/responsabilidades',
      !correcciones && '/familia/correcciones',
    ].filter((path): path is string => !!path);
    return withBadges(off.length ? familiaShellWithout(off) : FAMILIA_SHELL, { [COMPETITIONS_PATH]: pendingCompetitions });
  }, [showCompetitions, solicitudes, responsabilidades, correcciones, pendingCompetitions]);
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
