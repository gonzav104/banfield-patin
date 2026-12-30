import { useMemo } from 'react';
import { Alert } from '@/components/ui/alert';
import { useSession } from '@/features/auth/session';
import { useFamilyAccount } from '@/features/familia/account';
import { useCompetitionsSummary } from '@/features/familia-competencias/hooks';
import { ModulesError } from '@/features/modulos/Modules';
import { useModules, type ModuleKey } from '@/features/modulos/modules';
import { COMPETITIONS_PATH, FAMILIA_SHELL } from './familia-nav';
import { AppShell } from './shell/AppShell';
import { withBadges, withoutPaths } from './shell/nav';

/** The entries that depend on a module. */
const ENTRY_MODULES: [string, ModuleKey][] = [
  [COMPETITIONS_PATH, 'competencias'],
  ['/familia/solicitudes', 'solicitudes'],
  ['/familia/mis-datos', 'perfil'],
  ['/familia/adultos', 'adultos'],
  ['/familia/responsabilidades', 'responsabilidades'],
  ['/familia/correcciones', 'correcciones'],
];

/** Family portal: the shared AppShell configured with the family entries and the «Competencias» counter. */
export function FamiliaLayout() {
  const session = useSession();
  const account = useFamilyAccount();
  const modules = useModules();
  // The same read as the home card and the section counts, so the three always show the same number.
  const answering = modules.active('competencias');
  const competitions = useCompetitionsSummary(account?.identity ?? null, answering);
  // A failed update keeps the entry; only the number, which may be old, goes away.
  const pendingCompetitions = !answering || competitions.isError ? 0 : (competitions.data?.resumen?.respuestasPendientes ?? 0);
  const off = ENTRY_MODULES.filter(([, module]) => !modules.offered(module)).map(([path]) => path).join(' ');
  const config = useMemo(
    () => withBadges(withoutPaths(FAMILIA_SHELL, off ? off.split(' ') : []), { [COMPETITIONS_PATH]: pendingCompetitions }),
    [off, pendingCompetitions],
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
        <>
          {session.connectionIssue ? (
            <Alert tone="warning" className="mb-4">
              No pudimos actualizar tu sesión. Mostramos la última información conocida.
            </Alert>
          ) : null}
          <ModulesError />
        </>
      }
    />
  );
}
