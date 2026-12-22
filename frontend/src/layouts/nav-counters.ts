import { useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { fetchAdminHome } from '@/features/admin-inicio/api';
import { adminHomeKey } from '@/features/admin-inicio/key';
import { useSession } from '@/features/auth/session';
import { fetchFamilyPending } from '@/features/familia-pendientes/api';
import { familyPendingKey } from '@/features/familia-pendientes/key';
import type { FamilyIdentity } from '@/features/familia/identity';
import { ADMIN_SHELL } from './admin-nav';
import { withBadges, type ShellConfig } from './shell/nav';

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
  return useMemo(
    () => withBadges(ADMIN_SHELL, {
      '/admin/solicitudes-familiares': requests,
      '/admin/documentos/pendientes': documents,
      '/admin/aptos/pendientes': aptos,
    }),
    [requests, documents, aptos],
  );
}

/**
 * «Competencias» counter: competitions still waiting for an answer from this family. Reads `GET /familia/pendientes` — the
 * query the home page already makes, under the same key (identity-scoped, so another family never sees it) — and only when the
 * section is visible, so a module that is off costs nothing.
 */
export function useFamilyCompetitionCount(identity: FamilyIdentity | null, sectionVisible: boolean): number {
  const pending = useQuery({
    queryKey: identity ? familyPendingKey(identity) : ['familia', 'sin-sesion', 'pending'],
    queryFn: fetchFamilyPending,
    enabled: !!identity?.familyId && sectionVisible,
    gcTime: 0,
    staleTime: COUNTER_STALE_MS,
  });
  if (!sectionVisible || !pending.data?.habilitado) return 0;
  return pending.data.deportistas.reduce((total, athlete) => total + athlete.tareas.filter((task) => task.tipo === 'COMPETENCIA_SIN_RESPONDER').length, 0);
}
