import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { ApiError } from '@/lib/api-error';
import type { Target } from './api';
import { getDelivery, getSubmissionDocument, onExtensionMessage, tellExtension } from './extension';
import { AUTOMATIC_HELP, AUTOMATIC_OPENED, COMPLETE_WARNING, downloadErrorMessage, NO_EXTENSION, TEST_COPY } from './messages';

/**
 * Completes the form through the extension while the submission is open. The page stays the only one talking to the backend;
 * when ADMIN presses «Enviar» in Google, the submission becomes uncertain until ADMIN records the result.
 */
export function AutomaticCompletion({ target, submissionId, disabled, offer, onSent }: {
  target: Target;
  submissionId: string;
  disabled: boolean;
  /** Whether completing can be offered; the listening goes on either way, so a press of «Enviar» is never missed. */
  offer: boolean;
  onSent: () => void;
}) {
  const [available, setAvailable] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [opened, setOpened] = useState<{ testCopy: boolean } | null>(null);
  const testCopy = useRef(false);
  const [confirming, setConfirming] = useState(false);
  const trigger = useRef<HTMLElement | null>(null);
  // The listener lives as long as the section; it always calls the latest callback.
  const sent = useRef(onSent);
  sent.current = onSent;
  // Nothing is handed over once the screen is gone (navigation, another athlete, a session that ended).
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    const stop = onExtensionMessage((incoming) => {
      if (incoming.tipo === 'presente') setAvailable(true);
      if (incoming.tipo === 'abierto' && incoming.envioId === submissionId) {
        setBusy(false);
        if (incoming.ok) setOpened({ testCopy: testCopy.current });
        else {
          setMessage(incoming.mensaje ?? 'La extensión no pudo abrir el formulario.');
          // «Enviar» ya se había pulsado y el aviso no llegó: el resultado queda por confirmar.
          if (incoming.enviado) sent.current();
        }
      }
      if (incoming.tipo === 'envio-iniciado' && incoming.envioId === submissionId) sent.current();
      if (incoming.tipo === 'pedir-documento' && incoming.envioId === submissionId && incoming.documentoId) {
        const request = incoming.pedido;
        getSubmissionDocument(target, submissionId, incoming.documentoId).then(
          (file) => {
            if (mounted.current) tellExtension({ tipo: 'documento', pedido: request, ...file });
          },
          (error) => {
            if (!mounted.current) return;
            const text = downloadErrorMessage(ApiError.from(error));
            setMessage(text);
            tellExtension({ tipo: 'documento', pedido: request, error: text });
          },
        );
      }
    });
    tellExtension({ tipo: 'hola' });
    return stop;
  }, [target.athleteId, target.seasonId, target.procedure, submissionId]);

  async function complete() {
    setConfirming(false);
    setBusy(true);
    setMessage(null);
    try {
      const delivery = await getDelivery(target, submissionId);
      if (!mounted.current) return;
      testCopy.current = delivery.formulario.copiaDePrueba;
      tellExtension({ tipo: 'abrir', entrega: delivery });
    } catch (error) {
      if (!mounted.current) return;
      setBusy(false);
      setMessage(downloadErrorMessage(ApiError.from(error)));
    }
  }

  if (!offer) return null;
  if (!available) return <p className="text-sm text-muted">{NO_EXTENSION}</p>;
  return (
    <div className="space-y-2">
      <p className="text-sm text-muted">{AUTOMATIC_HELP}</p>
      {message ? <Alert tone="error">{message}</Alert> : null}
      {opened?.testCopy ? <Alert tone="error">{TEST_COPY}</Alert> : null}
      {opened ? <p role="status" className="text-sm">{AUTOMATIC_OPENED}</p> : null}
      <Button
        type="button"
        disabled={disabled || busy}
        onClick={(e) => {
          trigger.current = e.currentTarget;
          setConfirming(true);
        }}
      >
        Completar en Google Forms
      </Button>
      {confirming ? (
        <ConfirmDialog
          title="Completar el formulario de la federación"
          busy={busy}
          returnFocus={trigger.current}
          description={<p>{COMPLETE_WARNING}</p>}
          onCancel={() => setConfirming(false)}
        >
          <Button type="button" disabled={busy} onClick={() => void complete()}>
            Abrir y completar
          </Button>
        </ConfirmDialog>
      ) : null}
    </div>
  );
}
