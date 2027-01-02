import { useEffect, useState, useRef } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { TYPE_LABELS } from '@/features/admin-competencias/messages';
import { useDialog } from '@/features/admin-competencias/ui';
import { WhenOff } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { identityOf, useSession } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { saveFile } from '@/lib/save-file';
import { cn } from '@/lib/utils';
import { changeTemplateInForce, downloadOriginal, downloadTrial, type Revision, type Templates } from './api';
import { ActivateDialog, WithdrawDialog } from './ChangeDialogs';
import { InForce } from './InForce';
import { useTemplateBusy, useTemplateWrite } from './hooks';
import { useKept } from './kept';
import { changeErrorMessage, downloadErrorMessage } from './messages';
import { Notice, type Outcome } from './Notice';
import { RevisionList } from './RevisionList';
import { Timeline } from './Timeline';
import { UploadTemplate } from './UploadTemplate';

/**
 * One column in reading order. From `xl` on, two that do not wait for each other: the template in force over the revisions, and the upload
 * over the history. The second row takes what the upload is taller than the template in force.
 */
const GRID = `grid gap-5 xl:grid-cols-[minmax(0,2fr)_minmax(0,1fr)] xl:grid-rows-[auto_auto_1fr] xl:items-start
  xl:[grid-template-areas:'in-force_upload'_'revisions_upload'_'revisions_history']`;
const AREAS = {
  inForce: 'xl:[grid-area:in-force]',
  upload: 'xl:[grid-area:upload]',
  revisions: 'xl:[grid-area:revisions]',
  history: 'xl:[grid-area:history]',
};

/** With the templates as the dialog shows them: if they change meanwhile, the server refuses instead of doing something nobody read. */
type Change = { action: 'activacion' | 'retiro'; revision: Revision; seen: Templates };

/** Everything about the templates of one season and one type of competition. Mounted again when either changes. */
export function TemplatePanel({ seasonId, year, templates, outdated, notCurrent, past }: {
  seasonId: string;
  year: number;
  templates: Templates;
  /** The last reading failed: what is on screen may be old, so nothing can be changed from it. */
  outdated: boolean;
  /** On a season that is not the one the screen opens on, what that one is; `null` on it. */
  notCurrent: 'la activa' | 'la más reciente' | null;
  /** Earlier than the season the screen opens on: nothing invites to upload there. */
  past: boolean;
}) {
  const type = templates.tipo;
  const scope = `${TYPE_LABELS[type]} de ${year}`;
  const session = useSession();
  const kept = useKept();
  // Held outside the panel, under who did it and where: a lost connection takes the panel down before the answer arrives.
  const where = `${session.status === 'authenticated' ? identityOf(session.user) : ''}|${seasonId}|${type}`;
  const outcome = kept.said?.where === where ? kept.said.outcome : null;
  const setOutcome = (value: Outcome | null) => kept.say(value && { where, outcome: value });
  // Whatever was said somewhere else is left behind, however this place was reached.
  useEffect(() => {
    if (kept.said && kept.said.where !== where) kept.say(null);
  }, [kept, where]);
  const [file, setFile] = useState<File | null>(null);
  const [uploaded, setUploaded] = useState<string | null>(null);
  const [downloaded, setDownloaded] = useState<string | null>(null);
  const dialog = useDialog<Change>();
  const name = (r: Revision, suffix = '') => `plantilla-${type.toLowerCase()}-${year}-r${r.revision}${suffix}.xlsx`;
  const trial = useTemplateWrite(async (r: Revision) => saveFile(await downloadTrial(r.id), name(r, '-prueba')));
  const original = useTemplateWrite(async (r: Revision) => saveFile(await downloadOriginal(r.id), name(r)));
  const change = useTemplateWrite(({ action, revision, seen }: Change) => changeTemplateInForce(revision.id, action, seen.version));
  const busy = useTemplateBusy();
  const disabled = busy || outdated;
  const uploads = useModules().active('cargaPlantillas');
  const picker = useRef<HTMLInputElement>(null);

  const start = () => { setOutcome(null); setDownloaded(null); };
  const downloadFailed = (error: unknown) => setOutcome({ tone: 'error', content: downloadErrorMessage(ApiError.from(error)) });
  const confirm = (value: Change) => {
    start();
    // Not the callbacks of `mutate`: those are dropped with the panel, and the answer has to be said all the same.
    void change.mutateAsync(value).then(
      () => {
        dialog.close();
        setOutcome({ tone: 'success', content: `La revisión ${value.revision.revision} ${value.action === 'activacion' ? 'ya es' : 'dejó de ser'} la vigente.` });
      },
      (error: unknown) => { dialog.close(); setOutcome({ tone: 'error', content: changeErrorMessage(ApiError.from(error)) }); },
    );
  };
  const changeDialog = ({ value, trigger }: { value: Change; trigger: HTMLElement }) => {
    const props = { revision: value.revision, templates: value.seen, scope, busy: change.isPending, returnFocus: trigger, onCancel: dialog.close, onConfirm: () => confirm(value) };
    return value.action === 'activacion'
      ? <ActivateDialog {...props} />
      : <WithdrawDialog {...props} onReplace={(revision) => dialog.show({ action: 'activacion', revision, seen: value.seen }, trigger)} />;
  };

  return (
    <div className="space-y-5">
      {outcome ? <Notice outcome={outcome} /> : null}
      {kept.interrupted && busy ? <Alert>Todavía se está terminando lo que quedó en curso al cortarse la conexión.</Alert> : null}
      <div className={GRID}>
        <div className={AREAS.inForce}>
          <InForce templates={templates} year={year} scope={scope} disabled={disabled} onWithdraw={(revision, trigger) => dialog.show({ action: 'retiro', revision, seen: templates }, trigger)} />
        </div>
        <div className={AREAS.upload}>
          {uploads && notCurrent ? (
            <div className="mb-3">
              <Alert tone="warning" icon="triangle-alert">Estás en la temporada {year}, que no es {notCurrent}: lo que cargues queda en {year}.</Alert>
            </div>
          ) : null}
          {uploads ? (
            <UploadTemplate seasonId={seasonId} type={type} known={templates.revisiones.map((r) => r.id)} file={file} disabled={disabled} inputRef={picker} onFile={setFile} onStart={start} onOutcome={setOutcome} onUploaded={(revision) => setUploaded(revision.id)} />
          ) : (
            <WhenOff module="cargaPlantillas">
              <Alert tone="warning">La carga de archivos no está habilitada: por ahora no se pueden cargar plantillas ni generar pruebas.</Alert>
            </WhenOff>
          )}
        </div>
        <section aria-labelledby="revisions-title" className={cn(AREAS.revisions, 'space-y-3')}>
          <div>
            <h2 id="revisions-title" className="text-xl font-bold">Revisiones</h2>
            <p className="text-sm text-muted">Cada archivo cargado queda guardado y no se modifica ni se borra.</p>
          </div>
          {templates.revisiones.length === 0 ? (
            <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
              <p>Todavía no hay plantillas {scope} cargadas.</p>
              {uploads && !past ? (
                <>
                  <p className="max-w-prose">Para usar una propia, cargá el Excel oficial en blanco: se comprueba, se prueba y recién entonces se activa.</p>
                  {/* Focusing it first brings the upload into view, where the chosen file is then sent from. */}
                  <Button type="button" disabled={disabled} onClick={() => { picker.current?.focus(); picker.current?.click(); }}>Cargar la primera plantilla</Button>
                </>
              ) : null}
            </div>
          ) : (
            <RevisionList templates={templates} stressed={!file} expanded={uploaded} downloaded={downloaded} disabled={disabled}
              onTrial={uploads ? (r) => { start(); void trial.mutateAsync(r).then(() => setDownloaded(r.id), downloadFailed); } : undefined}
              onOriginal={(r) => { start(); void original.mutateAsync(r).then(undefined, downloadFailed); }}
              onActivate={(revision, trigger) => dialog.show({ action: 'activacion', revision, seen: templates }, trigger)} />
          )}
        </section>
        <div className={AREAS.history}><Timeline events={templates.historial} /></div>
      </div>
      {dialog.open ? changeDialog(dialog.open) : null}
    </div>
  );
}
