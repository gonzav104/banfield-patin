import type { ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { formatInstant } from '@/features/admin-competencias/datetime';
import type { FieldMap, Revision, Templates } from './api';
import { stateOf, STATES } from './messages';

function Fields({ title, rows }: { title: string; rows: [string, ReactNode][] }) {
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

/** Where the system will write each piece of data. It is read from the labels of the file and nobody edits it by hand. */
function DetectedFields({ map, open }: { map: FieldMap; open: boolean }) {
  const c = map.columnas;
  return (
    <details open={open} className="text-sm">
      <summary className="min-h-11 cursor-pointer content-center font-semibold">Campos detectados</summary>
      <p className="max-w-prose text-muted">Dónde se escribe cada dato. Si algo no coincide con tu Excel, no la actives.</p>
      <div className="mt-3 grid gap-x-8 gap-y-5 md:grid-cols-3">
        <Fields title="Encabezado" rows={[['Fecha de emisión', map.emision], ['Institución', map.institucion], ['Evento y fecha', map.evento], ['Organizador', map.organizador], ['Categoría de la lista', map.categoria]]} />
        <Fields title="Filas" rows={[['Hoja', map.hoja], ['Títulos de la tabla', `Fila ${map.titulos}`], ['Deportistas', `Filas ${map.primeraFila} a ${map.primeraFila + map.capacidad - 1}`], ['Técnico', `Fila ${map.filaTecnico}`], ['Delegado', `Fila ${map.filaDelegado}`]]} />
        <Fields title="Columnas" rows={[['Orden', c.orden], ['Licencia', c.licencia], ['Número', c.numero], ['Función', c.funcion], ['Apellido y nombre', c.nombre], ['Nacimiento', c.nacimiento], ['Documento', c.documento], ['Categoría', c.categoria]]} />
      </div>
      <p className="mt-3 text-muted">Entran {map.capacidad} deportistas. Si hay más, el sistema agrega filas iguales.</p>
    </details>
  );
}

export function Notices({ items }: { items: string[] }) {
  return <ul className="mt-1 list-disc space-y-1 break-words pl-5">{items.map((item) => <li key={item}>{item}</li>)}</ul>;
}

export function RevisionList({ templates, expanded, disabled, onTest, onOriginal, onActivate }: {
  templates: Templates;
  /** The revision just uploaded shows its fields right away. */
  expanded: string | null;
  disabled: boolean;
  onTest: (revision: Revision) => void;
  onOriginal: (revision: Revision) => void;
  onActivate: (revision: Revision, trigger: HTMLElement) => void;
}) {
  return (
    <ul aria-label="Revisiones" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
      {templates.revisiones.map((r) => {
        const state = STATES[stateOf(r, templates)];
        return (
          <li key={r.id} className="space-y-3 p-5">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <h3 className="text-lg font-bold">Revisión {r.revision}</h3>
              <Status tone={state.tone}>{state.label}</Status>
              <p className="w-full text-sm text-muted">Cargada el {formatInstant(r.cargadaEn)} · {Math.max(1, Math.round(r.tamanioBytes / 1024))} KB</p>
            </div>
            {r.avisos.length > 0 ? (
              <div className="text-sm">
                <h4 className="font-bold">Para comprobar en el Excel</h4>
                <Notices items={r.avisos} />
              </div>
            ) : null}
            {r.probada ? null : <p className="text-sm">Para activarla, primero descargá la prueba: es una lista con personas inventadas, para mirar en Excel que todo quede en su lugar.</p>}
            <div className="flex flex-wrap gap-2">
              {r.probada && !r.vigente ? (
                <Button variant="outline" disabled={disabled} aria-label={`Activar la revisión ${r.revision}`} onClick={(event) => onActivate(r, event.currentTarget)}>Activar</Button>
              ) : null}
              <Button variant="outline" disabled={disabled} aria-label={`Descargar la prueba de la revisión ${r.revision}`} onClick={() => onTest(r)}>Descargar la prueba</Button>
              <Button variant="outline" disabled={disabled} aria-label={`Descargar el original de la revisión ${r.revision}`} onClick={() => onOriginal(r)}>Descargar el original</Button>
            </div>
            <DetectedFields map={r.mapa} open={expanded === r.id} />
          </li>
        );
      })}
    </ul>
  );
}
