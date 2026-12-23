import type { z } from 'zod';
import { Status, type StatusTone } from '@/components/ui/status';
import { etiquetasEstado, type estadoSolicitud } from './lectura';

type Estado = z.infer<typeof estadoSolicitud>;

const tonos: Record<Estado, StatusTone> = { PENDIENTE: 'info', OBSERVADA: 'warning', APROBADA: 'ok', RECHAZADA: 'error', CANCELADA: 'neutral' };

/** The family reads what is expected of it («Para corregir»); the club reads the state of its inbox. */
export const etiquetasEstadoAdmin: Record<Estado, string> = {
  PENDIENTE: 'Pendiente',
  OBSERVADA: 'Observada',
  APROBADA: 'Aprobada',
  RECHAZADA: 'Rechazada',
  CANCELADA: 'Cancelada',
};

export function EstadoSolicitud({ estado, admin = false }: { estado: Estado; admin?: boolean }) {
  return <Status tone={tonos[estado]}>{(admin ? etiquetasEstadoAdmin : etiquetasEstado)[estado]}</Status>;
}
