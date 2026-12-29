import { useEffect } from 'react';
import { matchRoutes, useLocation } from 'react-router-dom';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from '@/features/admin-plantillas/location';
import { SECTION_TITLE } from '@/features/familia-competencias/messages';

const SITE = 'Banfield Patín';
const ATHLETE = '/admin/deportistas/:id';
const SEASON = `${ATHLETE}/temporadas/:temporadaId`;
const FAMILY = '/admin/familias/:id';

/** One title per screen of the route map. They name the screen, never the person or the record shown. */
const TITLES: Record<string, string> = {
  '/login': 'Ingresar',
  '/admin/login': 'Ingreso de administración',
  '/admin/mfa': 'Verificación en dos pasos',
  '/registro': 'Crear cuenta',
  '/registro/invitacion/:token?': 'Crear cuenta',

  '/familia': 'Inicio',
  '/familia/responsabilidades': 'Responsabilidades',
  '/familia/responsabilidades/:id': 'Responsabilidad',
  '/familia/correcciones': 'Correcciones de datos',
  '/familia/correcciones/:id': 'Corrección de datos',
  '/familia/deportistas/:deportistaId/correccion/:tipo': 'Pedir una corrección',
  '/familia/solicitudes': 'Solicitudes de deportistas',
  '/familia/solicitudes/:solicitudId': 'Solicitud de deportista',
  '/familia/mis-datos': 'Mis datos',
  '/familia/adultos': 'Otros adultos',
  '/familia/adultos/:tutorId/correccion': 'Pedir una corrección de un adulto',
  '/familia/competencias': SECTION_TITLE,
  '/familia/deportistas': 'Deportistas',
  '/familia/deportistas/:deportistaId': 'Ficha del deportista',
  '/familia/tutores/:tutorId': 'Documentos del adulto',

  '/admin': 'Inicio',
  '/admin/familias': 'Familias',
  '/admin/familias/nueva': 'Nueva familia',
  [FAMILY]: 'Familia',
  [`${FAMILY}/tutores/nuevo`]: 'Nuevo tutor',
  [`${FAMILY}/tutores/:tutorId`]: 'Tutor',
  [`${FAMILY}/tutores/:tutorId/editar`]: 'Editar tutor',
  '/admin/deportistas': 'Deportistas',
  '/admin/deportistas/nuevo': 'Nuevo deportista',
  [ATHLETE]: 'Ficha del deportista',
  [`${ATHLETE}/editar`]: 'Editar deportista',
  [`${ATHLETE}/vinculos`]: 'Vínculos familiares',
  [`${ATHLETE}/responsables`]: 'Responsables',
  [`${ATHLETE}/temporadas`]: 'Historial de temporadas',
  [`${ATHLETE}/temporadas/nueva`]: 'Agregar datos de temporada',
  [SEASON]: 'Datos de temporada',
  [`${SEASON}/editar`]: 'Editar datos de temporada',
  [`${SEASON}/licencias`]: 'Licencias',
  [`${SEASON}/empadronamiento`]: 'Trámite de empadronamiento',
  [`${SEASON}/presentacion-federativa/:tramite`]: 'Presentación federativa',
  '/admin/temporadas': 'Temporadas',
  '/admin/temporadas/:temporadaId/transferencias': 'Transferencias',
  '/admin/temporadas/:temporadaId/aranceles': 'Aranceles',
  '/admin/solicitudes-familiares': 'Solicitudes familiares',
  '/admin/solicitudes-familiares/:solicitudId': 'Solicitud familiar',
  '/admin/auditoria': 'Auditoría',
  '/admin/aptos/pendientes': 'Aptos físicos',
  '/admin/documentos/pendientes': 'Documentos pendientes',
  '/admin/tutores/por-verificar': 'Tutores por verificar',
  '/admin/empadronamiento': 'Empadronamiento',
  '/admin/competencias': 'Competencias',
  '/admin/competencias/nueva': 'Nueva competencia',
  [TEMPLATES_PATH]: TEMPLATES_TITLE,
  '/admin/competencias/:id': 'Competencia',
  '/admin/invitaciones': 'Invitaciones',
};

const NOT_FOUND = 'Página no encontrada';
const ROUTES = Object.entries(TITLES).map(([path, title]) => ({ path, handle: title }));

/** matchRoutes ranks by specificity, so `/nuevo` wins over `/:id` whatever the order. */
export function screenTitle(pathname: string): string {
  return matchRoutes(ROUTES, pathname)?.at(-1)?.route.handle ?? NOT_FOUND;
}

export const withSite = (title: string) => `${title} · ${SITE}`;
export const documentTitle = (pathname: string) => withSite(screenTitle(pathname));

/** Keeps the tab title in step with the address. It renders before the routes, so a screen that replaces the page can override it. */
export function ScreenTitle() {
  const { pathname } = useLocation();
  useEffect(() => {
    document.title = documentTitle(pathname);
  }, [pathname]);
  return null;
}

/** For a screen that takes the place of the one in the address (no permission, no service, unexpected error). */
export function useScreenTitle(title: string) {
  useEffect(() => {
    const previous = document.title;
    document.title = withSite(title);
    return () => {
      document.title = previous;
    };
  }, [title]);
}

/** The heading a screen keeps while it has nothing else to show (loading or failed read): the same name as its tab. */
export function ScreenHeading() {
  const { pathname } = useLocation();
  return <h1 className="text-3xl font-extrabold tracking-tight">{screenTitle(pathname)}</h1>;
}
