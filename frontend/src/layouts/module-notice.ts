import { TEMPLATES_PATH } from '@/features/admin-plantillas/location';
import { COMPETITIONS_READ_ONLY, ENROLLMENT_READ_ONLY } from '@/features/modulos/messages';
import { useModules } from '@/features/modulos/modules';
import { inEnrollmentArea } from './admin-nav';

/** What an administration screen says while its module is read-only. */
export function useModuleNotice(pathname: string): string | null {
  const modules = useModules();
  if (inEnrollmentArea(pathname) && modules.stateOf('empadronamiento') === 'CONSULTA') return ENROLLMENT_READ_ONLY;
  const competitions = pathname === '/admin/competencias' || (pathname.startsWith('/admin/competencias/') && pathname !== TEMPLATES_PATH);
  // «Nueva competencia» explains it itself, without a form.
  if (competitions && pathname !== '/admin/competencias/nueva' && modules.stateOf('competencias') === 'CONSULTA') return COMPETITIONS_READ_ONLY;
  return null;
}
