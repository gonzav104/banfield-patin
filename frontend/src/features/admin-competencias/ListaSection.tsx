import { useRef, useState, type FormEvent } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { formatDay, formatInstant } from './datetime';
import { competitionsKey, useWrite } from './hooks';
import {
  CATEGORIES, confirmVersion, downloadDraft, downloadVersion, getHeading, getPreview, getVersions, restoreStaff, saveHeading, saveStaff,
  setCategory, STAFF_ROLES, type Heading, type Missing, type Participant, type Preview, type Staff, type StaffRole,
} from './lista-api';
import { writeErrorMessage } from './messages';
import { ReadFailure, selectClass, useDialog, Warnings } from './ui';

const inputClass = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-base text-ink';
const CATEGORY_LABELS: Record<string, string> = {
  MAYOR: 'Mayor', JUVENIL: 'Juvenil', CUARTA: 'Cuarta', QUINTA: 'Quinta', SEXTA: 'Sexta', PROMOCIONAL: 'Promocional',
};
const ROLE_NAMES: Record<StaffRole, string> = { ENTRENADOR: 'Entrenador', DELEGADO: 'Delegado' };
const FIELD_NAMES: Record<string, string> = {
  temporada: 'no hay una plantilla aprobada para la temporada',
  institucion: 'falta el nombre federativo del club',
  organizador: 'falta el organizador',
  entrenador: 'falta el entrenador',
  delegado: 'falta el delegado',
  'entrenador.dni': 'falta el DNI del entrenador',
  'entrenador.fechaNacimiento': 'falta el nacimiento del entrenador',
  'delegado.dni': 'falta el DNI del delegado',
  'delegado.fechaNacimiento': 'falta el nacimiento del delegado',
  participantes: 'no hay deportistas confirmados',
  apellido: 'falta el apellido',
  nombre: 'falta el nombre',
  dni: 'falta el DNI',
  fechaNacimiento: 'falta la fecha de nacimiento',
  categoria: 'no tiene categoría por edad',
  rama: 'falta la rama',
  divisional: 'falta la divisional',
  numeroCorredor: 'falta el número de deportista',
};

const fullName = (p: Participant) => [p.apellido, p.nombre].filter(Boolean).join(', ') || 'Sin nombre';

function errorText(error: ApiError): string {
  switch (error.code) {
    case 'LISTA_INCOMPLETA': return 'Faltan datos para generar la lista. Mostramos la versión actual.';
    case 'ALMACEN_NO_DISPONIBLE': return 'El archivo de versiones no está disponible. Podés descargar el borrador.';
    case 'COMPETENCIA_NO_CERRADA': return 'La lista se genera solo con la competencia cerrada.';
    default: return writeErrorMessage(error);
  }
}

/** A failed download changed nothing: the uncertain-write wording does not apply. */
function downloadErrorText(error: ApiError): string {
  const known = ['LISTA_INCOMPLETA', 'ALMACEN_NO_DISPONIBLE', 'COMPETENCIA_NO_CERRADA'];
  return error.code !== null && known.includes(error.code) ? errorText(error) : 'No pudimos descargar el archivo. Intentá de nuevo.';
}

/** Hands the file to the browser and forgets it. */
function save(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

function MissingList({ items, participants }: { items: Missing[]; participants: Participant[] }) {
  return (
    <Alert tone="error">
      <p className="font-semibold">Faltan datos. No se puede generar la lista.</p>
      <ul aria-label="Datos faltantes" className="list-disc pl-5">
        {items.map((m) => {
          const who = m.alcance === 'DEPORTISTA' ? participants.find((p) => p.convocatoriaId === m.id) : undefined;
          return <li key={`${m.id}-${m.campo}`}>{who ? `${fullName(who)}: ` : ''}{FIELD_NAMES[m.campo] ?? m.campo}</li>;
        })}
      </ul>
    </Alert>
  );
}

function HeadingForm({ competitionId, heading, onError, onSaved }: {
  competitionId: string;
  heading: Heading;
  onError: (text: string | null) => void;
  onSaved: (text: string) => void;
}) {
  const [organizer, setOrganizer] = useState(heading.organizador ?? '');
  const [label, setLabel] = useState(heading.categoriaEncabezado ?? '');
  const write = useWrite(() => saveHeading(competitionId, {
    organizador: organizer.trim() || null, categoriaEncabezado: label.trim() || null, versionEsperada: heading.version,
  }));
  function submit(event: FormEvent) {
    event.preventDefault();
    onError(null);
    write.mutate(undefined, { onSuccess: () => onSaved('Encabezado guardado.'), onError: (e) => onError(errorText(e)) });
  }
  return (
    <form onSubmit={submit} className="grid gap-3 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
      <label className="text-sm font-semibold">Organizador
        <input className={inputClass} maxLength={150} value={organizer} onChange={(e) => setOrganizer(e.target.value)} />
      </label>
      <label className="text-sm font-semibold">Categoría del encabezado (opcional)
        <input className={inputClass} maxLength={100} value={label} onChange={(e) => setLabel(e.target.value)} />
      </label>
      <Button type="submit" variant="outline" disabled={write.isPending}>Guardar encabezado</Button>
    </form>
  );
}

function StaffForm({ competitionId, role, current, onError, onSaved }: {
  competitionId: string;
  role: StaffRole;
  current: Staff | undefined;
  onError: (text: string | null) => void;
  onSaved: (text: string) => void;
}) {
  const [last, setLast] = useState(current?.apellido ?? '');
  const [first, setFirst] = useState(current?.nombre ?? '');
  const [dni, setDni] = useState(current?.dni ?? '');
  const [birth, setBirth] = useState(current?.fechaNacimiento ?? '');
  const own = current?.origen === 'COMPETENCIA';
  const write = useWrite((competition: boolean) => saveStaff(competitionId, role, competition, {
    apellido: last.trim(), nombre: first.trim(), dni: dni.trim() || null, fechaNacimiento: birth || null,
    // A default and an override are different records: the version on screen belongs to only one of them.
    versionEsperada: current && own === competition ? current.version : '0',
  }));
  const restore = useWrite(() => restoreStaff(competitionId, role, current?.version ?? '0'));
  const run = (competition: boolean) => {
    onError(null);
    write.mutate(competition, { onSuccess: () => onSaved(`${ROLE_NAMES[role]} guardado.`), onError: (e) => onError(errorText(e)) });
  };
  const busy = write.isPending || restore.isPending;
  const incomplete = last.trim() === '' || first.trim() === '';

  return (
    <fieldset className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <legend className="px-1 font-bold">{ROLE_NAMES[role]}</legend>
      <p className="text-sm text-muted">{current ? (own ? 'Solo para esta competencia' : 'Predeterminado del club') : 'Sin designar'}</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <label className="text-sm font-semibold">Apellido<input className={inputClass} value={last} onChange={(e) => setLast(e.target.value)} /></label>
        <label className="text-sm font-semibold">Nombre<input className={inputClass} value={first} onChange={(e) => setFirst(e.target.value)} /></label>
        <label className="text-sm font-semibold">DNI<input className={inputClass} inputMode="numeric" autoComplete="off" value={dni} onChange={(e) => setDni(e.target.value)} /></label>
        <label className="text-sm font-semibold">Nacimiento<input className={inputClass} type="date" value={birth} onChange={(e) => setBirth(e.target.value)} /></label>
      </div>
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" disabled={busy || incomplete} onClick={() => run(true)}>Usar en esta competencia</Button>
        {own ? (
          <Button variant="outline" disabled={busy} onClick={() => { onError(null); restore.mutate(undefined, { onSuccess: () => onSaved(`${ROLE_NAMES[role]} del club restaurado.`), onError: (e) => onError(errorText(e)) }); }}>Volver al del club</Button>
        ) : (
          <Button variant="outline" disabled={busy || incomplete} onClick={() => run(false)}>Guardar como predeterminado</Button>
        )}
      </div>
    </fieldset>
  );
}

function Participants({ competitionId, participants, onError }: { competitionId: string; participants: Participant[]; onError: (text: string | null) => void }) {
  const write = useWrite(({ p, value }: { p: Participant; value: string }) => setCategory(competitionId, p.convocatoriaId, value || null, p.version));
  return (
    <ol aria-label="Lista de confirmados" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
      {participants.map((p, index) => (
        <li key={p.convocatoriaId} className="grid gap-2 px-4 py-3 text-sm sm:grid-cols-[1fr_14rem] sm:items-center">
          <div className="break-words">
            <p className="font-semibold">{index + 1}. {fullName(p)}</p>
            <p className="text-muted">
              DNI {p.dniEnmascarado ?? 'sin dato'} · {p.fechaNacimiento ? formatDay(p.fechaNacimiento) : 'sin nacimiento'} · Nº {p.numeroCorredor ?? '—'} · {[p.rama, p.divisional].filter(Boolean).join(' ') || 'sin rama'}
            </p>
            <Warnings codes={p.advertencias} />
          </div>
          <label className="text-sm">
            <span className="sr-only">Categoría de {fullName(p)}</span>
            <select className={selectClass} disabled={write.isPending} value={p.categoriaAjustada ?? ''}
              onChange={(e) => { onError(null); write.mutate({ p, value: e.target.value }, { onError: (x) => onError(errorText(x)) }); }}>
              <option value="">{p.categoriaCalculada ? `Por edad: ${CATEGORY_LABELS[p.categoriaCalculada]}` : 'Sin categoría por edad'}</option>
              {CATEGORIES.map((c) => <option key={c} value={c}>Excepción: {CATEGORY_LABELS[c]}</option>)}
            </select>
          </label>
        </li>
      ))}
    </ol>
  );
}

function Versions({ competitionId, onError }: { competitionId: string; onError: (text: string | null) => void }) {
  const versions = useQuery({ queryKey: [...competitionsKey, competitionId, 'list-versions'], queryFn: () => getVersions(competitionId) });
  const download = useWrite(async (numero: number) => save(await downloadVersion(competitionId, numero), `lista-buena-fe-v${numero}.xlsx`));
  return (
    <div className="space-y-3">
      <h3 className="font-bold">Versiones definitivas</h3>
      {versions.isError ? <ReadFailure error={versions.error} onRetry={() => void versions.refetch()} /> : null}
      {versions.data?.length === 0 ? <p className="text-sm text-muted">Todavía no hay versiones confirmadas.</p> : null}
      {versions.data && versions.data.length > 0 ? (
        <ul aria-label="Versiones" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
          {versions.data.map((v) => (
            <li key={v.numero} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-sm">
              <span><span className="font-semibold">Versión {v.numero}</span> · {v.participantes} deportistas · {formatInstant(v.confirmadaEn)}</span>
              <Button variant="outline" disabled={download.isPending}
                onClick={() => { onError(null); download.mutate(v.numero, { onError: (e) => onError(downloadErrorText(ApiError.from(e))) }); }}>
                Descargar versión {v.numero}
              </Button>
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}

function Content({ competitionId, preview, heading, onSaved }: {
  competitionId: string;
  preview: Preview;
  heading: Heading;
  onSaved: () => void;
}) {
  const [failure, setFailure] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const dialog = useDialog<string>();
  const draft = useWrite(async () => save(await downloadDraft(competitionId), 'lista-buena-fe-borrador.xlsx'));
  const confirm = useWrite((revision: string) => confirmVersion(competitionId, revision));
  const report = (text: string | null) => { setDone(null); setFailure(text); };
  const saved = (text: string) => { setDone(text); onSaved(); };

  return (
    <>
      {failure ? <Alert tone="error">{failure}</Alert> : null}
      {done ? <Alert tone="success">{done}</Alert> : null}
      {preview.faltantes.length > 0 ? <MissingList items={preview.faltantes} participants={preview.participantes} /> : null}
      {/* Keyed by version: after a write the form shows what the server kept. */}
      <HeadingForm key={heading.version} competitionId={competitionId} heading={heading} onError={report} onSaved={saved} />
      <div className="grid gap-4 md:grid-cols-2">
        {STAFF_ROLES.map((role) => {
          const current = preview.responsables.find((r) => r.funcion === role);
          return <StaffForm key={`${role}-${current?.origen}-${current?.version}`} competitionId={competitionId} role={role} current={current} onError={report} onSaved={saved} />;
        })}
      </div>
      <Participants competitionId={competitionId} participants={preview.participantes} onError={report} />
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" disabled={!preview.exportable || draft.isPending}
          onClick={() => { report(null); draft.mutate(undefined, { onError: (e) => report(downloadErrorText(ApiError.from(e))) }); }}>
          Descargar borrador
        </Button>
        <Button disabled={!preview.exportable || confirm.isPending} onClick={(e) => { report(null); dialog.show(preview.revision, e.currentTarget); }}>
          Confirmar versión definitiva
        </Button>
      </div>
      <Versions competitionId={competitionId} onError={report} />
      {dialog.open ? (
        <ConfirmDialog title="Confirmar la versión definitiva" busy={confirm.isPending} returnFocus={dialog.open.trigger} onCancel={dialog.close}
          description={<p className="text-sm">Se guarda el Excel de {preview.participantes.length} deportistas tal como está ahora. Las versiones confirmadas no se modifican ni se borran.</p>}>
          <Button disabled={confirm.isPending} onClick={() => confirm.mutate(dialog.open!.value, {
            onSuccess: (v) => { dialog.close(); setDone(`Versión ${v.numero} confirmada.`); },
            onError: (e) => { dialog.close(); report(errorText(e)); },
          })}>
            Confirmar
          </Button>
        </ConfirmDialog>
      ) : null}
    </>
  );
}

/** Good-faith list of a closed competition. Personal data is dropped from memory when the screen leaves. */
export function ListaSection({ competitionId }: { competitionId: string }) {
  const preview = useQuery({ queryKey: [...competitionsKey, competitionId, 'list-preview'], queryFn: () => getPreview(competitionId), gcTime: 0, retry: false });
  const heading = useQuery({ queryKey: [...competitionsKey, competitionId, 'list-heading'], queryFn: () => getHeading(competitionId), gcTime: 0, retry: false });
  const error = preview.error ?? heading.error;
  const title = useRef<HTMLHeadingElement>(null);
  return (
    <section aria-labelledby="list-title" className="space-y-4">
      <h2 id="list-title" ref={title} tabIndex={-1} className="text-xl font-bold">Lista de buena fe</h2>
      {error ? <ReadFailure error={error} onRetry={() => { void preview.refetch(); void heading.refetch(); }} />
        : preview.data && heading.data ? <Content competitionId={competitionId} preview={preview.data} heading={heading.data} onSaved={() => title.current?.focus()} />
          : <LoadingBlock label="Preparando la lista…" />}
    </section>
  );
}
