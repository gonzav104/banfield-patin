import { useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { fetchAdminHome } from '@/features/admin-inicio/api';
import { adminHomeKey } from '@/features/admin-inicio/key';
import { useSession } from '@/features/auth/session';
import { TEMPLATES_PATH } from '@/features/admin-plantillas/location';
import { useModules } from '@/features/modulos/modules';
import { ADMIN_SHELL } from './admin-nav';
import { withBadges, withoutPaths, type ShellConfig } from './shell/nav';

/** Counters are a hint, never a screen: a stale or failed read simply shows no number. */
const COUNTER_STALE_MS = 60_000;

/**
 * Administration menu with its pending counters. One read, the same one the home panel makes (`GET /admin/inicio`, same query
 * key, so it is shared and not repeated): `solicitudesFamiliaresPendientes`, `documentosPorRevisar` and `aptosPendientes` are already
 * `null` when the module is off, so a disabled module has neither number nor extra request. No polling.
 */
export function useAdminShell(): ShellConfig {
  const session = useSession();
  const home = useQuery({
    queryKey: adminHomeKey,
    queryFn: fetchAdminHome,
    enabled: session.status === 'authenticated' && session.user.rol === 'ADMIN',
    staleTime: COUNTER_STALE_MS,
    gcTime: 0, // private data: nothing stays cached once no screen shows it (same rule as the other administration reads)
  });
  const documents = home.data?.documentosPorRevisar;
  const aptos = home.data?.aptosPendientes;
  const requests = home.data?.solicitudesFamiliaresPendientes;
  const modules = useModules();
  const off = [
    !(modules.offered('solicitudes') || modules.offered('responsabilidades') || modules.offered('correcciones')) && '/admin/solicitudes-familiares',
    !modules.offered('empadronamiento') && '/admin/empadronamiento',
    !modules.offered('competencias') && '/admin/competencias',
    // Reached from «Competencias» when that section is there; the server says whether there is anything to do in the templates.
    (modules.offered('competencias') || !modules.offered('accesoPlantillas')) && TEMPLATES_PATH,
  ].filter(Boolean).join(' ');
  return useMemo(
    () => withBadges(withoutPaths(ADMIN_SHELL, off ? off.split(' ') : []), {
      '/admin/solicitudes-familiares': requests,
      '/admin/documentos/pendientes': documents,
      '/admin/aptos/pendientes': aptos,
    }),
    [off, requests, documents, aptos],
  );
}
