import type { ModuleKey } from './modules';

export const MODULES_ERROR = 'No pudimos comprobar qué funciones están disponibles.';
export const MODULES_CHECKING = 'Comprobando qué funciones están disponibles…';

const READ_ONLY = 'Podés consultar, pero no registrar cambios.';

export const ENROLLMENT_READ_ONLY = `El empadronamiento está deshabilitado. ${READ_ONLY}`;
export const COMPETITIONS_READ_ONLY = `Las competencias están deshabilitadas. ${READ_ONLY}`;

export const UNAVAILABLE: Partial<Record<ModuleKey, string>> = {
  competencias: 'Las competencias no están disponibles.',
  solicitudes: 'Las solicitudes familiares no están disponibles por ahora.',
  responsabilidades: 'Las solicitudes de responsabilidad no están disponibles por ahora.',
  correcciones: 'Las solicitudes de corrección no están disponibles por ahora.',
  empadronamiento: 'El empadronamiento no está habilitado en este momento.',
  perfil: 'Completar tus datos desde acá todavía no está habilitado.',
  adultos: 'Cargar adultos desde acá todavía no está habilitado.',
  plantillas: 'Las plantillas de la lista de buena fe no están disponibles.',
  accesoPlantillas: 'No hay plantillas cargadas y la carga de archivos no está habilitada.',
};
