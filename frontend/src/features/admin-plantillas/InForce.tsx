import type { ReactNode } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { formatInstant } from '@/features/admin-competencias/datetime';
import { TYPE_LABELS } from '@/features/admin-competencias/messages';
import { cn } from '@/lib/utils';
import type { Revision, Templates } from './api';
import { STATES } from './messages';

function Fact({ name, className, children }: { name: string; className?: string; children: ReactNode }) {
  return (
    <div className={cn('min-w-0', className)}>
      <dt className="text-sm text-muted">{name}</dt>
      <dd className="mt-0.5 break-words font-bold tabular-nums">{children}</dd>
    </div>
  );
}

function stateBadge(templates: Templates): ReactNode {
  if (templates.enUso === 'CARGADA') return <Status tone={STATES.VIGENTE.tone} icon={STATES.VIGENTE.icon}>{STATES.VIGENTE.label}</Status>;
  return templates.enUso === 'SISTEMA' ? <Status tone="info">Del sistema</Status> : <Status tone="error">Sin plantilla</Status>;
}

/** Which template the lists come out with today, and what it means when the answer is nothing. */
export function InForce({ templates, year, scope, disabled, onWithdraw }: {
  templates: Templates;
  year: number;
  /** «Nacional de 2027» */
  scope: string;
  disabled: boolean;
  onWithdraw: (revision: Revision, trigger: HTMLElement) => void;
}) {
  const current = templates.revisiones.find((r) => r.vigente);
  const activated = templates.historial[0]; // newest first: with a template in force, it is its activation
  const canUpload = templates.tipo !== 'APM';
  return (
    <section aria-labelledby="in-force-title" className="flex flex-col gap-4 rounded-2xl border border-line bg-surface p-5">
      <div className="flex min-h-11 items-center justify-between gap-3">
        <h2 id="in-force-title" className="text-xl font-bold">Plantilla vigente</h2>
        {current ? <Button variant="danger" disabled={disabled} aria-label="Retirar la plantilla vigente" onClick={(event) => onWithdraw(current, event.currentTarget)}>Retirar</Button> : null}
      </div>
      <dl className="grid grid-cols-2 gap-x-7 gap-y-4 sm:flex sm:flex-wrap">
        <Fact name="Estado">{stateBadge(templates)}</Fact>
        {current ? <Fact name="Revisión">{current.revision}</Fact> : null}
        <Fact name="Temporada">{year}</Fact>
        <Fact name="Tipo">{TYPE_LABELS[templates.tipo]}</Fact>
        {current && activated ? <Fact name="Activada el" className="col-span-2">{formatInstant(activated.ocurridoEn)}</Fact> : null}
      </dl>
      {templates.enUso === 'SISTEMA' ? <p className="max-w-prose text-sm text-muted">Es la copia que trae el sistema.{canUpload ? ' Se usa hasta que actives una cargada acá.' : ''}</p> : null}
      {templates.enUso === 'NINGUNA' ? (
        <Alert tone="error" icon="circle-alert" role="note">
          No se pueden generar listas {scope}{canUpload ? ' hasta que actives una plantilla' : ''}. Las versiones ya confirmadas se siguen descargando desde cada competencia.
        </Alert>
      ) : null}
    </section>
  );
}
