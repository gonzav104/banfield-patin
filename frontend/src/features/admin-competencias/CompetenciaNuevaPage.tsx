import { TOUCH_TARGET } from '@/lib/touch';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { readLost } from '@/lib/api-error';
import { createCompetition } from './api';
import { CompetenciaForm, type CompetitionSubmit } from './CompetenciaForm';
import { useWrite } from './hooks';
import { isUncertain, UNCERTAIN_CREATE_TEXT, writeErrorMessage } from './messages';
import { ReadFailure } from './ui';

export function CompetenciaNuevaPage() {
  const navigate = useNavigate();
  const seasons = useAllSeasons(true);
  const create = useWrite(createCompetition);
  const [message, setMessage] = useState<string | null>(null);
  const [uncertain, setUncertain] = useState(false);

  function submit(input: CompetitionSubmit) {
    setMessage(null);
    create.mutate(input, {
      onSuccess: (created) => void navigate(`/admin/competencias/${encodeURIComponent(created.id)}`),
      onError: (error) => {
        setUncertain(isUncertain(error));
        setMessage(isUncertain(error) ? UNCERTAIN_CREATE_TEXT : writeErrorMessage(error));
      },
    });
  }

  return (
    <div className="max-w-3xl space-y-6">
      <header>
        <p className="text-sm"><Link to="/admin/competencias" className={`${TOUCH_TARGET} font-semibold text-accent-fg underline-offset-4 hover:underline`}>Volver a competencias</Link></p>
        <h1 className="mt-2 text-3xl font-extrabold tracking-tight">Nueva competencia</h1>
        <p className="mt-2 text-muted">Se crea como borrador: las familias no la ven hasta que la publiques.</p>
      </header>
      {message ? <ErrorNotice>{message}</ErrorNotice> : null}
      {readLost(seasons) ? (
        <ReadFailure error={seasons.error} onRetry={() => void seasons.refetch()} />
      ) : !seasons.data ? (
        <LoadingBlock label="Cargando temporadas…" />
      ) : seasons.data.length === 0 ? (
        <Alert>Primero creá una temporada desde <Link to="/admin/temporadas" className="underline">Temporadas</Link>.</Alert>
      ) : (
        <CompetenciaForm seasons={seasons.data} busy={create.isPending} blocked={uncertain} submitLabel="Crear competencia" onSubmit={submit} />
      )}
    </div>
  );
}
