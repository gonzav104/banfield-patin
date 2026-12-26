import { useState, type ReactNode } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import type { Revision, Templates } from './api';
import { Notices } from './RevisionList';

function Consent({ children, checked, disabled, onChange }: { children: ReactNode; checked: boolean; disabled: boolean; onChange: (value: boolean) => void }) {
  return (
    <label className="flex min-h-11 items-center gap-3 text-sm font-semibold">
      <input type="checkbox" className="size-5 shrink-0" checked={checked} disabled={disabled} onChange={(event) => onChange(event.target.checked)} />
      <span>{children}</span>
    </label>
  );
}

interface DialogProps {
  revision: Revision;
  /** As they were when the dialog opened: what is read is what gets confirmed. */
  templates: Templates;
  /** «Nacional de 2027» */
  scope: string;
  busy: boolean;
  returnFocus: HTMLElement;
  onCancel: () => void;
  onConfirm: () => void;
}

export function ActivateDialog({ revision, templates, scope, busy, returnFocus, onCancel, onConfirm }: DialogProps) {
  const [checked, setChecked] = useState(false);
  const current = templates.revisiones.find((r) => r.vigente);
  return (
    <ConfirmDialog title={`Activar la revisión ${revision.revision}`} busy={busy} returnFocus={returnFocus} onCancel={onCancel}
      description={(
        <div className="space-y-3 text-sm">
          <p>Las listas {scope} que generes desde ahora van a usar esta plantilla. Las versiones ya confirmadas no cambian.</p>
          {current ? <p>Reemplaza a la revisión {current.revision} en el mismo momento: la temporada no queda sin plantilla.</p> : null}
          {templates.enUso === 'SISTEMA' ? <p>Reemplaza a la plantilla que trae el sistema. Después no se puede volver a esa: solo a una que hayas cargado.</p> : null}
          {revision.avisos.length > 0 ? <Alert tone="warning"><p className="font-semibold">Hay algo para comprobar en este archivo antes de activarlo:</p><Notices items={revision.avisos} /></Alert> : null}
        </div>
      )}>
      <Consent checked={checked} disabled={busy} onChange={setChecked}>Comprobé la prueba en Excel y los datos están en su lugar.</Consent>
      <Button disabled={!checked || busy} loading={busy} onClick={onConfirm}>Activar</Button>
    </ConfirmDialog>
  );
}

export function WithdrawDialog({ revision, templates, scope, busy, returnFocus, onCancel, onConfirm, onReplace }: DialogProps & { onReplace: (replacement: Revision) => void }) {
  const [checked, setChecked] = useState(false);
  // The revisions come newest first.
  const replacement = templates.revisiones.find((r) => r.probada && r.id !== revision.id);
  return (
    <ConfirmDialog title="Retirar la plantilla vigente" busy={busy} returnFocus={returnFocus} onCancel={onCancel}
      description={(
        <div className="space-y-3 text-sm">
          <Alert tone="warning"><p className="font-semibold">No se van a poder generar ni confirmar listas {scope} hasta que actives otra plantilla.</p><p className="mt-1">El sistema no usa otra en su lugar, ni siquiera la que trae incluida.</p></Alert>
          <p>Las versiones ya confirmadas no cambian y se siguen descargando. La revisión {revision.revision} queda en el historial y se puede volver a activar.</p>
          <p>{replacement ? 'Si lo que querés es cambiarla, activá el reemplazo: la temporada no queda sin plantilla.' : 'Si lo que querés es cambiarla, cargá la nueva y activala: la reemplaza y la temporada no queda sin plantilla.'}</p>
          {replacement ? <Button variant="outline" disabled={busy} onClick={() => onReplace(replacement)}>Activar la revisión {replacement.revision} en su lugar</Button> : null}
        </div>
      )}>
      <Consent checked={checked} disabled={busy} onChange={setChecked}>Entiendo que no se van a poder generar listas {scope}.</Consent>
      <Button variant="danger" disabled={!checked || busy} loading={busy} onClick={onConfirm}>Retirar</Button>
    </ConfirmDialog>
  );
}
