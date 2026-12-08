import { useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { newCorrectionPath, type SegmentoCorreccion } from './rutas';

/** A button, not a link: the athlete sheet never writes the athlete's id into the page. */
export function PedirCorreccion({ athleteId, kind, label }: { athleteId: string; kind: SegmentoCorreccion; label: string }) {
  const navigate = useNavigate();
  return <Button variant="outline" onClick={() => void navigate(newCorrectionPath(athleteId, kind))}>{label}</Button>;
}
