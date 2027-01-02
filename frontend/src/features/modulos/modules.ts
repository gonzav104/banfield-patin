import { useQuery } from '@tanstack/react-query';
import { z } from 'zod';
import { useSession } from '@/features/auth/session';
import { apiGet } from '@/lib/http';
import { readLost } from '@/lib/api-error';

export const modulesKey = ['modulos'] as const;

export type ModuleKey =
  | 'competencias' | 'confirmacionLista' | 'solicitudes' | 'responsabilidades' | 'correcciones' | 'empadronamiento' | 'perfil' | 'adultos' | 'contacto'
  | 'altaResponsables' | 'gestionCuentas' | 'plantillas' | 'cargaPlantillas' |
  'accesoPlantillas' | 'cargaDocumentos';

export type ModuleState = 'ACTIVO' | 'CONSULTA';

const response = z.object({ modulos: z.record(z.string(), z.enum(['ACTIVO', 'CONSULTA'])) });

export interface Modules {
  status: 'loading' | 'error' | 'ready';
  /** Undefined while unknown, after an error and for a module that is not offered: nothing unchecked is ever enabled. */
  stateOf: (key: ModuleKey) => ModuleState | undefined;
  offered: (key: ModuleKey) => boolean;
  active: (key: ModuleKey) => boolean;
  error: unknown;
  retry: () => void;
}

/**
 * What the backend offers this session (`GET /api/modulos`), for both portals. Read once per session: the flags only change
 * when the server restarts, and an operation answering that its module is off invalidates it (see the app providers). The key
 * carries the whole identity, and signing out or changing it drops every private query, so nothing crosses users or schools.
 */
export function useModules(): Modules {
  const session = useSession();
  const user = session.status === 'authenticated' ? session.user : null;
  const query = useQuery({
    queryKey: [...modulesKey, user?.rol, user?.id, user?.escuelaId ?? null, user?.familiaId ?? null],
    queryFn: async () => response.parse(await apiGet('/modulos')).modulos,
    enabled: !!user,
    staleTime: Infinity,
    gcTime: user ? Infinity : 0, // without a session nothing is left in the cache
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    retryOnMount: false, // a failed read is retried by the person, not by each screen that opens
  });
  // What was already read still holds through an outage: a screen with something typed is not taken away.
  const status = readLost(query) ? 'error' : query.data ? 'ready' : 'loading';
  const stateOf = (key: ModuleKey) => (status === 'ready' ? query.data?.[key] : undefined);
  return {
    status,
    stateOf,
    offered: (key) => stateOf(key) !== undefined,
    active: (key) => stateOf(key) === 'ACTIVO',
    error: query.error,
    retry: () => void query.refetch(),
  };
}
