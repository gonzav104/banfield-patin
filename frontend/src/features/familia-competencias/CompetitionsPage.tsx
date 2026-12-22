import { useLocation } from 'react-router-dom';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { useFamilyAccount } from '@/features/familia/account';
import { ErrorBlock, LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import { Pagination } from '@/features/familia/Pagination';
import { COMPETITIONS_PAGE_SIZE } from './api';
import { AnswerMessage, CompetitionCard, type AnswerNotice } from './CompetitionCard';
import { useCompetition, useCompetitions } from './hooks';
import {
  countPending,
  DISABLED_TEXT,
  EMPTY_TEXT,
  LOADING_TEXT,
  NOT_CLEARED_NOTE,
  pendingText,
  SECTION_INTRO,
  SECTION_TITLE,
  STALE_TEXT,
} from './messages';

function CompetitionList({ identity }: { identity: FamilyIdentity }) {
  const [page, setPage] = useState(0);
  const [notice, setNotice] = useState<AnswerNotice | null>(null);
  const competitions = useCompetitions(identity, page, COMPETITIONS_PAGE_SIZE);
  const top = useRef<HTMLDivElement>(null);
  const firstRender = useRef(true);

  useEffect(() => {
    if (firstRender.current) {
      firstRender.current = false;
      return;
    }
    top.current?.focus(); // after changing page, keyboard and screen-reader users land at the top of the list
  }, [page]);

  // Coming from the home: land on the competition that was asked for, even when it is not on this page.
  const { hash } = useLocation();
  const [leftHash, setLeftHash] = useState<string | null>(null); // paging away drops the pinned card
  const askedId = /^#competencia-([A-Za-z0-9-]{1,64})$/.exec(hash)?.[1] ?? null;
  const onPage = !!competitions.data?.contenido.some((c) => c.id === askedId);
  const elsewhere = !!askedId && leftHash !== hash && !!competitions.data?.habilitado && !onPage;
  const asked = useCompetition(identity, elsewhere ? askedId : null);
  const pinned = elsewhere ? (asked.data?.competencia ?? null) : null;
  const target = onPage || pinned ? askedId : null;
  const focused = useRef<string | null>(null);
  useEffect(() => {
    if (!target || focused.current === target) return;
    focused.current = target;
    document.getElementById(`competencia-${target}`)?.focus();
  }, [target]);

  if (competitions.isError && !competitions.data) return <ErrorBlock error={competitions.error} onRetry={() => void competitions.refetch()} />;
  if (!competitions.data) return <LoadingBlock label={LOADING_TEXT} />;

  const { habilitado, contenido, totalElementos } = competitions.data;
  const totalPages = Math.max(1, Math.ceil(totalElementos / COMPETITIONS_PAGE_SIZE));
  const pending = countPending(contenido);
  const stale = competitions.isError || competitions.isPlaceholderData || (!!pinned && asked.isError);
  const shown = pinned ? [pinned, ...contenido] : contenido;

  // Shown next to its athlete; above the list only when that competition or athlete is no longer listed.
  const orphan = notice && !shown.some((c) => c.id === notice.competitionId && c.deportistas.some((a) => a.deportistaId === notice.athleteId));

  return (
    <div ref={top} tabIndex={-1} className="space-y-4 outline-none">
      {orphan ? <AnswerMessage notice={notice} /> : null}
      {competitions.isError ? (
        <div className="space-y-3">
          <Alert tone="warning">{STALE_TEXT}</Alert>
          <Button variant="outline" onClick={() => void competitions.refetch()}>
            Actualizar
          </Button>
        </div>
      ) : null}
      {!habilitado ? (
        <Alert tone="info">{DISABLED_TEXT}</Alert>
      ) : shown.length === 0 && !elsewhere ? (
        <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-center text-sm text-muted">{EMPTY_TEXT}</p>
      ) : (
        <>
          {pending > 0 ? <p className="font-semibold text-amber-900">{pendingText(pending)}</p> : null}
          <p className="text-sm text-muted">{NOT_CLEARED_NOTE}</p>
          {elsewhere && asked.isError ? <Alert tone="warning">No pudimos abrir esa competencia. Puede que ya no esté disponible.</Alert> : null}
          {elsewhere && asked.isPending ? <LoadingBlock label="Buscando la competencia…" /> : null}
          {shown.map((competition) => (
            <CompetitionCard key={competition.id} identity={identity} competition={competition} stale={stale} notice={notice} onNotice={setNotice} />
          ))}
        </>
      )}
      {habilitado && totalPages > 1 ? (
        <Pagination
          page={page}
          totalPages={totalPages}
          total={totalElementos}
          onPrevious={() => {
            setNotice(null);
            setLeftHash(hash);
            setPage((value) => Math.max(0, value - 1));
          }}
          onNext={() => {
            setNotice(null);
            setLeftHash(hash);
            setPage((value) => value + 1);
          }}
        />
      ) : null}
    </div>
  );
}

/** Competitions of the family (/familia/competencias): the portal is the only notification (R9). */
export function CompetitionsPage() {
  const account = useFamilyAccount();
  if (!account) return null;

  return (
    <div className="space-y-6">
      <section>
        <p className="text-sm font-semibold text-accent-fg">Portal de familias</p>
        <h1 className="mt-1 text-3xl font-extrabold tracking-tight">{SECTION_TITLE}</h1>
        <p className="mt-2 text-muted">{SECTION_INTRO}</p>
      </section>
      {account.familyId ? <CompetitionList key={identityKey(account.identity)} identity={account.identity} /> : <NoFamilyNotice />}
    </div>
  );
}
