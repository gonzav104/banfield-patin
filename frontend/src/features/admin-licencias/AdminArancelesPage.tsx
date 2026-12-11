import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { formatMoney } from './format';
import { useSetTariff, useTariffs } from './tariffs-hooks';
import { normalizeAmount } from './tariffs-api';
import {
  NOT_FOUND_TEXT, NOT_FOUND_TITLE, readErrorMessage, TARIFF_AMOUNT_INVALID, TARIFF_AMOUNT_LABEL, TARIFF_NOT_SET, TARIFF_SAVE, tariffErrorMessage, TARIFFS_INTRO,
  TARIFFS_TITLE, TYPE_LABELS,
} from './messages';
import { LICENSE_TYPES, type LicenseType, type Tariff } from './schemas';

function TariffRow({ seasonId, type, tariff, busy, onBusy }: { seasonId: string; type: LicenseType; tariff: Tariff | undefined; busy: boolean; onBusy: (value: boolean) => void }) {
  const save = useSetTariff(seasonId);
  const [text, setText] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const id = `tariff-${type}`;

  function submit() {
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
    <li className="space-y-3 rounded-2xl border border-line bg-white p-4">
      <h2 className="text-lg font-bold">Licencia {TYPE_LABELS[type]}</h2>
      <p className="text-sm">
        <span className="text-muted">Arancel vigente: </span>
        <strong>{tariff ? formatMoney(tariff.importe) : TARIFF_NOT_SET}</strong>
      </p>
      {message ? <Alert tone="error">{message}</Alert> : null}
      {saved ? <p role="status" className="text-sm font-semibold text-emerald-800">Arancel guardado.</p> : null}
      <div className="flex flex-wrap items-end gap-3">
        <div>
          <label htmlFor={id} className="mb-1 block text-sm font-semibold">{TARIFF_AMOUNT_LABEL}</label>
          <input id={id} inputMode="decimal" autoComplete="off" value={text} disabled={busy} onChange={(e) => setText(e.target.value)}
            className="min-h-11 w-44 rounded-lg border border-neutral-400 bg-white px-3 text-sm" />
        </div>
        <Button type="button" disabled={busy} onClick={submit}>{TARIFF_SAVE}</Button>
      </div>
    </li>
  );
}

function Tariffs({ seasonId }: { seasonId: string }) {
  const seasons = useAllSeasons(true);
  const tariffs = useTariffs(seasonId, true);
  const [busy, setBusy] = useState(false);
  const season = seasons.data?.find((s) => s.id === seasonId);
  const absent = (error: Error | null) => error !== null && ApiError.from(error).status === 404;
  if (absent(tariffs.error) || (seasons.data !== undefined && season === undefined)) return <Absent />;
  const rows = tariffs.data?.aranceles ?? [];
  const error = [seasons.error, tariffs.error].find((e) => e !== null && e !== undefined);

  return (
    <div className="max-w-3xl space-y-6">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-brand-700 underline-offset-4 hover:underline">Volver al panel de empadronamiento</Link>
      <header>
        <p className="text-sm font-semibold text-brand-700">Administración{season ? ` · Temporada ${season.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">{TARIFFS_TITLE}</h1>
        <p className="mt-2 text-muted">{TARIFFS_INTRO}</p>
      </header>
      {error ? (
        <div className="space-y-3">
          <Alert tone="error">{readErrorMessage(ApiError.from(error))}</Alert>
          <Button variant="outline" onClick={() => { void seasons.refetch(); void tariffs.refetch(); }}>Reintentar</Button>
        </div>
      ) : !tariffs.data || seasons.isPending ? (
        <LoadingBlock label="Cargando los aranceles…" />
      ) : (
        <ul className="space-y-3">
          {LICENSE_TYPES.map((type) => (
            <TariffRow key={`${type}:${rows.find((t) => t.tipo === type)?.version ?? 'none'}`} seasonId={seasonId} type={type}
              tariff={rows.find((t) => t.tipo === type)} busy={busy} onBusy={setBusy} />
          ))}
        </ul>
      )}
    </div>
  );
}

function Absent() {
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-brand-700 underline-offset-4 hover:underline">Volver al panel</Link>
      <div className="space-y-2 rounded-2xl border border-dashed border-line bg-white p-6">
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
