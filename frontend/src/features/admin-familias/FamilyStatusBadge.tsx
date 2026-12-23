import { Status } from '@/components/ui/status';

/** The state is written, never only colored. */
export function FamilyStatusBadge({ active }: { active: boolean }) {
  return <Status tone={active ? 'ok' : 'neutral'}>{active ? 'Activa' : 'Inactiva'}</Status>;
}
