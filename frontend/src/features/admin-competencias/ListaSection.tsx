import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ModulesChecking } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { useId, useRef, useState, type FormEvent } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Button } from '@/components/ui/button';
import { Status, Tag } from '@/components/ui/status';
import { FIRST_BIRTH_DATE, isBirthDate, schoolToday } from '@/features/admin-deportistas/athlete-form';
import { INVALID_BIRTH_DATE } from '@/features/admin-deportistas/messages';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from '@/features/admin-plantillas/location';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, readLost } from '@/lib/api-error';
import { saveFile } from '@/lib/save-file';
import { formatDay, formatInstant } from './datetime';
import { competitionsKey, useCompetition, useListVersions, useWrite } from './hooks';
import {
  CATEGORIES, confirmVersion, downloadDraft, downloadVersion, getHeading, getPreview, restoreStaff, saveHeading, saveStaff,
  setCategory, STAFF_ROLES, type Heading, type Missing, type Participant, type Preview, type Staff, type StaffRole,
} from './lista-api';
import { writeErrorMessage } from './messages';
import type { CompetitionState } from './schemas';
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
  'entrenador.fechaNacimiento': 'falta un nacimiento válido del entrenador',
  'delegado.dni': 'falta el DNI del delegado',
  'delegado.fechaNacimiento': 'falta un nacimiento válido del delegado',
  participantes: 'no hay deportistas confirmados',
  apellido: 'falta el apellido',
  nombre: 'falta el nombre',
  dni: 'falta el DNI',
  fechaNacimiento: 'falta una fecha de nacimiento válida',
  categoria: 'no tiene categoría por edad',
  rama: 'falta la rama',
  divisional: 'falta la divisional',
  numeroCorredor: 'falta el número de deportista',
  'rama.desconocida': 'la rama tiene que ser Damas o Varones',
  'divisional.desconocida': 'la divisional tiene que ser Escuela, Transición, Intermedia o Federados',
};

const fullName = (p: Participant) => [p.apellido, p.nombre].filter(Boolean).join(', ') || 'Sin nombre';

function errorText(error: ApiError): string {
  switch (error.code) {
    case 'LISTA_INCOMPLETA': return 'Faltan datos para generar la lista. Mostramos la versión actual.';
    case 'ALMACEN_NO_DISPONIBLE': return 'El almacenamiento de archivos no está disponible. Intentá de nuevo más tarde o probá descargar el borrador.';
    case 'PLANTILLA_DANIADA': return 'El archivo de la plantilla vigente está dañado. No se generó ninguna lista: hay que activar otra plantilla.';
    case 'PLANTILLA_NO_COMPATIBLE': return 'El sistema no puede completar la plantilla vigente. No se generó ninguna lista: hay que activar otra plantilla.';
    case 'COMPETENCIA_NO_CERRADA': return 'La lista se genera solo con la competencia cerrada.';
    default: return writeErrorMessage(error);
  }
}

/** A failed download changed nothing: the uncertain-write wording does not apply. */
function downloadErrorText(error: ApiError): string {
  const known = ['LISTA_INCOMPLETA', 'ALMACEN_NO_DISPONIBLE', 'COMPETENCIA_NO_CERRADA', 'PLANTILLA_DANIADA', 'PLANTILLA_NO_COMPATIBLE'];
  return error.code !== null && known.includes(error.code) ? errorText(error) : 'No pudimos descargar el archivo. Intentá de nuevo.';
}

/** The draft reads no versions: only the season's template can be out of reach. */
function draftErrorText(error: ApiError): string {
  return error.code === 'ALMACEN_NO_DISPONIBLE' ? 'La plantilla vigente no está disponible en este momento. Intentá de nuevo más tarde.' : downloadErrorText(error);
}

const missingText = (m: Missing) => FIELD_NAMES[m.campo] ?? m.campo;

/** The template belongs to the season and the type of this competition, already read by the page. */
function TemplateLink({ competitionId }: { competitionId: string }) {
  const { data } = useCompetition(competitionId);
  const offered = useModules().offered('accesoPlantillas');
  if (!data || !offered) return null;
  return <p className="mt-2">La plantilla se activa en <Link className="font-semibold underline underline-offset-4" to={`${TEMPLATES_PATH}?${new URLSearchParams({ temporada: data.temporadaId, tipo: data.tipo }).toString()}`}>{TEMPLATES_TITLE}</Link>.</p>;
}

/** What prevents generating, said once per person: first the list itself, then each athlete. */
function MissingList({ competitionId, items, participants }: { competitionId: string; items: Missing[]; participants: Participant[] }) {
  const people = participants.map((p) => ({ p, missing: items.filter((m) => m.alcance === 'DEPORTISTA' && m.id === p.convocatoriaId) })).filter(({ missing }) => missing.length > 0);
  const known = new Set(people.flatMap(({ missing }) => missing));
  const unknown = items.some((m) => m.campo.endsWith('.desconocida'));
  return (
    <Alert tone="error">
      <p className="font-semibold">{unknown ? 'Hay datos por completar o corregir. No se puede generar la lista.' : 'Faltan datos. No se puede generar la lista.'}</p>
      <ul aria-label="Datos faltantes" className="mt-1 list-disc space-y-0.5 pl-5">
        {items.filter((m) => !known.has(m)).map((m) => <li key={`${m.id}-${m.campo}`}>{missingText(m)}</li>)}
        {people.map(({ p, missing }) => <li key={p.convocatoriaId}>{fullName(p)}: {missing.map(missingText).join(', ')}</li>)}
      </ul>
      {people.length > 0 ? <p className="mt-2">{unknown ? 'Los datos de cada deportista se completan o corrigen en su ficha.' : 'Los datos de cada deportista se completan en su ficha.'}</p> : null}
      {items.some((m) => m.alcance === 'PLANTILLA') ? <TemplateLink competitionId={competitionId} /> : null}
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
  // What the server last accepted, until the reread replaces this form.
  const [saved, setSaved] = useState([heading.organizador ?? '', heading.categoriaEncabezado ?? '']);
  const guard = useUnsavedChangesGuard(organizer !== saved[0] || label !== saved[1], { insideView: true });
  const write = useWrite(() => saveHeading(competitionId, {
    organizador: organizer.trim() || null, categoriaEncabezado: label.trim() || null, versionEsperada: heading.version,
  }));
  function submit(event: FormEvent) {
    event.preventDefault();
    onError(null);
    write.mutate(undefined, { onSuccess: () => { setSaved([organizer, label]); onSaved('Encabezado guardado.'); }, onError: (e) => onError(errorText(e)) });
  }
  return (
    <form onSubmit={submit} className="grid gap-3 rounded-2xl border border-line bg-surface p-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
      {guard.panel ? <div className="sm:col-span-3">{guard.panel}</div> : null}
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
  const [birthError, setBirthError] = useState(false);
  const typed = JSON.stringify([last, first, dni, birth]);
  const [saved, setSaved] = useState(typed);
  const guard = useUnsavedChangesGuard(typed !== saved, { insideView: true });
  const birthRef = useRef<HTMLInputElement>(null);
  const birthErrorId = useId();
  const own = current?.origen === 'COMPETENCIA';
  const write = useWrite((competition: boolean) => saveStaff(competitionId, role, competition, {
    apellido: last.trim(), nombre: first.trim(), dni: dni.trim() || null, fechaNacimiento: birth || null,
    // A default and an override are different records: the version on screen belongs to only one of them.
    versionEsperada: current && own === competition ? current.version : '0',
  }));
  const restore = useWrite(() => restoreStaff(competitionId, role, current?.version ?? '0'));
  const run = (competition: boolean) => {
    onError(null);
    write.mutate(competition, { onSuccess: () => { setSaved(typed); onSaved(`${ROLE_NAMES[role]} guardado.`); }, onError: (e) => onError(errorText(e)), onSettled: dialog.close });
  };
  const dialog = useDialog<true>();
  const withValidBirth = (action: () => void) => {
    if (birth === '' || isBirthDate(birth)) return action();
    onError(null);
    setBirthError(true);
    birthRef.current?.focus();
  };
  const busy = write.isPending || restore.isPending;
  const incomplete = last.trim() === '' || first.trim() === '';

  return (
    <fieldset className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <legend className="px-1 font-bold">{ROLE_NAMES[role]}</legend>
      <p className="text-sm text-muted">{current ? (own ? 'Solo para esta competencia' : 'Predeterminado del club') : 'Sin designar'}</p>
      {guard.panel}
      <div className="grid gap-3 sm:grid-cols-2">
        <label className="text-sm font-semibold">Apellido<input className={inputClass} value={last} onChange={(e) => setLast(e.target.value)} /></label>
        <label className="text-sm font-semibold">Nombre<input className={inputClass} value={first} onChange={(e) => setFirst(e.target.value)} /></label>
        <label className="text-sm font-semibold">DNI<input className={inputClass} inputMode="numeric" autoComplete="off" value={dni} onChange={(e) => setDni(e.target.value)} /></label>
        <div>
          <label className="text-sm font-semibold">Nacimiento<input ref={birthRef} className={inputClass} type="date" min={FIRST_BIRTH_DATE} max={schoolToday()} value={birth}
            aria-invalid={birthError || undefined} aria-describedby={birthError ? birthErrorId : undefined} onChange={(e) => { setBirth(e.target.value); setBirthError(false); }} /></label>
          {birthError ? <p id={birthErrorId} className="text-sm font-medium text-red-800">{INVALID_BIRTH_DATE}</p> : null}
        </div>
      </div>
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" disabled={busy || incomplete} onClick={() => withValidBirth(() => run(true))}>Usar en esta competencia</Button>
        {own ? (
          <Button variant="outline" disabled={busy} onClick={() => { onError(null); restore.mutate(undefined, { onSuccess: () => onSaved(`${ROLE_NAMES[role]} del club restaurado.`), onError: (e) => onError(errorText(e)) }); }}>Volver al del club</Button>
        ) : (
          <Button variant="outline" disabled={busy || incomplete} onClick={({ currentTarget }) => withValidBirth(() => { onError(null); dialog.show(true, currentTarget); })}>Guardar como predeterminado</Button>
        )}
      </div>
      {dialog.open ? (
        <ConfirmDialog title={`Cambiar el ${ROLE_NAMES[role].toLowerCase()} del club`} busy={busy} returnFocus={dialog.open.trigger} onCancel={dialog.close}
          description={<p className="text-sm">Se usa en todas las competencias que no tengan uno propio. Las versiones definitivas ya confirmadas no cambian.</p>}>
          <Button disabled={busy} onClick={() => run(false)}>Confirmar cambio</Button>
        </ConfirmDialog>
      ) : null}
    </fieldset>
  );
}

/** Chosen first and saved with its own button: moving through the options with the keyboard must not write each of them. */
function CategoryControl({ competitionId, participant: p, onError, onSaved }: { competitionId: string; participant: Participant; onError: (text: string | null) => void; onSaved: (text: string) => void }) {
  const saved = p.categoriaAjustada ?? '';
  const [draft, setDraft] = useState<string | null>(null);
  const [seen, setSeen] = useState(p.version);
  const select = useRef<HTMLSelectElement>(null);
  // Another version arrived: what the server kept replaces the draft.
  if (seen !== p.version) {
    setSeen(p.version);
    setDraft(null);
  }
  const value = draft ?? saved;
  const [sent, setSent] = useState<string | null>(null);
  const guard = useUnsavedChangesGuard(value !== saved && value !== sent, { insideView: true });
  const write = useWrite(() => setCategory(competitionId, p.convocatoriaId, value || null, p.version));
  const name = fullName(p);
  function submit() {
    if (write.isPending) return;
    onError(null);
    select.current?.focus(); // the button leaves once it is saved
    write.mutate(undefined, { onSuccess: () => { setSent(value); onSaved(`Categoría de ${name} guardada.`); }, onError: (e) => onError(errorText(e)) });
  }
  return (
    <div className="space-y-2">
      {guard.panel}
      <select ref={select} aria-label={`Categoría de ${name}`} aria-busy={write.isPending || undefined} className={selectClass} value={value} onChange={(e) => { if (!write.isPending) setDraft(e.target.value); }}>
        <option value="">{p.categoriaCalculada ? `Por edad: ${CATEGORY_LABELS[p.categoriaCalculada]}` : 'Sin categoría por edad'}</option>
        {CATEGORIES.map((c) => <option key={c} value={c}>Excepción: {CATEGORY_LABELS[c]}</option>)}
      </select>
      {value !== saved ? (
        <div className="flex flex-wrap gap-2">
          <Button disabled={write.isPending} aria-label={`Guardar la categoría de ${name}`}
            onClick={submit}>Guardar</Button>
          <Button variant="outline" disabled={write.isPending} aria-label={`Descartar el cambio de categoría de ${name}`} onClick={() => { select.current?.focus(); setDraft(null); }}>Descartar</Button>
        </div>
      ) : null}
    </div>
  );
}

/** Consecutive athletes of one category. The order is the server's, from «Mayor» to «Promocional», and it is never sorted here. */
function byCategory(participants: Participant[]) {
  const groups: { category: string | null; from: number; people: Participant[] }[] = [];
  participants.forEach((p, index) => {
    const last = groups.at(-1);
    if (last && last.category === p.categoria) last.people.push(p);
    else groups.push({ category: p.categoria, from: index + 1, people: [p] });
  });
  return groups;
}

function Participants({ competitionId, participants, onError, onSaved }: { competitionId: string; participants: Participant[]; onError: (text: string | null) => void; onSaved: (text: string) => void }) {
  if (participants.length === 0) return <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">Nadie confirmó su participación.</p>;
  return (
    <div className="space-y-4">
      {byCategory(participants).map(({ category, from, people }) => {
        const label = category === null ? 'Sin categoría' : (CATEGORY_LABELS[category] ?? category);
        return (
          <div key={`${category}-${from}`} className="space-y-2">
            <h4 className="flex items-baseline gap-2 font-bold">{label}<span className="text-sm font-normal text-muted">{people.length === 1 ? '1 deportista' : `${people.length} deportistas`}</span></h4>
            <ol aria-label={`Confirmados: ${label}`} start={from} className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
              {people.map((p, index) => (
                <li key={p.convocatoriaId} className="grid gap-3 px-4 py-3 text-sm md:grid-cols-[minmax(0,1fr)_16rem] md:items-center">
                  <div className="min-w-0 break-words">
                    <p className="text-base font-semibold">{from + index}. {fullName(p)}</p>
                    <p className="text-muted">
                      DNI {p.dniEnmascarado ?? 'sin dato'} · {p.fechaNacimiento ? formatDay(p.fechaNacimiento) : 'sin nacimiento'} · N.º {p.numeroCorredor ?? '—'} · {[p.rama, p.divisional].filter(Boolean).join(' ') || 'sin rama'}
                    </p>
                    <Warnings codes={p.advertencias} />
                  </div>
                  <CategoryControl competitionId={competitionId} participant={p} onError={onError} onSaved={onSaved} />
                </li>
              ))}
            </ol>
          </div>
        );
      })}
    </div>
  );
}

function Versions({ competitionId, onError }: { competitionId: string; onError: (text: string | null) => void }) {
  const versions = useListVersions(competitionId);
  const latest = Math.max(0, ...(versions.data ?? []).map((v) => v.numero));
  const download = useWrite(async (numero: number) => saveFile(await downloadVersion(competitionId, numero), `lista-buena-fe-v${numero}.xlsx`));
  return (
    <div className="space-y-3">
      <div>
        <h3 className="text-lg font-bold">Versiones definitivas</h3>
        <p className="text-sm text-muted">Cada versión guarda el Excel exacto que se confirmó. No se modifica ni se borra.</p>
      </div>
      {versions.isPending ? <LoadingBlock label="Cargando versiones…" /> : null}
      {versions.isError ? <ReadFailure error={versions.error} onRetry={() => void versions.refetch()} /> : null}
      {versions.data?.length === 0 ? <p className="text-sm text-muted">Todavía no hay versiones confirmadas.</p> : null}
      {versions.data && versions.data.length > 0 ? (
        <ul aria-label="Versiones" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
          {versions.data.map((v) => (
            <li key={v.numero} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-sm">
              <div className="min-w-0 space-y-1">
                <p className="flex flex-wrap items-center gap-2 text-base font-semibold">Versión {v.numero}{v.numero === latest ? <Status tone="ok">Última</Status> : null}</p>
                <p className="text-muted">{v.participantes === 1 ? '1 deportista' : `${v.participantes} deportistas`} · {formatInstant(v.confirmadaEn)}</p>
              </div>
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
  const canConfirm = useModules().active('confirmacionLista');
  const draft = useWrite(async () => saveFile(await downloadDraft(competitionId), 'lista-buena-fe-borrador.xlsx'));
  const confirm = useWrite((revision: string) => confirmVersion(competitionId, revision));
  const report = (text: string | null) => { setDone(null); setFailure(text); };
  const saved = (text: string) => { setDone(text); onSaved(); };

  return (
    <>
      {failure ? <ErrorNotice>{failure}</ErrorNotice> : null}
      {done ? <Alert tone="success">{done}</Alert> : null}
      <div className="flex flex-wrap items-center gap-2">
        {preview.exportable ? <Status tone="ok">Lista completa</Status> : <Status tone="error">Lista incompleta</Status>}
        <Tag>{preview.formato === 'NACIONAL' ? 'Formato Nacional · hoja Intermedia' : `Formato ${preview.formato}`}</Tag>
        <Tag>{preview.participantes.length === 1 ? '1 deportista' : `${preview.participantes.length} deportistas`}</Tag>
      </div>
      {preview.faltantes.length > 0 ? <MissingList competitionId={competitionId} items={preview.faltantes} participants={preview.participantes} /> : null}
      <h3 className="text-lg font-bold">Encabezado</h3>
      {/* Keyed by version: after a write the form shows what the server kept. */}
      <HeadingForm key={heading.version} competitionId={competitionId} heading={heading} onError={report} onSaved={saved} />
      <h3 className="text-lg font-bold">Responsables</h3>
      <div className="grid gap-4 md:grid-cols-2">
        {STAFF_ROLES.map((role) => {
          const current = preview.responsables.find((r) => r.funcion === role);
          return <StaffForm key={`${role}-${current?.origen}-${current?.version}`} competitionId={competitionId} role={role} current={current} onError={report} onSaved={saved} />;
        })}
      </div>
      <div>
        <h3 className="text-lg font-bold">Deportistas confirmados</h3>
        <p className="text-sm text-muted">De Mayor a Promocional y por apellido, como salen en el Excel. Las advertencias no impiden generar la lista.</p>
      </div>
      <Participants competitionId={competitionId} participants={preview.participantes} onError={report} onSaved={setDone} />
      <div>
        <h3 className="text-lg font-bold">Generar</h3>
        <p className="text-sm text-muted">{preview.exportable ? (canConfirm ? 'Descargá el borrador, revisalo y después confirmá la versión definitiva.' : 'Podés descargar el borrador y revisarlo.') : 'Completá los datos que faltan para poder generar la lista.'}</p>
      </div>
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" disabled={!preview.exportable || draft.isPending}
          onClick={() => { report(null); draft.mutate(undefined, { onError: (e) => report(draftErrorText(ApiError.from(e))) }); }}>
          Descargar borrador
        </Button>
        {canConfirm ? (
          <Button disabled={!preview.exportable || confirm.isPending} onClick={(e) => { report(null); dialog.show(preview.revision, e.currentTarget); }}>
            Confirmar versión definitiva
          </Button>
        ) : null}
      </div>
      {canConfirm ? null : <Alert tone="warning">El almacenamiento de archivos no está habilitado: por ahora no se puede confirmar la versión definitiva.</Alert>}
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

/** Preparing the list of a closed competition. Personal data is dropped from memory when the screen leaves. */
function Preparation({ competitionId, focusTitle }: { competitionId: string; focusTitle: () => void }) {
  const preview = useQuery({ queryKey: [...competitionsKey, competitionId, 'list-preview'], queryFn: () => getPreview(competitionId), gcTime: 0, retry: false });
  const heading = useQuery({ queryKey: [...competitionsKey, competitionId, 'list-heading'], queryFn: () => getHeading(competitionId), gcTime: 0, retry: false });
  const lost = [preview, heading].find(readLost);
  if (lost) return <ReadFailure error={lost.error} onRetry={() => { void preview.refetch(); void heading.refetch(); }} />;
  if (!preview.data || !heading.data) return <LoadingBlock label="Preparando la lista…" />;
  return <Content competitionId={competitionId} preview={preview.data} heading={heading.data} onSaved={focusTitle} />;
}

/** What was confirmed stays available once the competition is finished or cancelled; nothing new can be generated. */
function Archive({ competitionId, notice }: { competitionId: string; notice: string }) {
  const [failure, setFailure] = useState<string | null>(null);
  return (
    <>
      <Alert>{notice}</Alert>
      {failure ? <Alert tone="error">{failure}</Alert> : null}
      <Versions competitionId={competitionId} onError={setFailure} />
    </>
  );
}

/** Good-faith list: one per competition, prepared only while it is closed. */
export function ListaSection({ competitionId, state }: { competitionId: string; state: CompetitionState }) {
  const title = useRef<HTMLHeadingElement>(null);
  const modules = useModules();
  const writable = modules.active('competencias');
  return (
    <section aria-labelledby="list-title" className="space-y-4">
      <h2 id="list-title" ref={title} tabIndex={-1} className="text-xl font-bold">Lista de buena fe</h2>
      {state === 'CERRADA' && modules.status !== 'ready' ? (modules.status === 'loading' ? <ModulesChecking /> : null) // an error is the portal's to say
        : state === 'CERRADA' && writable ? <Preparation competitionId={competitionId} focusTitle={() => title.current?.focus()} />
        : state === 'FINALIZADA' || state === 'CANCELADA' ? <Archive competitionId={competitionId} notice="La competencia ya no admite nuevas versiones de la lista." />
          : state === 'CERRADA' ? <Archive competitionId={competitionId} notice="No se generan nuevas versiones de la lista. Las confirmadas se pueden descargar." />
          : <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">La lista se genera cuando la competencia está cerrada, con quienes confirmaron que participan.</p>}
    </section>
  );
}
