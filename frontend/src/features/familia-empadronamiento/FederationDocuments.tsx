import { useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { REQUIREMENT_LABELS } from '@/features/admin-empadronamiento/messages';
import { expiryText, FEDERATION_DOCUMENT_TYPES, isExpired, type FederationDocumentType } from '@/features/documentos-federativos/federation-documents';
import { AVAILABILITY_UNKNOWN_TEXT, PRIVACY_NOTE, UPLOAD_DISABLED_TEXT } from '@/features/familia/DocumentsSection';
import { goTo } from '@/features/documentos-checklist/DocumentChecklistView';
import { DniSlot } from '@/features/familia/DniSlot';
import { ErrorBlock, LoadingBlock } from '@/features/familia/FamilyStates';
import { useAthleteDocuments, useUploadAvailability } from '@/features/familia/hooks';
import type { FamilyIdentity } from '@/features/familia/identity';
import type { AthleteDocument } from '@/features/familia/schemas';
import { useDocumentUpload } from '@/features/familia/use-document-upload';
import { ENROLLMENT_SEASON_VIEW, FEDERATION_DOCUMENTS_HELP, FEDERATION_DOCUMENTS_LOADING, FEDERATION_DOCUMENTS_TITLE, WADA_NEEDS_BIRTH_DATE } from './messages';
import type { FamilyRequirement } from './schemas';

const federationDocumentAnchor = (tipo: FederationDocumentType) => `documento-federativo-${tipo.toLowerCase()}`;
export const isFederationDocument = (codigo: string): codigo is FederationDocumentType => (FEDERATION_DOCUMENT_TYPES as readonly string[]).includes(codigo);

/** The requirement waits for the family: the server's checklist decides it, for this athlete and this season. */
const WAITS_FOR_FAMILY = new Set(['FALTA', 'OBSERVADO', 'VENCIDO']);
const ARTICLES = { SOLICITUD_LICENCIA: 'la', CERTIFICADO_WADA: 'el' } as const;

/**
 * Which upload to show. These types have no replacement chain, so an athlete can have several: the one that meets the requirement (or is
 * being reviewed) when there is one, as the server's checklist counts it, and otherwise the last one sent.
 */
function documentFor(requirement: FamilyRequirement, documents: readonly AthleteDocument[]): AthleteDocument | null {
  const newestFirst = documents.filter((d) => d.tipo === requirement.codigo).sort((a, b) => Date.parse(b.creadoEn) - Date.parse(a.creadoEn));
  const counts = (d: AthleteDocument) =>
    requirement.estado === 'CUMPLIDO' ? d.estado === 'APROBADO' && !isExpired(d) : requirement.estado === 'EN_REVISION' && d.estado === 'CARGADO';
  return newestFirst.find(counts) ?? newestFirst[0] ?? null;
}

interface SlotProps {
  tipo: FederationDocumentType;
  document: AthleteDocument | null;
}

const slotProps = ({ tipo, document }: SlotProps) => ({
  title: REQUIREMENT_LABELS[tipo] ?? tipo,
  article: ARTICLES[tipo],
  document,
  expired: document !== null && isExpired(document),
  expiry: document ? expiryText(document) : null,
  headingLevel: 'h4' as const,
  anchorId: federationDocumentAnchor(tipo),
});

/** Told whenever a slot starts or ends having an upload that is in flight or whose result is unknown. */
export type UnfinishedUploads = (tipo: FederationDocumentType, active: boolean) => void;

/**
 * Owns ONE upload attempt of its type and stays mounted after sending, like the DNI slots. The server's checklist alone decides whether a
 * file is asked for (`waiting`); with no known limit yet, or uploads off, only the state is shown.
 */
function Slot({ identity, athleteId, maxBytes, waiting, unavailableText, onUnfinished, ...slot }: SlotProps & {
  identity: FamilyIdentity; athleteId: string; maxBytes: number | null; waiting: boolean; unavailableText: string | null; onUnfinished: UnfinishedUploads;
}) {
  const { document, tipo } = slot;
  const props = slotProps(slot);
  const outdated = document !== null && (document.estado === 'OBSERVADO' || props.expired);
  const upload = useDocumentUpload({ identity, athleteId, tipo, maxBytes: maxBytes ?? 0, replaces: outdated ? document.id : null, chained: false });
  const { step } = upload.state;
  const engaged = step !== 'idle' || upload.state.notice !== null; // an attempt already started always ends on screen
  const unfinished = step === 'sending' || step === 'failed';
  useEffect(() => {
    onUnfinished(tipo, unfinished);
    return () => onUnfinished(tipo, false);
  }, [onUnfinished, tipo, unfinished]);
  return <DniSlot {...props} upload={engaged || (waiting && maxBytes !== null) ? upload : null} unavailableText={unavailableText} insideView={ENROLLMENT_SEASON_VIEW} />;
}

const BLOCK_ID = 'documentos-federativos';

/** To the document itself, or to the block while its documents are still loading. */
export function goToFederationDocument(tipo: FederationDocumentType) {
  const anchor = federationDocumentAnchor(tipo);
  goTo(globalThis.document.getElementById(anchor) ? anchor : BLOCK_ID);
}

/**
 * «Documentos para la federación»: the license form and the WADA certificate, only when the server's checklist of the chosen season asks
 * for them. The upload is the one of the DNI (same preparation, private storage, scan, idempotency and audit).
 */
export function FederationDocuments({ identity, athleteId, requirements, birthDateMissing, onUnfinished }: {
  identity: FamilyIdentity; athleteId: string; requirements: FamilyRequirement[]; birthDateMissing: boolean; onUnfinished: UnfinishedUploads;
}) {
  const documents = useAthleteDocuments(identity, athleteId);
  const availability = useUploadAvailability(identity);
  const asked = requirements.filter((r): r is FamilyRequirement & { codigo: FederationDocumentType } => isFederationDocument(r.codigo) && r.estado !== 'NO_APLICA');
  if (asked.length === 0) return null;

  const unknown = (codigo: FederationDocumentType) => birthDateMissing && codigo === 'CERTIFICADO_WADA';
  const waits = (r: { codigo: FederationDocumentType; estado: string }) => WAITS_FOR_FAMILY.has(r.estado) && !unknown(r.codigo);
  const maxBytes = availability.data?.habilitada ? availability.data.maxBytes : null;
  const unavailableText = availability.isError ? AVAILABILITY_UNKNOWN_TEXT : availability.data && !maxBytes ? UPLOAD_DISABLED_TEXT : null;

  return (
    <div id={BLOCK_ID} tabIndex={-1} className="scroll-mt-20 space-y-4 outline-none">
      <div className="space-y-2">
        <h3 className="font-bold">{FEDERATION_DOCUMENTS_TITLE}</h3>
        {maxBytes !== null && asked.some(waits) ? <p className="text-sm leading-relaxed text-muted">{FEDERATION_DOCUMENTS_HELP} {PRIVACY_NOTE}</p> : null}
      </div>
      {documents.isPending ? <LoadingBlock label={FEDERATION_DOCUMENTS_LOADING} /> : null}
      {documents.isError ? <ErrorBlock error={documents.error} onRetry={() => void documents.refetch()} /> : null}
      {documents.data ? (
        <div className="space-y-4">
          {asked.map((requirement) => (
            <Slot
              key={requirement.codigo}
              identity={identity}
              athleteId={athleteId}
              tipo={requirement.codigo}
              document={documentFor(requirement, documents.data)}
              maxBytes={maxBytes}
              waiting={waits(requirement)}
              unavailableText={unknown(requirement.codigo) ? WADA_NEEDS_BIRTH_DATE : unavailableText}
              onUnfinished={onUnfinished}
            />
          ))}
          {availability.isError ? (
            <Button variant="outline" onClick={() => void availability.refetch()}>
              Volver a comprobar
            </Button>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
