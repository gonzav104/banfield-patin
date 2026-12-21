import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import type { FamilyIdentity } from '@/features/familia/identity';
import { cn } from '@/lib/utils';
import { useCompetitionsSummary } from './hooks';
import { countPending, pendingText, SECTION_TITLE } from './messages';

/** Home entry: highlights pending answers. Not shown while loading or with the module off. */
export function CompetitionsHomeCard({ identity }: { identity: FamilyIdentity }) {
  const competitions = useCompetitionsSummary(identity);
  const data = competitions.data;
  if (data ? !data.habilitado : !competitions.isError) return null;
  const pending = data ? countPending(data.contenido) : 0;

  return (
    <section aria-labelledby="competitions-title" className={cn('rounded-2xl border bg-surface p-5', pending > 0 ? 'border-2 border-amber-600' : 'border-line')}>
      <h2 id="competitions-title" className="text-lg font-bold">
        {SECTION_TITLE}
      </h2>
      <p className={cn('mt-1 text-sm', pending > 0 ? 'font-semibold text-amber-900' : 'text-muted')}>
        {!data ? 'No pudimos revisar si hay respuestas pendientes.' : pending > 0 ? pendingText(pending) : 'No tenés respuestas pendientes.'}
      </p>
      <Button asChild variant={pending > 0 ? 'primary' : 'outline'} className="mt-3">
        <Link to="/familia/competencias">Ver competencias</Link>
      </Button>
    </section>
  );
}
