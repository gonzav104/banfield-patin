import { schoolDateTime } from '@/lib/school-time';
import type { InvitationStatus } from './schemas';

export const STATUS_LABEL: Record<InvitationStatus, string> = {
  PENDIENTE: 'Pendiente',
  USADA: 'Usada',
  REVOCADA: 'Revocada',
  EXPIRADA: 'Vencida',
};

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? '—' : schoolDateTime(date);
}
