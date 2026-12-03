import { fetchSession } from '@/features/auth/api';
import { identityKey } from '@/features/familia/identity';

export class CambioSesionSolicitud extends Error {}

export async function verificarFamiliaParaEnviar(cuenta: string, leer: typeof fetchSession = fetchSession): Promise<void> {
  const vigente = await leer();
  if (!vigente || vigente.rol !== 'FAMILIA' || vigente.mfaPendiente ||
      identityKey({ userId: vigente.id, familyId: vigente.familiaId ?? null }) !== cuenta) {
    throw new CambioSesionSolicitud();
  }
}
