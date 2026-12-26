import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Status } from '@/components/ui/status';
import { formatInstant } from '@/features/admin-competencias/datetime';
import { TYPE_LABELS } from '@/features/admin-competencias/messages';
import { useDialog } from '@/features/admin-competencias/ui';
import { ApiError } from '@/lib/api-error';
import { saveFile } from '@/lib/save-file';
import { changeTemplateInForce, downloadOriginal, downloadTest, type Revision, type Templates } from './api';
import { ActivateDialog, WithdrawDialog } from './ChangeDialogs';
import { useTemplateBusy, useTemplateWrite } from './hooks';
import { changeErrorMessage, downloadErrorMessage } from './messages';
import { RevisionList } from './RevisionList';
import { UploadTemplate } from './UploadTemplate';

/** What the lists come out with today, and what that means when the answer is nothing. */
function InUse({ templates, scope, disabled, onWithdraw }: { templates: Templates; scope: string; disabled: boolean; onWithdraw: (revision: Revision, trigger: HTMLElement) => void }) {
  const current = templates.revisiones.find((r) => r.vigente);
  const last = templates.historial[0];
  return (
    <section aria-labelledby="in-use-title" className="space-y-3 rounded-2xl border border-line bg-surface p-5">
      <h2 id="in-use-title" className="text-xl font-bold">Con qué salen las listas</h2>
      {current ? (
        <div className="flex flex-col items-start gap-3 md:flex-row md:items-center md:justify-between">
          <div className="space-y-2">
            <Status tone="ok">Plantilla vigente</Status>
            <p>Las listas {scope} salen con la revisión {current.revision}{last ? <>, activada el {formatInstant(last.ocurridoEn)}</> : null}.</p>
          </div>
          <Button variant="danger" className="shrink-0" disabled={disabled} aria-label="Retirar la plantilla vigente" onClick={(event) => onWithdraw(current, event.currentTarget)}>Retirar</Button>
        </div>
      ) : templates.enUso === 'SISTEMA' ? (
        <div className="space-y-2">
          <Status tone="info">Plantilla del sistema</Status>
          <p className="max-w-prose">Las listas {scope} salen con la plantilla que trae el sistema{templates.tipo === 'APM' ? '' : ', hasta que actives una cargada acá'}.</p>
        </div>
      ) : (
        <div className="space-y-2">
          <Status tone="error">Sin plantilla</Status>
          <p className="max-w-prose">
            {last ? `Se retiró la revisión ${last.revision}. ` : ''}No se pueden generar listas {scope}{templates.tipo === 'APM' ? '' : ' hasta que actives una plantilla'}. Las versiones ya confirmadas se siguen descargando desde cada competencia.
          </p>
        </div>
      )}
    </section>
  );
}

function History({ templates }: { templates: Templates }) {
  return (
    <section aria-labelledby="history-title" className="space-y-3">
      <h2 id="history-title" className="text-xl font-bold">Activaciones y retiros</h2>
      {templates.historial.length === 0 ? <p className="text-sm text-muted">Todavía no se activó ninguna plantilla cargada.</p> : (
        <ol aria-label="Activaciones y retiros" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
          {templates.historial.map((event, index) => (
            <li key={templates.historial.length - index} className="flex flex-wrap justify-between gap-x-4 gap-y-1 px-5 py-3 text-sm">
              <span className="font-semibold">{event.evento === 'ACTIVADA' ? 'Se activó' : 'Se retiró'} la revisión {event.revision}</span>
              <span className="text-muted">{formatInstant(event.ocurridoEn)}</span>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

/** With the templates as the dialog shows them: if they change meanwhile, the server refuses instead of doing something nobody read. */
type Change = { action: 'activacion' | 'retiro'; revision: Revision; seen: Templates };

/** Everything about the templates of one season and one type of competition. Mounted again when either changes. */
export function TemplatePanel({ seasonId, year, templates, outdated }: {
  seasonId: string;
  year: number;
  templates: Templates;
  /** The last reading failed: what is on screen may be old, so nothing can be changed from it. */
  outdated: boolean;
}) {
  const type = templates.tipo;
  const scope = `${TYPE_LABELS[type]} de ${year}`;
  const [failure, setFailure] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [uploaded, setUploaded] = useState<string | null>(null);
  const dialog = useDialog<Change>();
  const name = (r: Revision, suffix = '') => `plantilla-${type.toLowerCase()}-${year}-r${r.revision}${suffix}.xlsx`;
  const test = useTemplateWrite(async (r: Revision) => saveFile(await downloadTest(r.id), name(r, '-prueba')));
  const original = useTemplateWrite(async (r: Revision) => saveFile(await downloadOriginal(r.id), name(r)));
  const change = useTemplateWrite(({ action, revision, seen }: Change) => changeTemplateInForce(revision.id, action, seen.version));
  const disabled = useTemplateBusy() || outdated;

  const start = () => { setFailure(null); setDone(null); };
  const downloadFailed = (error: unknown) => setFailure(downloadErrorMessage(ApiError.from(error)));
  const confirm = (value: Change) => {
    start();
    change.mutate(value, {
      onSuccess: () => {
        dialog.close();
        setDone(value.action === 'activacion' ? `La revisión ${value.revision.revision} ya es la vigente.` : `La revisión ${value.revision.revision} dejó de ser la vigente.`);
      },
      onError: (error) => { dialog.close(); setFailure(changeErrorMessage(ApiError.from(error))); },
    });
  };

  const open = dialog.open;
  const dialogProps = open ? {
    revision: open.value.revision, templates: open.value.seen, scope, busy: change.isPending, returnFocus: open.trigger, onCancel: dialog.close, onConfirm: () => confirm(open.value),
  } : null;
  return (
    <div className="space-y-6">
      {failure ? <ErrorNotice>{failure}</ErrorNotice> : null}
      {done ? <Alert tone="success">{done}</Alert> : null}
      <InUse templates={templates} scope={scope} disabled={disabled} onWithdraw={(revision, trigger) => dialog.show({ action: 'retiro', revision, seen: templates }, trigger)} />
      {type === 'APM' ? <Alert>Todavía no se pueden cargar plantillas APM: falta preparar el sistema para completar su modelo.</Alert> : (
        <UploadTemplate seasonId={seasonId} type={type} known={templates.revisiones.map((r) => r.id)} disabled={disabled} onStart={start} onUploaded={(revision) => setUploaded(revision.id)} />
      )}
      {type === 'APM' && templates.revisiones.length === 0 ? null : (
        <>
          <section aria-labelledby="revisions-title" className="space-y-3">
            <div>
              <h2 id="revisions-title" className="text-xl font-bold">Revisiones</h2>
              <p className="text-sm text-muted">Cada archivo cargado queda guardado y no se modifica ni se borra.</p>
            </div>
            {templates.revisiones.length === 0 ? <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">Todavía no hay plantillas {scope} cargadas.</p> : (
              <RevisionList templates={templates} expanded={uploaded} disabled={disabled}
                onTest={(r) => { start(); test.mutate(r, { onSuccess: () => setDone(`Descargaste la prueba de la revisión ${r.revision}. Abrila en Excel y comprobá los datos, las imágenes y la impresión${r.vigente ? '.' : ' antes de activarla.'}`), onError: downloadFailed }); }}
                onOriginal={(r) => { start(); original.mutate(r, { onError: downloadFailed }); }}
                onActivate={(revision, trigger) => dialog.show({ action: 'activacion', revision, seen: templates }, trigger)} />
            )}
          </section>
          <History templates={templates} />
        </>
      )}
      {open && dialogProps ? (open.value.action === 'activacion'
        ? <ActivateDialog {...dialogProps} />
        : <WithdrawDialog {...dialogProps} onReplace={(revision) => dialog.show({ action: 'activacion', revision, seen: open.value.seen }, open.trigger)} />) : null}
    </div>
  );
}
