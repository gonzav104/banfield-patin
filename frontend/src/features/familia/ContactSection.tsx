import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useEffect, useRef, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { PedirCorreccion } from '@/features/correcciones-familia/PedirCorreccion';
import { ApiError, readLost } from '@/lib/api-error';
import { contactFormSchema, CONTACT_FIELDS as FIELDS, contactValuesOf, toContactInput, type ContactValues as Values } from './contact-form';
import { CONTACT_DISABLED, CONTACT_SAVED, CONTACT_THROUGH_CLUB, contactFailure } from './contact-messages';
import { ErrorBlock, LoadingBlock } from './FamilyStates';
import { useAthleteContact, useUpdateAthleteContact } from './hooks';
import type { FamilyIdentity } from './identity';
import type { AthleteContact } from './schemas';
import { Row } from './SeasonCard';

type Notice = { tone: 'success' | 'error'; text: string };

function ContactForm({ identity, athleteId, contact, onDone }: { identity: FamilyIdentity; athleteId: string; contact: AthleteContact; onDone: (notice: Notice | null, close: boolean) => void }) {
  const update = useUpdateAthleteContact(identity, athleteId);
  // The values and the revision are those on screen when the edit started: a later refresh never changes them underneath the person.
  const [start] = useState(() => ({ values: contactValuesOf(contact), version: contact.version }));
  const { register, handleSubmit, setFocus, control, formState } = useForm<Values>({ resolver: zodResolver(contactFormSchema), defaultValues: start.values });
  const values = useWatch({ control });
  const sending = useRef(false);
  const unchanged = FIELDS.every((f) => (values[f.name] ?? '').trim() === start.values[f.name]);

  const guard = useUnsavedChangesGuard(!unchanged);

  useEffect(() => setFocus('domicilio'), [setFocus]);

  function save(valid: Values) {
    if (sending.current || unchanged) return;
    sending.current = true;
    onDone(null, false);
    update.mutate(
      { data: toContactInput(valid), version: start.version },
      {
        onSuccess: () => onDone({ tone: 'success', text: CONTACT_SAVED }, true),
        onError: (failure) => {
          const { text, close } = contactFailure(ApiError.from(failure));
          onDone({ tone: 'error', text }, close);
        },
        onSettled: () => {
          sending.current = false;
        },
      },
    );
  }

  return (
    <form onSubmit={(event) => void handleSubmit(save)(event)} noValidate aria-labelledby="contact-title" className="space-y-5">
      {guard.panel}
      <div className="grid gap-5 sm:grid-cols-2">
        {FIELDS.map((f) => (
          <Field
            key={f.name}
            label={`${f.term} (opcional)`}
            type={f.name === 'telefonoContacto' ? 'tel' : 'text'}
            maxLength={f.maxLength}
            autoComplete="off"
            error={formState.errors[f.name]?.message}
            {...register(f.name)}
          />
        ))}
      </div>
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={update.isPending || unchanged}>Guardar cambios</Button>
        <Button type="button" variant="ghost" disabled={update.isPending} onClick={() => guard.ask(() => onDone(null, true))}>Cancelar</Button>
      </div>
    </form>
  );
}

function ContactDetails({ identity, athleteId, onFocusTitle }: { identity: FamilyIdentity; athleteId: string; onFocusTitle: () => void }) {
  const query = useAthleteContact(identity, athleteId);
  const [editing, setEditing] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
  // A failed refresh (for example the 404 after the link was revoked) must not leave the previous data on screen.
  const contact = readLost(query) ? undefined : query.data;
  const canEdit = !!contact && contact.habilitado && contact.editable;

  return (
    <>
      {notice ? <Alert tone={notice.tone}>{notice.text}</Alert> : null}
      {query.isPending ? <LoadingBlock label="Cargando datos de contacto" /> : null}
      {readLost(query) ? <ErrorBlock error={query.error} onRetry={() => void query.refetch()} /> : null}
      {contact && editing ? (
        <ContactForm
          identity={identity}
          athleteId={athleteId}
          contact={contact}
          onDone={(next, close) => {
            setNotice(next);
            if (close) {
              setEditing(false);
              onFocusTitle();
            }
          }}
        />
      ) : null}
      {contact && !editing ? (
        <>
          <dl>
            {FIELDS.map((f) => (
              <Row key={f.name} term={f.term}>
                <span className="break-words">{contact[f.name] ?? 'No informado'}</span>
              </Row>
            ))}
          </dl>
          {canEdit ? (
            <Button type="button" variant="ghost" onClick={() => { setNotice(null); setEditing(true); }}>
              Editar datos de contacto
            </Button>
          ) : (
            <>
              <p className="text-sm text-muted">{contact.habilitado ? CONTACT_THROUGH_CLUB : CONTACT_DISABLED}</p>
              {/* Offered whenever the direct edit is not possible, so its presence never tells whether the athlete is shared. */}
              <PedirCorreccion athleteId={athleteId} kind="contacto" label="Pedir una corrección de contacto" />
            </>
          )}
        </>
      ) : null}
    </>
  );
}

/**
 * "Datos de contacto" (contact and address) in the athlete sheet (U21-BIS C5-1). The sheet stays minimal: these data are
 * neither requested nor shown until the family asks for them. The family edits them directly only when the server says it can; otherwise
 * the text is neutral and never says why. Nothing is kept as a draft outside this screen.
 */
export function ContactSection({ identity, athleteId }: { identity: FamilyIdentity; athleteId: string }) {
  const [open, setOpen] = useState(false);
  const heading = useRef<HTMLHeadingElement>(null);
  const focusTitle = () => heading.current?.focus();
  return (
    <section aria-labelledby="contact-title" data-feedback-scope className="space-y-4 rounded-2xl border border-line bg-surface p-5">
      <h2 id="contact-title" ref={heading} tabIndex={-1} className="text-lg font-bold outline-none">
        Datos de contacto
      </h2>
      {open ? (
        <ContactDetails identity={identity} athleteId={athleteId} onFocusTitle={focusTitle} />
      ) : (
        <Button type="button" variant="ghost" onClick={() => { setOpen(true); focusTitle(); }}>
          Ver datos de contacto
        </Button>
      )}
    </section>
  );
}
