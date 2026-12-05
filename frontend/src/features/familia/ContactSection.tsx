import { useEffect, useRef, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { ApiError } from '@/lib/api-error';
import type { AthleteContactInput } from './api';
import { CONTACT_DISABLED, CONTACT_FIELD_INVALID, CONTACT_SAVED, CONTACT_THROUGH_CLUB, contactFailure } from './contact-messages';
import { ErrorBlock, LoadingBlock } from './FamilyStates';
import { useAthleteContact, useUpdateAthleteContact } from './hooks';
import type { FamilyIdentity } from './identity';
import type { AthleteContact } from './schemas';
import { Row } from './SeasonCard';

// The limits mirror ContactoActualizacion in the backend, which is the authority.
const FIELDS = [
  { name: 'domicilio', term: 'Domicilio', maxLength: 180 },
  { name: 'otrosDatosDomicilio', term: 'Piso, departamento u otros datos', maxLength: 250 },
  { name: 'localidad', term: 'Localidad', maxLength: 100 },
  { name: 'partido', term: 'Partido', maxLength: 100 },
  { name: 'codigoPostal', term: 'Código postal', maxLength: 15 },
  { name: 'telefonoContacto', term: 'Teléfono', maxLength: 40 },
] as const;
type FieldName = (typeof FIELDS)[number]['name'];
type Values = Record<FieldName, string>;
type Notice = { tone: 'success' | 'error'; text: string };

const field = (maxLength: number) =>
  z.string().trim().max(maxLength, `Ingresá como máximo ${maxLength} caracteres.`).regex(/^\P{Cc}*$/u, CONTACT_FIELD_INVALID);
const formSchema = z.object(Object.fromEntries(FIELDS.map((f) => [f.name, field(f.maxLength)])) as Record<FieldName, ReturnType<typeof field>>);

const valuesOf = (contact: AthleteContact) => Object.fromEntries(FIELDS.map((f) => [f.name, contact[f.name] ?? ''])) as Values;
function toInput(values: Values): AthleteContactInput {
  const input: AthleteContactInput = {};
  for (const { name } of FIELDS) {
    const value = values[name].trim();
    if (value !== '') input[name] = value;
  }
  return input;
}

function ContactForm({ identity, athleteId, contact, onDone }: { identity: FamilyIdentity; athleteId: string; contact: AthleteContact; onDone: (notice: Notice | null, close: boolean) => void }) {
  const update = useUpdateAthleteContact(identity, athleteId);
  // The values and the revision are those on screen when the edit started: a later refresh never changes them underneath the person.
  const [start] = useState(() => ({ values: valuesOf(contact), version: contact.version }));
  const { register, handleSubmit, setFocus, control, formState } = useForm<Values>({ resolver: zodResolver(formSchema), defaultValues: start.values });
  const values = useWatch({ control });
  const sending = useRef(false);
  const unchanged = FIELDS.every((f) => (values[f.name] ?? '').trim() === start.values[f.name]);

  useEffect(() => setFocus('domicilio'), [setFocus]);

  function save(valid: Values) {
    if (sending.current || unchanged) return;
    sending.current = true;
    onDone(null, false);
    update.mutate(
      { data: toInput(valid), version: start.version },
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
        <Button type="button" variant="ghost" disabled={update.isPending} onClick={() => onDone(null, true)}>Cancelar</Button>
      </div>
    </form>
  );
}

function ContactDetails({ identity, athleteId, onFocusTitle }: { identity: FamilyIdentity; athleteId: string; onFocusTitle: () => void }) {
  const query = useAthleteContact(identity, athleteId);
  const [editing, setEditing] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
  // A failed refresh (for example the 404 after the link was revoked) must not leave the previous data on screen.
  const contact = query.isError ? undefined : query.data;
  const canEdit = !!contact && contact.habilitado && contact.editable;

  return (
    <>
      {notice ? <Alert tone={notice.tone}>{notice.text}</Alert> : null}
      {query.isPending ? <LoadingBlock label="Cargando datos de contacto" /> : null}
      {query.isError ? <ErrorBlock error={query.error} onRetry={() => void query.refetch()} /> : null}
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
            <p className="text-sm text-muted">{contact.habilitado ? CONTACT_THROUGH_CLUB : CONTACT_DISABLED}</p>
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
    <section aria-labelledby="contact-title" className="space-y-4 rounded-2xl border border-line bg-white p-5">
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
