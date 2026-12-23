import { formatDay, formatMoney } from '@/features/admin-licencias/format';
import { Tag } from '@/components/ui/status';
import { SITUATION_LABELS, STATE_LABELS, TYPE_LABELS } from '@/features/admin-licencias/messages';
import { StatusBadge } from '@/features/familia/StatusBadge';
import {
  AMOUNT_LABEL, AMOUNT_NOTE, CHANGE_REQUESTS, CURRENT_LICENSE, LICENSE_TONES, LICENSES_TITLE, NOT_PAID, NO_AMOUNT, NO_LICENSE, PAID_ON, PAYMENT_LABEL, PREVIOUS_LICENSES,
} from './messages';
import type { FamilyLicense } from './schemas';

function LicenseCard({ license }: { license: FamilyLicense }) {
  return (
    <li className="space-y-2 rounded-xl border border-line px-4 py-3">
      <div className="flex flex-wrap items-center gap-2">
        <h4 className="font-bold">Licencia {TYPE_LABELS[license.tipo]}</h4>
        <Tag>
          <span className="sr-only">Situación: </span>
          {SITUATION_LABELS[license.situacion]}
        </Tag>
        <StatusBadge tone={LICENSE_TONES[license.estado]} srLabel="Estado: ">
          {STATE_LABELS[license.estado]}
        </StatusBadge>
      </div>
      <dl className="space-y-1 text-sm">
        <div className="flex flex-wrap gap-x-2">
          <dt className="text-muted">{AMOUNT_LABEL}:</dt>
          <dd className="font-semibold tabular-nums">{license.importe === null ? NO_AMOUNT : formatMoney(license.importe)}</dd>
        </div>
        <div className="flex flex-wrap gap-x-2">
          <dt className="text-muted">{PAYMENT_LABEL}:</dt>
          <dd>{license.pagada && license.fechaPago ? `${PAID_ON} ${formatDay(license.fechaPago)}` : NOT_PAID}</dd>
        </div>
      </dl>
    </li>
  );
}

function Group({ title, licenses }: { title: string; licenses: FamilyLicense[] }) {
  if (licenses.length === 0) return null;
  return (
    <div className="space-y-2">
      <h4 className="text-sm font-bold text-muted">{title}</h4>
      <ul className="space-y-2">
        {licenses.map((license, index) => (
          <LicenseCard key={`${license.tipo}:${license.situacion}:${index}`} license={license} />
        ))}
      </ul>
    </div>
  );
}

/** The licenses of the season for the family, grouped like the club's screen: the current one, the change requests, and the rest. */
export function LicensesBlock({ licenses }: { licenses: FamilyLicense[] }) {
  const current = licenses.filter((l) => l.situacion === 'VIGENTE');
  const requests = licenses.filter((l) => l.situacion === 'PENDIENTE_REEMPLAZO');
  const previous = licenses.filter((l) => l.situacion === 'REEMPLAZADA' || l.situacion === 'CANCELADA');
  return (
    <div className="space-y-3">
      <h3 className="font-bold">{LICENSES_TITLE}</h3>
      {licenses.length === 0 ? (
        <p className="text-sm">{NO_LICENSE}</p>
      ) : (
        <>
          <Group title={CURRENT_LICENSE} licenses={current} />
          <Group title={CHANGE_REQUESTS} licenses={requests} />
          <Group title={PREVIOUS_LICENSES} licenses={previous} />
          <p className="text-sm leading-relaxed text-muted">{AMOUNT_NOTE}</p>
        </>
      )}
    </div>
  );
}
