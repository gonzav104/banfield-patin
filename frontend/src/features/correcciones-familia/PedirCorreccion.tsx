import { useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { newAdultCorrectionPath, newCorrectionPath, type SegmentoCorreccion } from './rutas';

/** A button, not a link: the athlete sheet never writes the athlete's id into the page. */
export function PedirCorreccion({ athleteId, kind, label }: { athleteId: string; kind: SegmentoCorreccion; label: string }) {
  const navigate = useNavigate();
  return <Button variant="outline" onClick={() => void navigate(newCorrectionPath(athleteId, kind))}>{label}</Button>;
}

/** For a verified adult (C5-4). Where it was asked from travels in the history entry, only to offer the way back. */
export function PedirCorreccionAdulto({ tutorId, label, accessibleName, desde }: {
  tutorId: string; label: string; accessibleName?: string; desde: 'adultos' | 'mis-datos';
}) {
  const navigate = useNavigate();
  return (
    <Button type="button" variant="outline" aria-label={accessibleName}
      onClick={() => void navigate(newAdultCorrectionPath(tutorId), { state: { desde } })}>
      {label}
    </Button>
  );
}
