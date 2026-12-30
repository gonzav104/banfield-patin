import { licensesPath } from './navigation';
import type { Requirement } from './schemas';

const FIELD_LABELS: Record<string, string> = {
  apellido: 'apellido', nombre: 'nombre', dni: 'DNI', cuil: 'CUIL', fechaNacimiento: 'fecha de nacimiento', nacionalidad: 'nacionalidad', domicilio: 'domicilio',
  localidad: 'localidad', partido: 'partido', codigoPostal: 'código postal', telefono: 'teléfono',
};

/** The stable codes of ChecklistFederativoService. A code that is not here is never shown. */
const DETAIL_TEXTS: Record<string, string> = {
  LICENCIA_COMPETITIVA_REQUERIDA: 'Primero hace falta una licencia competitiva vigente.',
  COMPROBANTE_INVALIDO: 'El comprobante ya no es válido. El pago registrado se conserva.',
  FECHA_NACIMIENTO_REQUERIDA: 'Falta la fecha de nacimiento para saber si corresponde.',
  OTRO_RESPONSABLE_NO_ALCANZA: 'Hay otro responsable, pero hace falta madre, padre o tutor legal.',
  CORREO_INSTITUCIONAL_NO_CONFIGURADO: 'Falta configurar el correo institucional en el servidor.',
};

const DOCUMENT_TEXTS: Record<string, string> = {
  FALTA: 'La familia todavía no lo cargó.',
  EN_REVISION: 'Está cargado: falta que el club lo apruebe.',
  OBSERVADO: 'El club lo observó: la familia tiene que cargar uno nuevo.',
  VENCIDO: 'El aprobado ya no está vigente.',
};

const GUARDIAN_TEXTS: Record<string, string> = {
  FALTA: 'Falta confirmar madre, padre o tutor legal.',
  EN_REVISION: 'Hay un responsable declarado: falta verificar su identidad.',
  OBSERVADO: 'La verificación de identidad del responsable está observada.',
};

export interface RequirementHelp {
  text: string | null;
  link: { to: string; label: string } | null;
}

/** What a pending requirement is waiting for and the screen where the administrator solves it (none when it depends on someone else). */
export function requirementHelp(
  { codigo, estado, detalle }: Requirement, athleteId: string, seasonId: string,
  /** What can be recorded today; a link never invites to register what cannot be (M14). */
  can: { license: boolean; payment: boolean },
): RequirementHelp {
  const sheet = `/admin/deportistas/${encodeURIComponent(athleteId)}`;
  const tab = (name: string) => `${sheet}?pestana=${name}&temporada=${encodeURIComponent(seasonId)}`;
  const complete = { to: `${sheet}/editar`, label: 'Completar los datos' };
  const licenses = licensesPath(athleteId, seasonId);
  const detail = detalle.map((code) => DETAIL_TEXTS[code]).find((text) => text !== undefined) ?? null;

  switch (codigo) {
    case 'DEPORTISTA_ACTIVO':
      return { text: 'El deportista está inactivo.', link: { to: sheet, label: 'Ver la ficha' } };
    case 'DATOS_PERSONALES': {
      const missing = detalle.map((field) => FIELD_LABELS[field]).filter((label) => label !== undefined);
      return { text: missing.length > 0 ? `Falta: ${missing.join(', ')}.` : null, link: complete };
    }
    case 'LICENCIA_COMPETITIVA':
      return { text: 'No hay una licencia Federativa o Nacional vigente.', link: { to: licenses, label: can.license ? 'Registrar la licencia' : 'Ver las licencias' } };
    case 'PAGO_LICENCIA':
      return detail === null
        ? { text: 'El pago completo todavía no está registrado.', link: { to: licenses, label: can.payment ? 'Registrar el pago' : 'Ver las licencias' } }
        : { text: detail, link: { to: licenses, label: 'Ver las licencias' } };
    case 'RESPONSABLES':
      return detalle.includes('FECHA_NACIMIENTO_REQUERIDA')
        ? { text: detail, link: complete }
        : { text: detail ?? GUARDIAN_TEXTS[estado] ?? null, link: { to: tab('familia'), label: 'Ver los responsables' } };
    case 'CORREO_FEDERATIVO':
      return { text: detail, link: null };
    default: {
      if (detail !== null) return { text: detail, link: complete };
      const text = codigo === 'CERTIFICADO_WADA' && estado === 'VENCIDO' ? 'El certificado venció: la familia tiene que cargar uno nuevo.' : DOCUMENT_TEXTS[estado] ?? null;
      if (estado === 'FALTA') return { text, link: null }; // there is no document to open: it is the family's turn
      return { text, link: { to: tab('documentacion'), label: estado === 'EN_REVISION' ? 'Revisar el documento' : 'Ver los documentos' } };
    }
  }
}
