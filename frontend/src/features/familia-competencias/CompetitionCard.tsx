import { useRef } from 'react';
import { StatusBadge } from '@/features/familia/StatusBadge';
import type { FamilyIdentity } from '@/features/familia/identity';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErrorNotice } from '@/components/ui/error-notice';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { cn } from '@/lib/utils';
import { useAnswerCompetition } from './hooks';
import {
  ANSWER_LABELS,
  answerErrorText,
  CHANGES_TITLE,
  changeText,
  closedReason,
  formatDeadline,
  formatEventDay,
  isPending,
  PENDING_BADGE,
} from './messages';
import type { CalledAthlete, FamilyAnswer, FamilyCompetition } from './schemas';

export interface AnswerNotice {
  competitionId: string;
  athleteId: string;
  tone: 'success' | 'error';
  text: string;
}

/** The outcome of an answer. It takes the focus the answering button lost (an error always does). */
export function AnswerMessage({ notice }: { notice: AnswerNotice }) {
  return notice.tone === 'error' ? (
    <ErrorNotice>{notice.text}</ErrorNotice>
  ) : (
    <FocusIfLost as="div">
      <Alert tone="success">{notice.text}</Alert>
    </FocusIfLost>
  );
}

interface AthleteRowProps {
  identity: FamilyIdentity;
  competition: FamilyCompetition;
  athlete: CalledAthlete;
  /** The data on screen may be old: answering waits for a fresh read. */
  stale: boolean;
  notice: AnswerNotice | null;
  onNotice: (notice: AnswerNotice | null) => void;
}

function AthleteRow({ identity, competition, athlete, stale, notice, onNotice }: AthleteRowProps) {
  const answer = useAnswerCompetition(identity, competition.id, athlete.deportistaId);
  const sending = useRef(false);
  const name = `${athlete.nombre} ${athlete.apellido}`;
  const reason = closedReason(competition, athlete);

  async function send(choice: FamilyAnswer) {
    if (sending.current || choice === athlete.respuesta) return;
    sending.current = true;
    onNotice(null);
    const base = { competitionId: competition.id, athleteId: athlete.deportistaId };
    try {
      await answer.mutateAsync({ answer: choice, version: athlete.version });
      onNotice({ ...base, tone: 'success', text: `Guardamos la respuesta de ${name}.` });
    } catch (error) {
      onNotice({ ...base, tone: 'error', text: answerErrorText(error, name) });
    } finally {
      sending.current = false;
    }
  }

  return (
    <li className="space-y-2 border-t border-line pt-3">
      <p className="break-words font-semibold">{name}</p>
      <p className="text-sm">
        Respuesta actual: <strong>{ANSWER_LABELS[athlete.respuesta]}</strong>
      </p>
      {reason ? (
        <p className="text-sm text-muted">{reason}</p>
      ) : (
        <div role="group" aria-label={`Respuesta de ${name}`} className="grid grid-cols-2 gap-2">
          {(['PARTICIPA', 'NO_PARTICIPA'] as const).map((choice) => (
            <Button
              key={choice}
              variant={athlete.respuesta === choice ? 'primary' : 'outline'}
              aria-pressed={athlete.respuesta === choice}
              disabled={answer.isPending || stale}
              onClick={() => void send(choice)}
              className="min-w-0 px-2"
            >
              {athlete.respuesta === choice ? <span aria-hidden="true">✓</span> : null}
              {ANSWER_LABELS[choice]}
            </Button>
          ))}
        </div>
      )}
      {notice?.competitionId === competition.id && notice.athleteId === athlete.deportistaId ? <AnswerMessage notice={notice} /> : null}
    </li>
  );
}

export function CompetitionCard(props: Omit<AthleteRowProps, 'athlete'>) {
  const { competition } = props;
  const titleId = `competencia-${competition.id}`;
  const pending = competition.deportistas.some(isPending);
  const open = competition.estado === 'ABIERTA';
  const answered = open && !pending && competition.deportistas.some((athlete) => athlete.puedeResponder);
  const expired = open && !pending && !answered && competition.deportistas.some((athlete) => athlete.convocado);

  return (
    <article aria-labelledby={titleId} className={cn('space-y-3 rounded-2xl border bg-surface p-4 sm:p-5', pending ? 'border-2 border-amber-600' : 'border-line')}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        {/* Focusable so that the home can land on this competition (`#competencia-<id>`). */}
        <h2 id={titleId} tabIndex={-1} className="min-w-0 break-words text-lg font-bold">
          {competition.nombre}
        </h2>
        {pending ? <StatusBadge tone="warning">{PENDING_BADGE}</StatusBadge> : null}
        {answered ? <StatusBadge tone="positive">Respondida</StatusBadge> : null}
        {expired ? <StatusBadge tone="neutral">Límite vencido</StatusBadge> : null}
        {competition.estado === 'CANCELADA' ? <StatusBadge tone="warning">Cancelada</StatusBadge> : null}
        {competition.estado === 'CERRADA' ? <StatusBadge tone="neutral">Cerrada</StatusBadge> : null}
        {competition.estado === 'FINALIZADA' ? <StatusBadge tone="neutral">Finalizada</StatusBadge> : null}
      </div>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
        <div>
          <dt className="text-muted">Fecha</dt>
          <dd className="font-medium">{formatEventDay(competition.fecha)}</dd>
        </div>
        <div>
          <dt className="text-muted">Tipo</dt>
          <dd className="font-medium">{competition.tipo === 'APM' ? 'APM' : 'Nacional'}</dd>
        </div>
        <div className="col-span-2 min-w-0 sm:col-span-1">
          <dt className="text-muted">Lugar</dt>
          <dd className="break-words font-medium">{competition.lugar}</dd>
        </div>
        <div className="col-span-2 sm:col-span-1">
          <dt className="text-muted">Responder hasta</dt>
          <dd className="font-medium">{formatDeadline(competition.fechaLimiteConfirmacion)}</dd>
        </div>
      </dl>
      {competition.descripcion ? <p className="whitespace-pre-line break-words text-sm">{competition.descripcion}</p> : null}
      {competition.cambios.length > 0 ? (
        <div className="rounded-lg border border-amber-300 bg-amber-50 px-4 py-3 text-sm text-amber-950">
          <h3 className="font-bold">{CHANGES_TITLE}</h3>
          <ul aria-label={CHANGES_TITLE} className="mt-1 space-y-1">
            {competition.cambios.map((change, index) => (
              <li key={index} className="break-words">
                {changeText(change)}
              </li>
            ))}
          </ul>
        </div>
      ) : null}
      <ul className="space-y-3">
        {competition.deportistas.map((athlete) => (
          <AthleteRow key={athlete.deportistaId} {...props} athlete={athlete} />
        ))}
      </ul>
    </article>
  );
}
