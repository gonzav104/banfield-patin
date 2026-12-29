import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';
import { fetchAthleteContact } from './api';
import { CONTACT_DISABLED, CONTACT_FIELD_INVALID, CONTACT_SAVED, CONTACT_STALE, CONTACT_THROUGH_CLUB, CONTACT_UNCERTAIN } from './contact-messages';
import { athleteContactSchema } from './schemas';

// MOCK backend (src/test/fakeBackend.ts mirrors GET/PUT /api/familia/deportistas/{id}/contacto).
// Real-backend evidence lives in e2e/contacto-deportista.real.spec.ts and in ContactoDeportistaHttpDbTest.
let backend: FakeBackend;
const url = (id: string) => `/familia/deportistas/${id}/contacto`;
const writes = () => backend.requests.filter((r) => r.method === 'put' && r.url.endsWith('/contacto'));

function own() {
  const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad: 9, activo: true, vigente: null });
  backend.linkAthlete('familia-1', athlete.id);
  backend.setAthleteContact(athlete.id, { domicilio: 'Calle Uno 1', localidad: 'Lanus' });
  return athlete;
}

async function open(id: string) {
  renderApp(`/familia/deportistas/${id}`);
  const region = await screen.findByRole('region', { name: 'Datos de contacto' });
  await userEvent.setup().click(within(region).getByRole('button', { name: 'Ver datos de contacto' }));
  await within(region).findByText('Calle Uno 1');
  return region;
}

beforeEach(() => {
  backend = createBackend();
  backend.signIn(family.email);
});

describe('contact and address of an own athlete', () => {
  it('keeps only the declared fields and refuses an id that is not a UUID', async () => {
    const parsed = athleteContactSchema.parse({
      habilitado: true, editable: true, domicilio: null, otrosDatosDomicilio: null, localidad: null, partido: null,
      codigoPostal: null, telefonoContacto: null, version: '0', emailFederativo: 'x@example.invalid', dni: '1',
    });
    expect(Object.keys(parsed)).not.toContain('emailFederativo');
    expect(Object.keys(parsed)).not.toContain('dni');
    await expect(fetchAthleteContact('../../admin')).rejects.toMatchObject({ status: 400 });
  });

  it('requests and shows nothing until the family asks for it', async () => {
    const athlete = own();
    renderApp(`/familia/deportistas/${athlete.id}`);
    await screen.findByRole('region', { name: 'Datos de contacto' });
    await screen.findByRole('heading', { level: 3, name: 'DNI – frente' });

    expect(backend.requests.filter((r) => r.url.endsWith('/contacto'))).toEqual([]);
    expect(screen.queryByText('Calle Uno 1')).toBeNull();
  });

  it('edits and saves the six fields with the revision it was shown', async () => {
    const athlete = own();
    const region = await open(athlete.id);
    const user = userEvent.setup();

    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    const save = within(region).getByRole('button', { name: 'Guardar cambios' });
    expect(save).toBeDisabled();
    expect(within(region).getByLabelText('Domicilio (opcional)')).toHaveFocus();
    expect(within(region).queryByLabelText(/correo/i)).toBeNull();
    await user.clear(within(region).getByLabelText('Localidad (opcional)'));
    await user.type(within(region).getByLabelText('Teléfono (opcional)'), '11 5555-0000');
    await user.click(save);

    expect(await within(region).findByText(CONTACT_SAVED)).toBeInTheDocument();
    expect(await within(region).findByText('11 5555-0000')).toBeInTheDocument();
    expect(writes()).toHaveLength(1);
    expect(writes()[0]!.body).toEqual({ domicilio: 'Calle Uno 1', telefonoContacto: '11 5555-0000', versionEsperada: '0' });
    expect(window.localStorage.length + window.sessionStorage.length).toBe(0);
  });

  it('offers no edit for a shared athlete or with the flag off, with a neutral text', async () => {
    const athlete = own();
    backend.addPortalFamily('familia-2', 'Familia Ajena');
    backend.linkAthlete('familia-2', athlete.id);
    const region = await open(athlete.id);

    expect(within(region).getByText(CONTACT_THROUGH_CLUB)).toBeInTheDocument();
    expect(within(region).queryByRole('button', { name: 'Editar datos de contacto' })).toBeNull();
    expect(region.textContent).not.toMatch(/otra familia|comparti|Ajena/i);
  });

  it('says it is not available while the flag is off', async () => {
    backend.contactEnabled = false;
    const region = await open(own().id);

    expect(within(region).getByText(CONTACT_DISABLED)).toBeInTheDocument();
    expect(within(region).queryByRole('button', { name: 'Editar datos de contacto' })).toBeNull();
  });

  it('reloads and tells the person when the data changed meanwhile', async () => {
    const athlete = own();
    const region = await open(athlete.id);
    const user = userEvent.setup();
    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    await user.type(within(region).getByLabelText('Partido (opcional)'), 'Mio');
    backend.setAthleteContact(athlete.id, { domicilio: 'Calle Dos 2' });
    await user.click(within(region).getByRole('button', { name: 'Guardar cambios' }));

    expect(await within(region).findByText(CONTACT_STALE)).toBeInTheDocument();
    expect(await within(region).findByText('Calle Dos 2')).toBeInTheDocument();
    expect(within(region).queryByRole('button', { name: 'Guardar cambios' })).toBeNull();
  });

  it('stops offering the edit when another link appears before saving', async () => {
    const athlete = own();
    const region = await open(athlete.id);
    const user = userEvent.setup();
    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    await user.type(within(region).getByLabelText('Partido (opcional)'), 'Mio');
    backend.addPortalFamily('familia-2', 'Familia Ajena');
    backend.linkAthlete('familia-2', athlete.id);
    await user.click(within(region).getByRole('button', { name: 'Guardar cambios' }));

    expect((await within(region).findAllByText(CONTACT_THROUGH_CLUB)).length).toBeGreaterThan(0);
    await waitFor(() => expect(within(region).queryByRole('button', { name: 'Editar datos de contacto' })).toBeNull());
  });

  it('never repeats a write whose outcome is unknown: it reloads instead', async () => {
    const athlete = own();
    const region = await open(athlete.id);
    const user = userEvent.setup();
    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    await user.type(within(region).getByLabelText('Partido (opcional)'), 'Avellaneda');
    backend.override('put', url(athlete.id), 'lost');
    await user.click(within(region).getByRole('button', { name: 'Guardar cambios' }));

    expect(await within(region).findByText(CONTACT_UNCERTAIN)).toBeInTheDocument();
    expect(await within(region).findByText('Avellaneda')).toBeInTheDocument();
    expect(writes()).toHaveLength(1);
  });

  it('shows the error beside the field that is wrong and sends nothing', async () => {
    const athlete = own();
    backend.setAthleteContact(athlete.id, { domicilio: 'Calle Uno 1', partido: 'Lomas\tde Zamora' });
    const region = await open(athlete.id);
    const user = userEvent.setup();
    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    await user.type(within(region).getByLabelText('Localidad (opcional)'), 'Banfield');
    await user.click(within(region).getByRole('button', { name: 'Guardar cambios' }));

    const partido = within(region).getByLabelText('Partido (opcional)');
    await waitFor(() => expect(partido).toHaveAttribute('aria-invalid', 'true'));
    expect(partido).toHaveAccessibleDescription(CONTACT_FIELD_INVALID);
    expect(partido).toHaveFocus();
    expect(within(region).getByLabelText('Localidad (opcional)')).not.toHaveAttribute('aria-invalid');
    expect(writes()).toHaveLength(0);

    await user.clear(partido);
    await user.type(partido, 'Lomas de Zamora');
    await user.click(within(region).getByRole('button', { name: 'Guardar cambios' }));
    expect(await within(region).findByText(CONTACT_SAVED)).toBeInTheDocument();
    expect(writes()).toHaveLength(1);
  });
});

describe('unsaved changes of the contact data (M6)', () => {
  it('asks before «Cancelar» throws away an edit', async () => {
    const region = await open(own().id);
    const user = userEvent.setup();
    await user.click(within(region).getByRole('button', { name: 'Editar datos de contacto' }));
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(within(region).getByLabelText('Domicilio (opcional)'), ' bis');
    expect(warnsBeforeLeaving()).toBe(true);
    await user.click(within(region).getByRole('button', { name: 'Cancelar' }));
    expect(unsavedPanel()).toBeInTheDocument();
    expect(within(region).getByRole('button', { name: 'Guardar cambios' })).toBeInTheDocument();
  });
});
