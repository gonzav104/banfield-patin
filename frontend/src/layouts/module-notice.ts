import { useQuery } from '@tanstack/react-query';
import { fetchAdminHome } from '@/features/admin-inicio/api';
import { adminHomeKey } from '@/features/admin-inicio/key';
import { TEMPLATES_PATH } from '@/features/admin-plantillas/location';
import { inEnrollmentArea } from './admin-nav';

const READ_ONLY = 'Podés consultar, pero no registrar cambios.';

/**
 * What an administration screen says while its module is off. It comes from the same read as the menu counters
 * (`GET /admin/inicio`), where a disabled module is `null`; enrolment is also `null` without an active season, so then nothing
 * is claimed.
 */
export function useModuleNotice(pathname: string): string | null {
  const home = useQuery({ queryKey: adminHomeKey, queryFn: fetchAdminHome, staleTime: 60_000, gcTime: 0 }).data;
  if (!home) return null;
  if (inEnrollmentArea(pathname) && home.temporada && home.empadronamientosPorEstado === null) return `El empadronamiento está deshabilitado. ${READ_ONLY}`;
  const competitions = pathname === '/admin/competencias' || (pathname.startsWith('/admin/competencias/') && pathname !== TEMPLATES_PATH);
  if (competitions && home.competencias === null) return `Las competencias están deshabilitadas. ${READ_ONLY}`;
  return null;
}
