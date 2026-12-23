import { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Tabs } from '@/components/ui/tabs';
import { useFamilyAccount } from '@/features/familia/account';
import { ErrorBlock, LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import { Pagination } from '@/features/familia/Pagination';
import { COMPETITIONS_PAGE_SIZE } from './api';
import { AnswerMessage, CompetitionCard, type AnswerNotice } from './CompetitionCard';
import { useCompetition, useCompetitions, useCompetitionsSummary } from './hooks';
import {
  DISABLED_TEXT,
  EMPTY_TEXT,
  LOADING_TEXT,
  MOVED_TEXT,
  NOT_CLEARED_NOTE,
  pendingText,
  SECTION_INTRO,
  SECTION_TITLE,
  SITUATION_EMPTY,
  SITUATION_HINTS,
  SITUATION_LABELS,
  situationCount,
  STALE_TEXT,
} from './messages';
import { SITUATIONS, type Situation } from './schemas';
import { readView, viewQuery, type CompetitionsView } from './situation-params';

interface SituationListProps {
  identity: FamilyIdentity;
  situation: Situation;
  page: number;
  emptyText: string;
  onPage: (page: number) => void;
}

/** One situation. The server filters before paging, so the total and the pages are those of this situation. */
function SituationList({ identity, situation, page, emptyText, onPage }: SituationListProps) {
  const [notice, setNotice] = useState<AnswerNotice | null>(null);
  const competitions = useCompetitions(identity, situation, page, COMPETITIONS_PAGE_SIZE);
  const top = useRef<HTMLDivElement>(null);
  const shownPage = useRef(page);

  useEffect(() => {
    if (shownPage.current === page) return;
    shownPage.current = page;
    top.current?.focus(); // after changing page, keyboard and screen-reader users land at the top of the list
  }, [page]);

  // Coming from the home: land on the competition that was asked for, even when it is not on this page. Changing page or
  // situation replaces the address, and with it the pinned card.
  const { hash } = useLocation();
  const askedId = /^#competencia-([A-Za-z0-9-]{1,64})$/.exec(hash)?.[1] ?? null;
  const onPageNow = !!competitions.data?.contenido.some((c) => c.id === askedId);
  const elsewhere = !!askedId && !!competitions.data?.habilitado && !onPageNow;
  const asked = useCompetition(identity, elsewhere ? askedId : null);
  const pinned = elsewhere ? (asked.data?.competencia ?? null) : null;
  const target = onPageNow || pinned ? askedId : null;
  const focused = useRef<string | null>(null);
  useEffect(() => {
    if (!target || focused.current === target) return;
    focused.current = target;
    document.getElementById(`competencia-${target}`)?.focus();
  }, [target]);

  const total = competitions.data?.totalElementos ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / COMPETITIONS_PAGE_SIZE));
  // Answering empties the last page of «Pendientes»; an old address may also point past the end.
  const pastTheEnd = !!competitions.data && !competitions.isPlaceholderData && !competitions.isFetching && page >= totalPages;
  useEffect(() => {
    if (pastTheEnd) onPage(totalPages - 1);
  }, [pastTheEnd, totalPages, onPage]);

  if (competitions.isError && !competitions.data) return <ErrorBlock error={competitions.error} onRetry={() => void competitions.refetch()} />;
  if (!competitions.data || pastTheEnd) return <LoadingBlock label={LOADING_TEXT} />;

  const { contenido } = competitions.data;
  const pending = competitions.data.resumen?.respuestasPendientes ?? 0;
  const stale = competitions.isError || competitions.isPlaceholderData || (!!pinned && asked.isError);
  const shown = pinned ? [pinned, ...contenido] : contenido;
  // Shown next to its athlete; above the list only when that competition or athlete is no longer listed.
  const orphan = notice && !shown.some((c) => c.id === notice.competitionId && c.deportistas.some((a) => a.deportistaId === notice.athleteId));
  const moved = orphan && situation === 'PENDIENTES' && notice.tone === 'success';
  const goTo = (next: number) => {
    setNotice(null);
    onPage(next);
  };

  return (
    <div ref={top} tabIndex={-1} className="space-y-4 outline-none">
      {orphan ? <AnswerMessage notice={moved ? { ...notice, text: `${notice.text} ${MOVED_TEXT}` } : notice} /> : null}
      {competitions.isError ? (
        <div className="space-y-3">
          <Alert tone="warning">{STALE_TEXT}</Alert>
          <Button variant="outline" onClick={() => void competitions.refetch()}>
            Actualizar
          </Button>
        </div>
      ) : null}
      {elsewhere && asked.isError ? <Alert tone="warning">No pudimos abrir esa competencia. Puede que ya no esté disponible.</Alert> : null}
      {elsewhere && asked.isPending ? <LoadingBlock label="Buscando la competencia…" /> : null}
      {shown.length === 0 ? (
        <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-center text-sm text-muted">{emptyText}</p>
      ) : (
        <>
          <div className="space-y-1">
            {situation === 'PENDIENTES' && pending > 0 ? <p className="font-semibold text-amber-900">{pendingText(pending)}</p> : null}
            <p className="text-sm text-muted">{SITUATION_HINTS[situation]}</p>
          </div>
          {shown.map((competition) => (
            <CompetitionCard key={competition.id} identity={identity} competition={competition} stale={stale} notice={notice} onNotice={setNotice} />
          ))}
        </>
      )}
      {totalPages > 1 ? (
        <Pagination page={page} totalPages={totalPages} total={total} onPrevious={() => goTo(page - 1)} onNext={() => goTo(page + 1)} />
      ) : null}
    </div>
  );
}

function CompetitionSections({ identity }: { identity: FamilyIdentity }) {
  const [params, setParams] = useSearchParams();
  const { situation, page } = readView(params);
  // The same read as the menu and the home: the four counts come from the server, never from the page on screen.
  const summary = useCompetitionsSummary(identity);
  const show = useCallback((next: CompetitionsView) => setParams(viewQuery(next), { replace: true }), [setParams]);
  const onPage = useCallback((next: number) => show({ situation, page: next }), [show, situation]);

  if (summary.isError && !summary.data) return <ErrorBlock error={summary.error} onRetry={() => void summary.refetch()} />;
  if (!summary.data) return <LoadingBlock label={LOADING_TEXT} />;
  const { habilitado, resumen } = summary.data;
  if (!habilitado) return <Alert tone="info">{DISABLED_TEXT}</Alert>;
  const none = !!resumen && SITUATIONS.every((item) => situationCount(resumen, item) === 0);
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted">{NOT_CLEARED_NOTE}</p>
      <Tabs
        label="Situación de las competencias"
        value={situation}
        onValueChange={(id) => show({ situation: SITUATIONS.find((item) => item === id) ?? 'PENDIENTES', page: 0 })}
        items={SITUATIONS.map((item) => ({
          id: item,
          label: resumen ? `${SITUATION_LABELS[item]} (${situationCount(resumen, item)})` : SITUATION_LABELS[item],
          content: <SituationList key={item} identity={identity} situation={item} page={page} emptyText={none ? EMPTY_TEXT : SITUATION_EMPTY[item]} onPage={onPage} />,
        }))}
      />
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
      {account.familyId ? <CompetitionSections key={identityKey(account.identity)} identity={account.identity} /> : <NoFamilyNotice />}
    </div>
  );
}
