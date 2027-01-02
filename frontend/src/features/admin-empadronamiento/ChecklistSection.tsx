import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Status, type StatusTone } from '@/components/ui/status';
import { useModules } from '@/features/modulos/modules';
import { CHECKLIST_INCIDENCE, CHECKLIST_NOTICES, CHECKLIST_OUTDATED, LICENSE_TYPE_LABELS, REQUIREMENT_LABELS, REQUIREMENT_STATE_LABELS } from './messages';
import { requirementHelp } from './requirement-help';
import type { Checklist, Requirement } from './schemas';

const TONES: Record<string, StatusTone> = { CUMPLIDO: 'ok', NO_APLICA: 'neutral', EN_REVISION: 'info', FALTA: 'error', VENCIDO: 'error', OBSERVADO: 'warning' };
const isDone = (r: Requirement) => r.estado === 'CUMPLIDO' || r.estado === 'NO_APLICA';

function State({ requirement }: { requirement: Requirement }) {
  return <Status tone={TONES[requirement.estado] ?? 'neutral'} className="shrink-0">{REQUIREMENT_STATE_LABELS[requirement.estado] ?? requirement.estado}</Status>;
}

/** The federation checklist: first what is missing, what each thing is waiting for and where it is solved; what is done comes after. */
export function ChecklistSection({ checklist, athleteId, seasonId, linkState }: { checklist: Checklist; athleteId: string; seasonId: string; linkState: unknown }) {
  const pending = checklist.requisitos.filter((r) => !isDone(r));
  const done = checklist.requisitos.filter(isDone);
  const applicable = checklist.requisitos.filter((r) => r.estado !== 'NO_APLICA').length;
  const met = applicable - pending.length;
  const modules = useModules();
  const license = modules.active('empadronamiento');
  const can = { license, payment: license && modules.active('cargaDocumentos') };
  return (
    <section aria-labelledby="checklist-title" className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <div className="space-y-2">
        <h2 id="checklist-title" className="text-lg font-bold">Checklist federativo</h2>
        <div aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-surface-2">
          <div className="h-full rounded-full bg-accent" style={{ width: `${applicable === 0 ? 0 : (met / applicable) * 100}%` }} />
        </div>
        <div className="flex flex-wrap gap-x-3 text-sm">
          <p className="font-semibold">{met} de {applicable} {applicable === 1 ? 'requisito cumplido' : 'requisitos cumplidos'}</p>
          <p className="text-muted">
            {checklist.completo ? 'Todos los requisitos están cumplidos.' : pending.length === 1 ? 'Falta resolver 1 requisito.' : `Faltan resolver ${pending.length} requisitos.`}
          </p>
        </div>
      </div>
      {checklist.desactualizado ? <Alert tone="error">{CHECKLIST_OUTDATED}</Alert> : null}
      {checklist.incidencia ? <Alert tone="error">{CHECKLIST_INCIDENCE}</Alert> : null}
      {pending.length > 0 ? (
        <div className="space-y-2">
          <h3 id="checklist-pending" className="text-sm font-bold">Por resolver</h3>
          <ul aria-labelledby="checklist-pending" className="divide-y divide-line overflow-hidden rounded-xl border border-line">
            {pending.map((requirement) => {
              const { text, link } = requirementHelp(requirement, athleteId, seasonId, can);
              return (
                <li key={requirement.codigo} className="grid grid-cols-[minmax(0,1fr)_auto] items-start gap-x-4 px-4 py-3">
                  <p className="min-w-0 break-words font-semibold">{REQUIREMENT_LABELS[requirement.codigo] ?? 'Otro requisito'}</p>
                  <State requirement={requirement} />
                  {text !== null || link !== null ? (
                    <div className="col-span-2 flex flex-wrap items-center justify-between gap-x-4 text-sm">
                      <p className="min-w-0 break-words py-1 text-muted">{text}</p>
                      {link ? (
                        <Link to={link.to} state={linkState} className="inline-flex min-h-11 items-center font-semibold text-accent-fg underline-offset-4 hover:underline">
                          {link.label}
                        </Link>
                      ) : null}
                    </div>
                  ) : null}
                </li>
              );
            })}
          </ul>
        </div>
      ) : null}
      {done.length > 0 ? (
        <div className="space-y-2">
          <h3 id="checklist-done" className="text-sm font-bold">Cumplidos o que no aplican</h3>
          <ul aria-labelledby="checklist-done" className="grid gap-x-8 text-sm md:grid-cols-2">
            {done.map((requirement) => {
              const license = requirement.codigo === 'LICENCIA_COMPETITIVA' ? LICENSE_TYPE_LABELS[requirement.detalle[0] ?? ''] : undefined;
              return (
                <li key={requirement.codigo} className="flex items-center justify-between gap-3 border-b border-line py-2">
                  <span className="min-w-0 break-words">
                    {REQUIREMENT_LABELS[requirement.codigo] ?? 'Otro requisito'}
                    {license ? <span className="text-muted"> ({license})</span> : null}
                  </span>
                  <State requirement={requirement} />
                </li>
              );
            })}
          </ul>
        </div>
      ) : null}
      {checklist.avisos.length > 0 ? (
        <ul className="space-y-1 text-sm text-muted">
          {checklist.avisos.map((notice) => <li key={notice}>{CHECKLIST_NOTICES[notice] ?? 'Hay un aviso sobre este checklist: consultalo antes de presentar.'}</li>)}
        </ul>
      ) : null}
    </section>
  );
}
