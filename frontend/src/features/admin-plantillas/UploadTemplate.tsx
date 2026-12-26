import { useId, useMemo, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErrorNotice } from '@/components/ui/error-notice';
import type { CompetitionType } from '@/features/admin-competencias/schemas';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { uploadTemplate, type Revision } from './api';
import { useTemplateWrite } from './hooks';
import { MAX_BYTES, rejectionGroups, uploadErrorMessage, type Rejection } from './messages';

const PICKER = 'inline-flex min-h-11 items-center justify-center rounded-lg border border-line bg-surface px-4 text-sm font-semibold text-ink peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-accent';

/** What the server would refuse anyway, said before sending it. The server checks everything again. */
function localProblem(file: File): string | null {
  if (!/\.xlsx$/i.test(file.name)) return 'El archivo tiene que ser un Excel .xlsx. Si es .xls, abrilo en Excel y guardalo como .xlsx.';
  if (file.size === 0) return 'El archivo está vacío. Elegí otro.';
  if (file.size > MAX_BYTES) return 'El archivo supera los 5 MB. Reducí el tamaño de las imágenes en Excel y volvé a cargarlo.';
  return null;
}

type Failure = { text: string } | { rejected: string; groups: Rejection[] };

function RejectedFile({ name, groups }: { name: string; groups: Rejection[] }) {
  return (
    <>
      <p className="break-words font-semibold">«{name}» no sirve como plantilla. No se guardó nada.</p>
      {groups.map((group) => (
        <div key={group.title} className="mt-3">
          <p className="font-semibold" aria-hidden="true">{group.title}</p>
          <ul aria-label={group.title} className="mt-1 list-disc space-y-1 break-words pl-5">
            {group.reasons.map((reason) => <li key={reason}>{reason}</li>)}
          </ul>
        </div>
      ))}
      <p className="mt-3">Corregilo en Excel, guardalo y volvé a cargarlo.</p>
    </>
  );
}

export function UploadTemplate({ seasonId, type, known, disabled, onStart, onUploaded }: {
  seasonId: string;
  type: CompetitionType;
  /** Ids already on screen: the server answers with the same revision when the file was already uploaded. */
  known: string[];
  disabled: boolean;
  onStart: () => void;
  onUploaded: (revision: Revision) => void;
}) {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [failure, setFailure] = useState<Failure | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [progress, setProgress] = useState(0);
  const upload = useTemplateWrite(uploadTemplate);
  const busy = disabled || upload.isPending;
  // The notice takes the focus when its content changes: the same element while the failure is the same.
  const notice = useMemo(() => (!failure ? null : 'text' in failure ? failure.text : <RejectedFile name={failure.rejected} groups={failure.groups} />), [failure]);

  const drop = () => { setFile(null); if (input.current) input.current.value = ''; };
  const choose = (selected: File | undefined) => {
    if (!selected) return; // the picker was cancelled: what was chosen stays
    setFailure(null);
    setDone(null);
    const problem = localProblem(selected);
    if (problem) { drop(); setFailure({ text: problem }); return; }
    setFile(selected);
  };
  const send = () => {
    if (!file) return;
    onStart();
    setFailure(null);
    setDone(null);
    setProgress(0);
    upload.mutate({ file, seasonId, type, onProgress: setProgress }, {
      onSuccess: (revision) => {
        drop();
        setDone(known.includes(revision.id)
          ? `Ese archivo ya estaba cargado: es la revisión ${revision.revision}.`
          : `La plantilla pasó los controles: es la revisión ${revision.revision}. Todavía no se usa: revisá los campos, descargá la prueba y activala.`);
        onUploaded(revision);
      },
      onError: (raw) => {
        const error = ApiError.from(raw);
        const groups = error.code === 'PLANTILLA_RECHAZADA' ? rejectionGroups(error.details) : [];
        setFailure(groups.length > 0 ? { rejected: file.name, groups } : { text: error.code === 'PLANTILLA_RECHAZADA' ? 'El archivo no sirve como plantilla. No se guardó nada.' : uploadErrorMessage(error) });
        if (error.code === 'PLANTILLA_RECHAZADA' || error.code === 'ARCHIVO_PELIGROSO' || error.status === 413) drop(); // sending it again would give the same answer
      },
    });
  };

  return (
    <section aria-labelledby={`${id}-title`} className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="space-y-1">
        <h2 id={`${id}-title`} className="text-xl font-bold">Cargar una plantilla</h2>
        <p className="max-w-prose text-sm text-muted">El Excel oficial en blanco, sin deportistas ni datos de personas. El sistema lo comprueba antes de guardarlo y no lo usa hasta que lo actives.</p>
      </div>
      {failure ? <ErrorNotice>{notice}</ErrorNotice> : null}
      {done ? <Alert tone="success">{done}</Alert> : null}
      <div className="flex flex-wrap items-center gap-3">
        <input id={`${id}-file`} ref={input} type="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" disabled={busy}
          aria-describedby={`${id}-help`} onChange={(event) => choose(event.target.files?.[0])} className="peer sr-only" />
        <label htmlFor={`${id}-file`} className={cn(PICKER, busy ? 'opacity-60' : 'cursor-pointer hover:bg-accent-soft')}>{file ? 'Elegir otro archivo' : 'Elegir el archivo'}</label>
        <Button disabled={!file || busy} loading={upload.isPending} onClick={send}>Cargar y validar</Button>
      </div>
      <p id={`${id}-help`} className="break-words text-sm text-muted">{file ? `Archivo elegido: ${file.name}` : 'Un archivo .xlsx de hasta 5 MB.'}</p>
      {upload.isPending ? <p role="status" className="text-sm text-muted">{progress < 1 ? 'Enviando el archivo…' : 'Comprobando la plantilla. Puede tardar unos segundos…'}</p> : null}
    </section>
  );
}
