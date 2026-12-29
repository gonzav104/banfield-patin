import { useQuery } from '@tanstack/react-query';
import { banderaApagadaC5 } from '@/features/correcciones-familia/lectura';
import { apiCorrecciones } from '@/features/correcciones-familia/rutas';
import { banderaApagadaC4, rutaApiResponsabilidades } from '@/features/responsabilidades-familia/lectura';
import { rutaApiSolicitudes } from '@/features/solicitudes-familia/lectura';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';
import { identityKey, type FamilyIdentity } from './identity';

/**
 * Whether the portal offers a module that can be switched off. Each one already says so when asked for its own list, so no
 * other data is needed. Nothing is offered until the answer is in (in production all of them are off). Any other failure keeps
 * the entry: the screen behind it explains what happened and can retry. Only the yes or no is kept, never the list.
 */
function useModuleOffered(identity: FamilyIdentity | null, name: string, url: string, offCode: string): boolean {
  const probe = useQuery({
    queryKey: ['familia', identity ? identityKey(identity) : 'sin-sesion', 'modulo', name],
    queryFn: async () => {
      try {
        await apiGet(url);
        return true;
      } catch (error) {
        if (ApiError.from(error).code === offCode) return false;
        throw error; // says nothing about the module: whatever was known before stays
      }
    },
    enabled: !!identity?.familyId,
    // A module is switched on or off with the server: one answer lasts the visit.
    staleTime: Infinity,
    gcTime: Infinity,
  });
  return probe.data ?? probe.errorUpdateCount > 0;
}

export function useCorrectionsOffered(identity: FamilyIdentity | null) {
  return useModuleOffered(identity, 'correcciones', `${apiCorrecciones}?page=0&size=1`, banderaApagadaC5);
}

export function useFamilyModules(identity: FamilyIdentity | null) {
  return {
    solicitudes: useModuleOffered(identity, 'solicitudes', rutaApiSolicitudes, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO'),
    responsabilidades: useModuleOffered(identity, 'responsabilidades', `${rutaApiResponsabilidades}?page=0&size=1`, banderaApagadaC4),
    correcciones: useCorrectionsOffered(identity),
  };
}
