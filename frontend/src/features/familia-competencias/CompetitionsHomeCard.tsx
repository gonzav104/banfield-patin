import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import type { FamilyIdentity } from '@/features/familia/identity';
import { cn } from '@/lib/utils';
import { useCompetitionsSummary } from './hooks';
import { formatDeadline, formatEventDay, isPending, pendingText, SECTION_TITLE } from './messages';

/** Home entry: the next answers to give and how many there are in all. Not shown while loading or with the module off. */
export function CompetitionsHomeCard({ identity }: { identity: FamilyIdentity }) {
  const competitions = useCompetitionsSummary(identity);
  const data = competitions.data;
  if (data ? !data.habilitado : !competitions.isError) return null;
  const pending = data?.resumen?.respuestasPendientes ?? 0;
  // A deadline may pass between the server's filter and its answer: what can no longer be answered is not offered.
  const open = (data?.contenido ?? []).filter((competition) => competition.deportistas.some(isPending));
  const hidden = (data?.totalElementos ?? 0) - open.length;

  return (
    <section aria-labelledby="competitions-title" className={cn('rounded-2xl border bg-surface p-5', pending > 0 ? 'border-2 border-amber-600' : 'border-line')}>
      <h2 id="competitions-title" className="text-lg font-bold">
        {SECTION_TITLE}
      </h2>
      <p className={cn('mt-1 text-sm', pending > 0 ? 'font-semibold text-amber-900' : 'text-muted')}>
        {!data ? 'No pudimos revisar si hay respuestas pendientes.' : pending > 0 ? pendingText(pending) : 'No tenés respuestas pendientes.'}
      </p>
      {open.length > 0 ? (
        <ul className="mt-3 divide-y divide-line">
          {open.map((competition) => (
            <li key={competition.id} className="break-words py-3 text-sm">
              <p className="font-bold">{competition.nombre}</p>
              <p className="text-muted">
                {formatEventDay(competition.fecha)} · {competition.lugar}
              </p>
              <p className="text-muted">Responder antes del {formatDeadline(competition.fechaLimiteConfirmacion)}</p>
              <p>
                Falta responder por{' '}
                {competition.deportistas
                  .filter(isPending)
                  .map((athlete) => `${athlete.nombre} ${athlete.apellido}`)
                  .join(', ')}
                .
              </p>
              <Link to={`/familia/competencias#competencia-${competition.id}`} className="inline-flex min-h-11 items-center font-semibold text-accent-fg underline">
                Responder<span className="sr-only"> por {competition.nombre}</span>
              </Link>
            </li>
          ))}
        </ul>
      ) : null}
      <Button asChild variant={pending > 0 ? 'primary' : 'outline'} className="mt-3">
        <Link to="/familia/competencias">{hidden > 0 ? `Ver todas las pendientes (${data!.totalElementos})` : 'Ver competencias'}</Link>
      </Button>
    </section>
  );
}
