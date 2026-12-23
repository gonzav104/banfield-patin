import { useEffect, useRef } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { cn } from '@/lib/utils';
import { StatusBadge, type BadgeTone } from '@/features/familia/StatusBadge';
import type { DocumentStatus } from '@/features/familia/schemas';
import { expiryText, isExpired, successorOf } from '@/features/documentos-federativos/federation-documents';
import { DOCUMENT_LOADING, DOCUMENTS_EMPTY, DOCUMENTS_LOADING, DOCUMENTS_NOTE, DOCUMENTS_TITLE, documentTypeLabel, PDF_READY, TUTOR_DOCUMENTS_EMPTY } from './messages';
import type { DocumentReviewAction } from './api';
import { canReview } from './use-document-review';
import type { AdminDocument } from './schemas';
import type { DocumentViewerState } from './use-document-viewer';

const STATUS: Record<DocumentStatus, { label: string; tone: BadgeTone }> = {
  PENDIENTE: { label: 'Pendiente', tone: 'neutral' },
  CARGADO: { label: 'En revisión', tone: 'info' },
  APROBADO: { label: 'Aprobado', tone: 'positive' },
  OBSERVADO: { label: 'Observado', tone: 'warning' },
  VENCIDO: { label: 'Vencido', tone: 'error' },
};

/** Approve first: the usual outcome of a review. */
export const REVIEW_ACTIONS: readonly DocumentReviewAction[] = ['APROBADO', 'OBSERVADO'];

const dateFormat = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeZone: 'America/Argentina/Buenos_Aires' });
/** The upload date in the school's time zone (null when the server sent something that is not a date). */
export function uploadDate(iso: string): string | null {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? null : dateFormat.format(date);
}

const timeFormat = new Intl.DateTimeFormat('es-AR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZone: 'America/Argentina/Buenos_Aires' });
/** Date and time: two uploads of the same type can be of the same day. */
function uploadMoment(iso: string): string {
  const day = uploadDate(iso);
  return day ? `cargado el ${day}, ${timeFormat.format(new Date(iso))}` : 'sin fecha de carga';
}

/** What is left to do about an observed or expired document, given the other uploads of its type. */
const NEXT_STEP = { covered: 'Hay otro vigente y aprobado.', newer: 'La familia ya cargó uno más nuevo.' } as const;

function DocumentRow({ document, successor, repeated, busy, onOpen, rowRef, reviewDisabled, onReview, owner }: {
  document: AdminDocument; successor: ReturnType<typeof successorOf>; /** Another row has the same type: the buttons need the date to be told apart. */ repeated: boolean; busy: boolean; onOpen: () => void; rowRef: (node: HTMLLIElement | null) => void;
  reviewDisabled: boolean; onReview: (action: DocumentReviewAction) => void; owner: 'deportista' | 'tutor';
}) {
  const label = documentTypeLabel(document.tipo);
  const expired = isExpired(document);
  const status = STATUS[expired ? 'VENCIDO' : document.estado];
  const expiry = expiryText(document);
  const date = uploadDate(document.creadoEn);
  const name = repeated ? `${label}, ${uploadMoment(document.creadoEn)}` : label;
  const reason = document.estado === 'OBSERVADO' ? document.motivoObservacion?.trim() : null;
  return (
    <li ref={rowRef} data-review-scope className="space-y-2 rounded-xl border border-line p-4">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="min-w-0 break-words text-sm font-bold">{label}</h3>
        <StatusBadge tone={status.tone} srLabel="Estado: ">
          {status.label}
        </StatusBadge>
      </div>
      <p className="text-sm text-muted">Fecha de carga: {date ?? 'No informada'}</p>
      {expiry ? <p className="text-sm">{expiry}</p> : null}
      {reason ? <p className="break-words text-sm">Motivo de la observación: {reason}</p> : null}
      {document.estado === 'OBSERVADO' || expired ? (
        <p className="text-sm text-muted">{successor ? NEXT_STEP[successor] : 'Falta que la familia cargue un archivo nuevo.'}</p>
      ) : null}
      <div className="flex flex-wrap gap-2">
        <Button variant="outline" disabled={busy} onClick={onOpen} aria-label={`Abrir documento: ${name}`}>
          Abrir documento
        </Button>
        {canReview(document, 'APROBADO', owner) ? (
          <Button disabled={reviewDisabled} onClick={() => onReview('APROBADO')} aria-label={`Aprobar documento: ${name}`}>Aprobar</Button>
        ) : null}
        {canReview(document, 'OBSERVADO', owner) ? (
          <Button variant="outline" disabled={reviewDisabled} onClick={() => onReview('OBSERVADO')} aria-label={`Observar documento: ${name}`}>Observar</Button>
        ) : null}
      </div>
    </li>
  );
}

/** The open document, with the decisions its current state allows next to it: the reviewer never has to scroll away from what they are reading. */
export function DocumentPreview({ state, onClose, onDownload, decisions = [], decisionsDisabled = false, onReview }: {
  state: Exclude<DocumentViewerState, { status: 'idle' | 'loading' }>; onClose: () => void; onDownload: () => void;
  decisions?: readonly DocumentReviewAction[]; decisionsDisabled?: boolean; onReview?: (action: DocumentReviewAction) => void;
}) {
  const label = documentTypeLabel(state.document.tipo);
  const region = useRef<HTMLDivElement>(null);
  // Focus follows what was just opened (or what failed), so a keyboard or screen-reader user lands on it.
  useEffect(() => region.current?.focus(), [state]);
  return (
    <div ref={region} tabIndex={-1} role="region" data-review-scope aria-label={`Documento abierto: ${label}`} className="space-y-3 rounded-xl border border-line p-4 outline-none focus-visible:ring-2 focus-visible:ring-accent">
      <h3 className="break-words text-sm font-bold">Documento abierto: {label}</h3>
      {state.status === 'error' ? <Alert tone="error">{state.message}</Alert> : null}
      {state.status === 'image' ? <img src={state.url} alt={`Documento: ${label}`} className="max-h-[70vh] w-full rounded-lg border border-line object-contain" /> : null}
      {state.status === 'pdf' ? (
        <div className="space-y-2">
          <p className="text-sm">{PDF_READY}</p>
          <Button onClick={onDownload}>Descargar PDF</Button>
        </div>
      ) : null}
      <div className="flex flex-wrap gap-2">
        {state.status !== 'error' && onReview && decisions.includes('APROBADO') ? (
          <Button disabled={decisionsDisabled} onClick={() => onReview('APROBADO')} aria-label={`Aprobar el documento abierto: ${label}`}>Aprobar</Button>
        ) : null}
        {state.status !== 'error' && onReview && decisions.includes('OBSERVADO') ? (
          <Button variant="outline" disabled={decisionsDisabled} onClick={() => onReview('OBSERVADO')} aria-label={`Observar el documento abierto: ${label}`}>Observar</Button>
        ) : null}
        <Button variant="outline" onClick={onClose}>
          Cerrar
        </Button>
      </div>
    </div>
  );
}

/** The anchor the partial checklist points to in the athlete ficha: where the documents (and their review) already are. */
export const ADMIN_DOCUMENTS_SECTION_ID = 'documentos-admin-deportista';

export interface AthleteDocumentsViewProps {
  documents: AdminDocument[] | undefined;
  loading: boolean;
  listError: string | null;
  onRetryList: () => void;
  reviewDisabled: boolean;
  reviewFeedback: { tone: 'success' | 'error'; message: string } | null;
  onReview: (document: AdminDocument, action: DocumentReviewAction) => void;
  viewer: DocumentViewerState;
  onOpen: (document: AdminDocument) => void;
  onClose: () => void;
  onDownload: () => void;
  /** Whose documents these are: only the text of the empty list changes (U19). */
  owner?: 'deportista' | 'tutor';
}

/** Presentational: the list of current documents with one «Abrir documento» per row, and the single open document. */
export function AthleteDocumentsView({ documents, loading, listError, onRetryList, viewer, onOpen, onClose, onDownload,
  reviewDisabled, reviewFeedback, onReview, owner = 'deportista' }: AthleteDocumentsViewProps) {
  const rows = useRef(new Map<string, HTMLLIElement>());
  const lastOpened = useRef<string | null>(null);
  const busy = viewer.status === 'loading';
  // The row as the list has it NOW, not as it was when the file was opened: its version and state decide what can be done.
  const opened = viewer.status === 'idle' ? undefined : documents?.find((d) => d.id === viewer.document.id);

  useEffect(() => {
    if (viewer.status !== 'idle') {
      lastOpened.current = viewer.document.id;
    } else if (lastOpened.current) {
      rows.current.get(lastOpened.current)?.querySelector('button')?.focus(); // back to the button that opened the closed document
      lastOpened.current = null;
    }
  }, [viewer]);

  return (
    <section id={owner === 'deportista' ? ADMIN_DOCUMENTS_SECTION_ID : undefined} tabIndex={owner === 'deportista' ? -1 : undefined} aria-label={DOCUMENTS_TITLE} className={cn('space-y-3 rounded-2xl border border-line bg-surface p-5', owner === 'deportista' && 'outline-none')}>
      <h2 className="text-base font-bold">{DOCUMENTS_TITLE}</h2>
      <p className="text-sm text-muted">{DOCUMENTS_NOTE}</p>
      {reviewFeedback ? (
        <Alert tone={reviewFeedback.tone} role={reviewFeedback.tone === 'success' ? 'status' : 'alert'}>{reviewFeedback.message}</Alert>
      ) : null}
      {loading ? (
        <p role="status" className="text-sm text-muted">
          {DOCUMENTS_LOADING}
        </p>
      ) : null}
      {listError ? (
        <div className="space-y-3">
          <Alert tone="error">{listError}</Alert>
          <Button variant="outline" onClick={onRetryList}>
            Reintentar
          </Button>
        </div>
      ) : null}
      {documents && documents.length === 0 ? <p className="text-sm">{owner === 'tutor' ? TUTOR_DOCUMENTS_EMPTY : DOCUMENTS_EMPTY}</p> : null}
      {documents && documents.length > 0 ? (
        <ul className="space-y-3">
          {documents.map((document) => (
            <DocumentRow
              key={document.id}
              document={document}
              successor={successorOf(document, documents)}
              repeated={documents.some((other) => other.id !== document.id && other.tipo === document.tipo)}
              busy={busy}
              reviewDisabled={reviewDisabled}
              owner={owner}
              onReview={(action) => onReview(document, action)}
              onOpen={() => onOpen(document)}
              rowRef={(node) => {
                if (node) rows.current.set(document.id, node);
                else rows.current.delete(document.id);
              }}
            />
          ))}
        </ul>
      ) : null}
      {viewer.status === 'loading' ? (
        <p role="status" className="text-sm text-muted">
          {DOCUMENT_LOADING}
        </p>
      ) : null}
      {viewer.status !== 'idle' && viewer.status !== 'loading' ? (
        <DocumentPreview state={viewer} onClose={onClose} onDownload={onDownload} decisionsDisabled={reviewDisabled}
          decisions={opened ? REVIEW_ACTIONS.filter((action) => canReview(opened, action, owner)) : []} onReview={(action) => opened && onReview(opened, action)} />
      ) : null}
    </section>
  );
}
