import { Status } from '@/components/ui/status';

export function AthleteStatusBadge({ active }: { active: boolean }) {
  return <Status tone={active ? 'ok' : 'neutral'}>{active ? 'Activo' : 'Inactivo'}</Status>;
}
