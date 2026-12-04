import { beforeEach, expect, it, vi } from 'vitest';
import { apiGet } from '@/lib/http';
import { listarSolicitudesResponsabilidad, cargarElegibles } from './lectura';

vi.mock('@/lib/http', () => ({ apiGet: vi.fn() }));
const get = vi.mocked(apiGet);
beforeEach(() => { get.mockReset(); });

it('consulta una página propia y descarta campos personales adicionales', async () => {
  const fila = {
    id: '123e4567-e89b-42d3-a456-426614174000',
    estado: 'PENDIENTE',
    version: '1',
    creadaEn: '2026-01-01T00:00:00Z',
    actualizadaEn: '2026-01-01T00:00:00Z',
    nombre: 'oculto',
  };
  get.mockResolvedValue({ contenido: [fila], pagina: 1, tamanio: 20, totalElementos: 21 });
  const lista = await listarSolicitudesResponsabilidad(1);
  expect(lista.contenido[0]).not.toHaveProperty('nombre');
  expect(lista.totalElementos).toBe(21);
  expect(get).toHaveBeenCalledWith('/familia/solicitudes/responsabilidades?page=1&size=20');
});

it('usa tutores activos del portal y todas las páginas de deportistas, sin inactivos', async () => {
  get.mockImplementation((url) => {
    if (url === '/familia/mi-familia') return Promise.resolve({
      id: 'f',
      tutores: [{ id: 't', nombre: 'Sin', apellido: 'Cuenta' }],
    });
    if (url.includes('page=0')) return Promise.resolve({
      contenido: [{ id: 'a', nombre: 'Uno', apellido: 'A', activo: true }],
      pagina: 0,
      tamanio: 1,
      totalElementos: 2,
    });
    return Promise.resolve({
      contenido: [{ id: 'b', nombre: 'Dos', apellido: 'B', activo: false }],
      pagina: 1,
      tamanio: 1,
      totalElementos: 2,
    });
  });
  const elegibles = await cargarElegibles();
  expect(elegibles.tutores).toHaveLength(1);
  expect(elegibles.deportistas.map((d) => d.id)).toEqual(['a']);
});

it('interrumpe la paginación cuando cambia la sesión', async () => {
  const cancel = new AbortController();
  get.mockImplementation((url) => {
    if (url === '/familia/mi-familia') return Promise.resolve({ id: 'f', tutores: [] });
    cancel.abort();
    return Promise.resolve({
      contenido: [{ id: 'a', nombre: 'Uno', apellido: 'A', activo: true }],
      pagina: 0,
      tamanio: 1,
      totalElementos: 2,
    });
  });
  await expect(cargarElegibles(cancel.signal)).rejects.toThrow();
  expect(get).toHaveBeenCalledTimes(2);
});
