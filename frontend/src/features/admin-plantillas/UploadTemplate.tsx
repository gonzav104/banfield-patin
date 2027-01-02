import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useId, useState, type RefObject } from 'react';
import { Button } from '@/components/ui/button';
import { Icon } from '@/components/ui/icon';
import type { CompetitionType } from '@/features/admin-competencias/schemas';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { uploadTemplate, type Revision } from './api';
import { useTemplateWrite } from './hooks';
import { MAX_BYTES, MAX_SIZE, OTHER_TYPE, rejectionGroups, TOO_BIG_TEXT, uploadErrorMessage, type Rejection } from './messages';
import type { Outcome } from './Notice';
import { Places } from './Warnings';

const PICKER = 'inline-flex min-h-11 items-center justify-center gap-2 rounded-lg border border-line bg-surface px-4 text-sm font-semibold text-ink peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-accent';

/** What the server would refuse anyway, said before sending it. The server checks everything again. */
function localProblem(file: File): string | null {
  if (!/\.xlsx$/i.test(file.name)) return 'El archivo tiene que ser un Excel .xlsx. Si es .xls, abrilo en Excel y guardalo como .xlsx.';
  if (file.size === 0) return 'El archivo está vacío. Elegí otro.';
  if (file.size > MAX_BYTES) return TOO_BIG_TEXT;
  return null;
}

function RejectedFile({ name, groups }: { name: string; groups: Rejection[] }) {
  return (
    <>
      <h2 className="break-words text-base font-bold">«{name}» no sirve como plantilla</h2>
      <p>No se guardó nada. Corregilo en Excel, guardalo y volvé a cargarlo.</p>
      {groups.map(({ title, explanation, reasons, cells }) => (
        <div key={title} className="mt-3">
          <h3 className="font-bold">{title}</h3>
          <p>{explanation}</p>
          {reasons.length > 0 ? <ul className="mt-1 list-disc space-y-1 break-words pl-5">{reasons.map((reason) => <li key={reason}>{reason}</li>)}</ul> : null}
          <Places title="Ver las celdas" items={cells} />
        </div>
      ))}
    </>
  );
}

/** Nothing to correct: the server names the type to choose. */
function OtherType({ name, reason }: { name: string; reason: string }) {
  return (
    <>
      <h2 className="break-words text-base font-bold">«{name}» es de otro tipo de lista</h2>
      <p>No se guardó nada. {reason}</p>
    </>
  );
}

export function UploadTemplate({ seasonId, type, known, file, disabled, inputRef, onFile, onStart, onOutcome, onUploaded }: {
  seasonId: string;
  type: CompetitionType;
  /** Ids already on screen: the server answers with the same revision when the file was already uploaded. */
  known: string[];
  /** The chosen file, waiting to be sent. */
  file: File | null;
  disabled: boolean;
  /** The file picker, so that the empty list of revisions can open it. */
  inputRef: RefObject<HTMLInputElement | null>;
  onFile: (file: File | null) => void;
  /** Something else begins: what the previous action left on screen is no longer true. */
  onStart: () => void;
  onOutcome: (outcome: Outcome) => void;
  onUploaded: (revision: Revision) => void;
}) {
  const id = useId();
  const [progress, setProgress] = useState(0);
  const upload = useTemplateWrite(uploadTemplate);
  const busy = disabled || upload.isPending;
  const guard = useUnsavedChangesGuard(file !== null, { insideView: true });

  const drop = () => { onFile(null); if (inputRef.current) inputRef.current.value = ''; };
  const choose = (selected: File | undefined) => {
    if (!selected) return; // the picker was cancelled: what was chosen stays
    onStart();
    const found = localProblem(selected);
    if (found) {
      drop();
      onOutcome({ tone: 'error', content: found });
    } else onFile(selected);
  };
  const send = () => {
    if (!file) return;
    onStart();
    setProgress(0);
    // Not the callbacks of `mutate`: those are dropped with the panel, and the answer has to be said all the same.
    void upload.mutateAsync({ file, seasonId, type, onProgress: setProgress }).then(
      (revision) => {
        drop();
        onOutcome({ tone: 'success', content: known.includes(revision.id)
          ? `Ese archivo ya estaba cargado: es la revisión ${revision.revision}.`
          : `La plantilla pasó los controles: es la revisión ${revision.revision}. Todavía no se usa: revisá los campos, descargá la prueba y activala.` });
        onUploaded(revision);
      },
      (raw: unknown) => {
        const error = ApiError.from(raw);
        const rejected = error.code === 'PLANTILLA_RECHAZADA';
        const otherType = rejected ? error.details.find((d) => d.campo === OTHER_TYPE)?.mensaje : undefined;
        const explanation = otherType ? <OtherType name={file.name} reason={otherType} /> : <RejectedFile name={file.name} groups={rejectionGroups(error.details)} />;
        onOutcome({ tone: 'error', content: rejected ? explanation : uploadErrorMessage(error) });
        if (rejected || error.code === 'ARCHIVO_PELIGROSO' || error.status === 413) drop(); // sending it again would give the same answer
      },
    );
  };

  return (
    <section aria-labelledby={`${id}-title`} className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="space-y-1">
        <h2 id={`${id}-title`} className="text-xl font-bold">Cargar una plantilla</h2>
        <p className="max-w-prose text-sm text-muted">El Excel oficial en blanco, sin deportistas ni datos de personas. El sistema lo comprueba antes de guardarlo.</p>
        {type === 'APM' ? <p className="max-w-prose text-sm text-muted">Conservá la hoja oculta del archivo oficial: es parte de la plantilla.</p> : null}
      </div>
      {guard.panel}
      <div className="flex flex-wrap items-center gap-3">
        <input id={`${id}-file`} ref={inputRef} type="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" disabled={busy}
          aria-describedby={`${id}-help`} onChange={(event) => choose(event.target.files?.[0])} className="peer sr-only" />
        <label htmlFor={`${id}-file`} className={cn(PICKER, busy ? 'opacity-60' : 'cursor-pointer hover:bg-accent-soft')}><Icon name="files" />{file ? 'Elegir otro archivo' : 'Elegir el archivo'}</label>
        <Button variant={file ? 'primary' : 'outline'} disabled={!file || busy} loading={upload.isPending} onClick={send}>{upload.isPending ? null : <Icon name="upload" />}Cargar y validar</Button>
      </div>
      <p id={`${id}-help`} className="break-words text-sm text-muted">{file ? `Archivo elegido: ${file.name}` : `Un archivo .xlsx de hasta ${MAX_SIZE}.`}</p>
      {upload.isPending ? <p role="status" className="text-sm text-muted">{progress < 1 ? 'Enviando el archivo…' : 'Comprobando la plantilla. Puede tardar unos segundos…'}</p> : null}
    </section>
  );
}
