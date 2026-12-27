import { Button } from '@/components/ui/button';
import { Icon } from '@/components/ui/icon';
import { Status } from '@/components/ui/status';
import { formatInstant } from '@/features/admin-competencias/datetime';
import type { FieldMap, Revision, Templates } from './api';
import { stateOf, STATES, type RevisionState } from './messages';
import { Warnings } from './Warnings';

function Fields({ title, rows }: { title: string; rows: [string, string][] }) {
  return (
    <div className="min-w-0">
      <h4 className="text-sm font-bold">{title}</h4>
      <dl className="mt-1 divide-y divide-line text-sm">
        {rows.map(([name, value]) => (
          <div key={name} className="flex justify-between gap-4 py-1.5">
            <dt className="text-muted">{name}</dt>
            <dd className="min-w-0 break-words text-right font-semibold tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

/** A row of the table, or none when the list of this type has no such field. */
const field = (name: string, value: string | null | undefined): [string, string][] => (value ? [[name, value]] : []);

/** In the order of the sheet, left to right: an APM list has the club and says the function of each responsible person in the category. */
function columnRows({ columnas: c }: FieldMap): [string, string][] {
  const start: [string, string][] = [['Orden', c.orden], ['Licencia', c.licencia], ['Número', c.numero]];
  const end: [string, string][] = [['Nacimiento', c.nacimiento], ['Documento', c.documento]];
  return c.club
    ? [...start, ['Apellido y nombre', c.nombre], ['Categoría o función', c.categoria], ['Club', c.club], ...end]
    : [...start, ['Función', c.funcion], ['Apellido y nombre', c.nombre], ...end, ['Categoría', c.categoria]];
}

/** The rows of the staff also follow the sheet. Between the delegate and the coach an APM list keeps one more, which the club leaves empty. */
function staffRows(map: FieldMap): [string, string][] {
  const coach: [string, string] = ['Técnico', `Fila ${map.filaTecnico}`];
  const delegate: [string, string] = ['Delegado', `Fila ${map.filaDelegado}`];
  return map.filaTecnico < map.filaDelegado ? [coach, delegate] : [delegate, ['Subdelegado', `Fila ${map.filaDelegado + 1}, sin datos`], coach];
}

/** Where the system will write each piece of data. It is read from the labels of the file and nobody edits it by hand. */
function DetectedFields({ map, open }: { map: FieldMap; open: boolean }) {
  return (
    <details open={open} className="-mb-2 text-sm">
      <summary className="min-h-11 cursor-pointer content-center font-semibold">Campos detectados</summary>
      <p className="max-w-prose text-muted">Dónde se escribe cada dato. Si algo no coincide con tu Excel, no la actives.</p>
      <div className="mt-3 grid gap-x-8 gap-y-5 @lg:grid-cols-2 @3xl:grid-cols-3">
        <Fields title="Encabezado" rows={[['Fecha de emisión', map.emision], ...field('Institución', map.institucion), ['Evento y fecha', map.evento], ['Organizador', map.organizador], ...field('Categoría de la lista', map.categoria)]} />
        <Fields title="Filas" rows={[['Hoja', map.hoja], ['Títulos de la tabla', `Fila ${map.titulos}`], ['Deportistas', `Filas ${map.primeraFila} a ${map.primeraFila + map.capacidad - 1}`], ...staffRows(map)]} />
        <Fields title="Columnas" rows={columnRows(map)} />
      </div>
      <p className="mt-3 pb-2 text-muted">Entran {map.capacidad} deportistas. Si hay más, el sistema agrega filas iguales.</p>
    </details>
  );
}

/** What is left to do with a revision, or nothing. */
const NEXT_STEP: Partial<Record<RevisionState, string>> = {
  SIN_PROBAR: 'Para activarla, descargá la prueba: es una lista con personas inventadas, para mirar en Excel que todo quede en su lugar.',
  PROBADA: 'Antes de activarla, abrí la prueba en Excel y comprobá los datos, las imágenes y la impresión.',
};

/** What can be done with a revision. */
interface RevisionActions {
  disabled: boolean;
  onTrial: (revision: Revision) => void;
  onOriginal: (revision: Revision) => void;
  onActivate: (revision: Revision, trigger: HTMLElement) => void;
}

interface RevisionItemProps extends RevisionActions {
  revision: Revision;
  state: RevisionState;
  /** Its next step is the main action of the screen. */
  stressed: boolean;
  /** Its detected fields start open. */
  expanded: boolean;
  /** Its trial was just downloaded. */
  downloaded: boolean;
}

function RevisionItem({ revision: r, state, stressed, expanded, downloaded, disabled, onTrial, onOriginal, onActivate }: RevisionItemProps) {
  const { tone, icon, label } = STATES[state];
  const step = NEXT_STEP[state];
  return (
    <li className="@container space-y-3 px-5 py-4">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <h3 className="text-lg font-bold">Revisión {r.revision}</h3>
        <Status tone={tone} icon={icon}>{label}</Status>
        <p className="text-sm text-muted @lg:ml-auto">Cargada el {formatInstant(r.cargadaEn)} · {Math.max(1, Math.round(r.tamanioBytes / 1024))} KB</p>
      </div>
      <Warnings title="Hay algo para comprobar en este archivo" items={r.avisos} />
      {step ? <p className="max-w-prose text-sm">{step}</p> : null}
      <div className="flex flex-wrap gap-2">
        {r.probada && !r.vigente ? (
          <Button variant={stressed && state === 'PROBADA' ? 'primary' : 'outline'} disabled={disabled} aria-label={`Activar la revisión ${r.revision}`} onClick={(event) => onActivate(r, event.currentTarget)}>
            <Icon name="circle-check" />Activar
          </Button>
        ) : null}
        <Button variant={stressed && state === 'SIN_PROBAR' ? 'primary' : 'outline'} disabled={disabled} aria-label={`Descargar la prueba de la revisión ${r.revision}`} onClick={() => onTrial(r)}>
          <Icon name="download" />Descargar la prueba
        </Button>
        <Button variant="outline" disabled={disabled} aria-label={`Descargar el original de la revisión ${r.revision}`} onClick={() => onOriginal(r)}>
          <Icon name="download" />Descargar el original
        </Button>
      </div>
      <p role="status" className="text-sm font-semibold text-accent-strong empty:hidden">{downloaded ? `Descargaste la prueba de la revisión ${r.revision}.` : null}</p>
      <DetectedFields map={r.mapa} open={expanded} />
    </li>
  );
}

interface RevisionListProps extends RevisionActions {
  templates: Templates;
  /** Not while a file waits to be sent: then that is the main action. */
  stressed: boolean;
  /** The revision just uploaded shows its fields right away. */
  expanded: string | null;
  /** The revision whose trial was just downloaded says it next to the button. */
  downloaded: string | null;
}

export function RevisionList({ templates, stressed, expanded, downloaded, ...actions }: RevisionListProps) {
  const pending = templates.revisiones.find((r) => NEXT_STEP[stateOf(r, templates)]); // newest first
  return (
    <ul aria-label="Revisiones" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
      {templates.revisiones.map((r) => (
        <RevisionItem key={r.id} revision={r} state={stateOf(r, templates)} stressed={stressed && r === pending} expanded={expanded === r.id} downloaded={downloaded === r.id} {...actions} />
      ))}
    </ul>
  );
}
