import { cleanup, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { harness, ok, settle } from '@/test/adapterHarness';
import { family, renderApp } from '@/test/render';

const id = '123e4567-e89b-42d3-a456-426614174000';
const otroId = '123e4567-e89b-42d3-a456-426614174009';
const tutor = '123e4567-e89b-42d3-a456-426614174001';
const deportista = '123e4567-e89b-42d3-a456-426614174002';
const api = '/familia/solicitudes/responsabilidades';
const lista = api + '?page=0&size=20';
const ruta = api + '/' + id;
const portal = '/familia/responsabilidades';
const fecha = '2026-01-01T00:00:00Z';
const fila = { id, estado: 'PENDIENTE', version: '1', creadaEn: fecha, actualizadaEn: fecha };
const referencias = { adulto: { nombre: 'Adela', apellido: 'Adulta' }, deportista: { nombre: 'Dario', apellido: 'Menor' } };
const detalle = (extra = {}) => ({ ...fila, tutorId: tutor, deportistaId: deportista, tipoDeclarado: 'MADRE', ...extra });
const sinNombres = 'Los nombres de las personas no están disponibles.';

afterEach(cleanup);

function preparar(filas: unknown[], respuesta: unknown = detalle({ referencias })) {
  const h = harness();
  h.backend.signIn(family.email);
  h.backend.modules = { responsabilidades: 'ACTIVO' };
  h.on('get', lista, ok({ contenido: filas, pagina: 0, tamanio: 20, totalElementos: filas.length }));
  h.on('get', ruta, ok(respuesta));
  return h;
}
const consultasDePersonas = (h: ReturnType<typeof preparar>) =>
  [...h.find('get', '/familia/mi-familia'), ...h.find('get', '/familia/deportistas?page=0&size=100')];

describe('referencias nominales de la familia', () => {
  it('la lista permite identificar cada solicitud sin consultar fichas', async () => {
    const h = preparar([
      { ...fila, referencias },
      { ...fila, id: otroId, referencias: { adulto: { nombre: 'Berta', apellido: 'Segunda' }, deportista: referencias.deportista } },
    ]);
    renderApp(portal);
    const enlaces = within(await screen.findByRole('list', { name: 'Tus solicitudes de responsabilidad' })).getAllByRole('link');
    expect(enlaces[0]).toHaveAccessibleName(/Adulto: Adela Adulta.*Deportista: Dario Menor/);
    expect(enlaces[1]).toHaveAccessibleName(/Adulto: Berta Segunda/);
    await settle();
    expect(consultasDePersonas(h)).toHaveLength(0);
  });

  it('una fila sin referencias se muestra de forma neutral', async () => {
    const h = preparar([fila]);
    renderApp(portal);
    const enlace = await screen.findByRole('link', { name: /Ver solicitud/ });
    expect(enlace).toHaveAccessibleName(/Personas no disponibles/);
    expect(consultasDePersonas(h)).toHaveLength(0);
  });

  it('el detalle muestra los nombres de la respuesta sin pedir la familia ni los deportistas', async () => {
    const h = preparar([fila]);
    renderApp(portal + '/' + id);
    expect(await screen.findByText('Adulto: Adela Adulta')).toBeVisible();
    expect(screen.getByText('Deportista: Dario Menor')).toBeVisible();
    await settle();
    expect(consultasDePersonas(h)).toHaveLength(0);
  });

  it('sin referencias lo dice sin recurrir a las fichas y sin sumar acciones', async () => {
    const h = preparar([fila], detalle());
    renderApp(portal + '/' + id);
    expect(await screen.findByText(sinNombres)).toBeVisible();
    await settle();
    expect(consultasDePersonas(h)).toHaveLength(0);
    expect(screen.getAllByRole('button').map((b) => b.textContent)).toEqual(
      expect.arrayContaining(['Corregir tipo declarado', 'Retirar solicitud']));
  });

  it('referencias sin identificadores no se muestran ni habilitan la corrección', async () => {
    preparar([fila], { ...fila, referencias });
    renderApp(portal + '/' + id);
    expect(await screen.findByText('Los datos de las personas vinculadas ya no están disponibles.')).toBeVisible();
    expect(screen.queryByText(/Adela/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Corregir tipo declarado' })).not.toBeInTheDocument();
  });

  it('una respuesta con otro identificador se rechaza aunque traiga nombres', async () => {
    preparar([fila], detalle({ id: otroId, referencias }));
    renderApp(portal + '/' + id);
    expect(await screen.findByRole('button', { name: 'Volver a consultar la solicitud' })).toBeVisible();
    expect(screen.queryByText(/Adela/)).not.toBeInTheDocument();
  });

  it('la corrección sigue funcionando y muestra los nombres de la nueva lectura', async () => {
    const h = preparar([fila]);
    h.on('put', ruta, ok(detalle({ version: '2', referencias })));
    renderApp(portal + '/' + id);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
    await userEvent.click(screen.getByRole('button', { name: 'Enviar corrección' }));
    expect(await screen.findByText('Enviamos la corrección al club.')).toBeVisible();
    expect(await screen.findByText('Adulto: Adela Adulta')).toBeVisible();
    expect(consultasDePersonas(h)).toHaveLength(0);
  });
});
