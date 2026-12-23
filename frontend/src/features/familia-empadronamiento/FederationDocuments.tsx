import { Button } from '@/components/ui/button';
import { REQUIREMENT_LABELS } from '@/features/admin-empadronamiento/messages';
import { expiryText, FEDERATION_DOCUMENT_TYPES, isExpired, type FederationDocumentType } from '@/features/documentos-federativos/federation-documents';
import { AVAILABILITY_UNKNOWN_TEXT, PRIVACY_NOTE, UPLOAD_DISABLED_TEXT } from '@/features/familia/DocumentsSection';
import { DniSlot } from '@/features/familia/DniSlot';
import { ErrorBlock, LoadingBlock } from '@/features/familia/FamilyStates';
import { useAthleteDocuments, useUploadAvailability } from '@/features/familia/hooks';
import type { FamilyIdentity } from '@/features/familia/identity';
import type { AthleteDocument } from '@/features/familia/schemas';
import { useDocumentUpload } from '@/features/familia/use-document-upload';
import { FEDERATION_DOCUMENTS_HELP, FEDERATION_DOCUMENTS_LOADING, FEDERATION_DOCUMENTS_TITLE, WADA_NEEDS_BIRTH_DATE } from './messages';
import type { FamilyRequirement } from './schemas';

export const federationDocumentAnchor = (tipo: FederationDocumentType) => `documento-federativo-${tipo.toLowerCase()}`;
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

/** Owns ONE upload attempt of its type and stays mounted after sending, like the DNI slots. */
function UploadableSlot({ identity, athleteId, maxBytes, waiting, ...slot }: SlotProps & { identity: FamilyIdentity; athleteId: string; maxBytes: number; waiting: boolean }) {
  const { document, tipo } = slot;
  const props = slotProps(slot);
  const outdated = document !== null && (document.estado === 'OBSERVADO' || props.expired);
  const upload = useDocumentUpload({ identity, athleteId, tipo, maxBytes, replaces: outdated ? document.id : null, chained: false });
  const engaged = upload.state.step !== 'idle' || upload.state.notice !== null; // an attempt already started always ends on screen
  return <DniSlot {...props} upload={waiting || outdated || engaged ? upload : null} unavailableText={null} />;
}

/**
 * «Documentos para la federación»: the license form and the WADA certificate, only when the server's checklist of the chosen season asks
 * for them. The upload is the one of the DNI (same preparation, private storage, scan, idempotency and audit).
 */
export function FederationDocuments({ identity, athleteId, requirements, birthDateMissing }: { identity: FamilyIdentity; athleteId: string; requirements: FamilyRequirement[]; birthDateMissing: boolean }) {
  const documents = useAthleteDocuments(identity, athleteId);
  const availability = useUploadAvailability(identity);
  const asked = requirements.filter((r): r is FamilyRequirement & { codigo: FederationDocumentType } => isFederationDocument(r.codigo) && r.estado !== 'NO_APLICA');
  if (asked.length === 0) return null;

  const unknown = (codigo: FederationDocumentType) => birthDateMissing && codigo === 'CERTIFICADO_WADA';
  const maxBytes = availability.data?.habilitada ? availability.data.maxBytes : null;
  const unavailableText = availability.isError ? AVAILABILITY_UNKNOWN_TEXT : availability.data && !maxBytes ? UPLOAD_DISABLED_TEXT : null;
  const canUpload = maxBytes !== null && asked.some((r) => WAITS_FOR_FAMILY.has(r.estado) && !unknown(r.codigo));

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <h3 className="font-bold">{FEDERATION_DOCUMENTS_TITLE}</h3>
        {canUpload ? <p className="text-sm leading-relaxed text-muted">{FEDERATION_DOCUMENTS_HELP} {PRIVACY_NOTE}</p> : null}
      </div>
      {documents.isPending ? <LoadingBlock label={FEDERATION_DOCUMENTS_LOADING} /> : null}
      {documents.isError ? <ErrorBlock error={documents.error} onRetry={() => void documents.refetch()} /> : null}
      {documents.data ? (
        <div className="space-y-4">
          {asked.map((requirement) => {
            const { codigo: tipo, estado } = requirement;
            const document = documentFor(requirement, documents.data);
            if (unknown(tipo) && document === null) return <DniSlot key={tipo} {...slotProps({ tipo, document })} upload={null} unavailableText={WADA_NEEDS_BIRTH_DATE} />;
            if (maxBytes) return <UploadableSlot key={tipo} identity={identity} athleteId={athleteId} tipo={tipo} document={document} maxBytes={maxBytes} waiting={WAITS_FOR_FAMILY.has(estado)} />;
            return <DniSlot key={tipo} {...slotProps({ tipo, document })} upload={null} unavailableText={unavailableText} />;
          })}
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
