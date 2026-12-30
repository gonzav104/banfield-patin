import { useModules } from '@/features/modulos/modules';
import { WhenActive } from '@/features/modulos/Modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/field';
import { Status } from '@/components/ui/status';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { panelPath } from '@/features/admin-empadronamiento/navigation';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, isAccessDenied } from '@/lib/api-error';
import { formatMoney } from './format';
import { useSetTariff, useTariffs } from './tariffs-hooks';
import { normalizeAmount } from './tariffs-api';
import {
  NOT_FOUND_TEXT, NOT_FOUND_TITLE, readErrorMessage, STALE_TEXT, TARIFF_AMOUNT_INVALID, TARIFF_AMOUNT_LABEL, TARIFF_NOT_SET, TARIFF_SAVE, tariffErrorMessage, TARIFFS_INTRO,
  TARIFFS_TITLE, TYPE_LABELS,
} from './messages';
import { LICENSE_TYPES, type LicenseType, type Tariff } from './schemas';

const BACK = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';

function TariffRow({ seasonId, type, tariff, busy, stale, onBusy, onTyped }: { onTyped: (type: LicenseType, typed: boolean) => void; stale: boolean; seasonId: string; type: LicenseType; tariff: Tariff | undefined; busy: boolean; onBusy: (value: boolean) => void }) {
  const save = useSetTariff(seasonId);
  const writable = useModules().active('empadronamiento');
  const [text, setText] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const id = `tariff-${type}`;
  const typed = text.trim() !== '';
  useEffect(() => onTyped(type, typed), [onTyped, type, typed]);

  function submit(event: FormEvent) {
    event.preventDefault();
    const amount = normalizeAmount(text);
    setSaved(false);
    if (amount === null) return setMessage(TARIFF_AMOUNT_INVALID);
    setMessage(null);
    onBusy(true);
    save.mutate({ type, amount, version: tariff?.version ?? null }, {
      onSuccess: () => { setText(''); setSaved(true); },
      onError: (error) => setMessage(tariffErrorMessage(ApiError.from(error))),
      onSettled: () => onBusy(false),
    });
  }

  return (
    <li data-feedback-scope className="space-y-4 rounded-2xl border border-line bg-surface p-4 sm:p-5">
      <div>
        <h2 id={`${id}-title`} className="text-lg font-bold">Licencia {TYPE_LABELS[type]}</h2>
        <p className="mt-1 text-sm text-muted">Arancel vigente</p>
        <p className="mt-1">{tariff ? <strong className="text-2xl font-extrabold tabular-nums">{formatMoney(tariff.importe)}</strong> : <Status tone="warning">{TARIFF_NOT_SET}</Status>}</p>
      </div>
      {message && !stale ? <Alert tone="error">{message}</Alert> : null}
      {saved ? <Alert tone="success">Arancel guardado.</Alert> : null}
      {writable ? <form noValidate onSubmit={submit} className="flex flex-wrap items-end gap-3">
        <div className="w-full sm:w-44">
          <label htmlFor={id} className="mb-1 block text-sm font-semibold">{TARIFF_AMOUNT_LABEL}</label>
          <Input id={id} inputMode="decimal" autoComplete="off" value={text} disabled={busy} aria-describedby={`${id}-title`}
            onChange={(e) => { setText(e.target.value); setSaved(false); }} />
        </div>
        <Button type="submit" disabled={busy || stale}>{TARIFF_SAVE}</Button>
      </form> : null}
    </li>
  );
}

function Tariffs({ seasonId }: { seasonId: string }) {
  const seasons = useAllSeasons(true);
  const tariffs = useTariffs(seasonId, true);
  const [busy, setBusy] = useState(false);
  const [typed, setTyped] = useState<Partial<Record<LicenseType, boolean>>>({});
  // One guard for the page: a guard per row would ask twice.
  const onTyped = useCallback((type: LicenseType, value: boolean) => setTyped((current) => ({ ...current, [type]: value })), []);
  const guard = useUnsavedChangesGuard(Object.values(typed).some(Boolean));
  const state: unknown = useLocation().state;
  const season = seasons.data?.find((s) => s.id === seasonId);
  const absent = (error: Error | null) => error !== null && ApiError.from(error).status === 404;
  if (absent(tariffs.error) || (seasons.data !== undefined && season === undefined)) return <Absent />;
  const rows = tariffs.data?.aranceles ?? [];
  const error = [seasons.error, tariffs.error].find((e) => e !== null && e !== undefined);
  const loaded = tariffs.data !== undefined && seasons.data !== undefined && !(error && isAccessDenied(ApiError.from(error)));

  return (
    <div className="max-w-3xl space-y-6">
      <div>
      <Link to={panelPath(state)} className={BACK}>Volver al panel de empadronamiento</Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración{season ? ` · Temporada ${season.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">{TARIFFS_TITLE}</h1>
        <WhenActive module="empadronamiento"><p className="mt-2 text-muted">{TARIFFS_INTRO}</p></WhenActive>
      </header>
      </div>
      {error ? (
        <div className="space-y-3">
          <ReadFailure error={error} message={loaded && ApiError.from(error).kind !== 'forbidden' ? STALE_TEXT : readErrorMessage(ApiError.from(error))} onRetry={() => { void seasons.refetch(); void tariffs.refetch(); }} />
        </div>
      ) : null}
      {guard.panel}
      {!loaded ? (
        error ? null : <LoadingBlock label="Cargando los aranceles…" />
      ) : (
        <ul className="grid items-start gap-3 md:grid-cols-2">
          {LICENSE_TYPES.map((type) => (
            <TariffRow onTyped={onTyped} key={type} seasonId={seasonId} type={type}
              tariff={rows.find((t) => t.tipo === type)} busy={busy} stale={error !== undefined} onBusy={setBusy} />
          ))}
        </ul>
      )}
    </div>
  );
}

function Absent() {
  const state: unknown = useLocation().state;
  return (
    <div className="max-w-2xl space-y-4">
      <Link to={panelPath(state)} className={BACK}>Volver al panel</Link>
      <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 tabIndex={-1} className="text-xl font-bold">{NOT_FOUND_TITLE}</h1>
        <p className="text-sm text-muted">{NOT_FOUND_TEXT}</p>
      </div>
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing. */
export function AdminArancelesPage() {
  const session = useSession();
  const { temporadaId } = useParams();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  if (!isSafeId(temporadaId)) return <Absent />;
  return <Tariffs key={`${identity}:${temporadaId}`} seasonId={temporadaId} />;
}
