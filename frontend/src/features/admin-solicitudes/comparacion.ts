import type { ComparedRow } from '@/components/ui/comparison';
import { FIELD_LABELS, FIELDS, isBirthDate } from '@/features/admin-deportistas/athlete-form';
import { CONTACT_FIELDS } from '@/features/familia/contact-form';
import type { DatosDeclarados, DetalleAdminAdulto, DetalleAdminCorreccion } from './api';

export const REVISION_DNI = 'Si el frente o el dorso del DNI estaban aprobados, volverán a revisión.';

const CAMPOS_IDENTIDAD = ['nombre', 'apellido', 'dni', 'cuil', 'fechaNacimiento'] as const;

export type FilaComparada = ComparedRow;

export const fechaLocal = (valor: string) => valor.split('-').reverse().join('/');

function filaIdentidad(campo: (typeof CAMPOS_IDENTIDAD)[number], actual: string | null | undefined,
  propuesto: string | null | undefined): FilaComparada {
  const formato = campo === 'fechaNacimiento' ? fechaLocal : (valor: string) => valor;
  return {
    campo,
    etiqueta: FIELD_LABELS[campo],
    actual: actual ? formato(actual) : 'Sin dato',
    propuesto: propuesto ? formato(propuesto) : 'Sin cambio propuesto',
    cambia: Boolean(propuesto) && propuesto !== actual,
  };
}

/** An adult's identity is name, surname and DNI. */
export const filasAdulto = ({ identidad }: DetalleAdminAdulto) =>
  (['nombre', 'apellido', 'dni'] as const).map((campo) => filaIdentidad(campo, identidad.actual[campo], identidad.propuesta[campo]));

export const cambiaAlAdulto = (detalle: DetalleAdminAdulto) => filasAdulto(detalle).some((fila) => fila.cambia);

/** A possible duplicate inside the family only blocks an approval that would change something. */
export const duplicadoEnFamilia = (detalle: DetalleAdminAdulto) =>
  cambiaAlAdulto(detalle) && detalle.coincidencias.some((otra) => otra.alcance === 'FAMILIA');

export const adultoAprobable = (detalle: DetalleAdminAdulto) => detalle.familiaActiva && detalle.adultoActivo
  && detalle.verificacion === 'VERIFICADO' && detalle.solicitanteHabilitado && !duplicadoEnFamilia(detalle);

/** Identity applies only what was proposed; contact replaces the six fields, so an empty one is a change to «no data». */
export function filasComparadas({ identidad, contacto }: DetalleAdminCorreccion): FilaComparada[] {
  if (identidad) {
    return CAMPOS_IDENTIDAD.map((campo) => filaIdentidad(campo, identidad.actual[campo], identidad.propuesta[campo]));
  }
  return CONTACT_FIELDS.map(({ name, term }) => {
    const actual = contacto?.actual[name] || null;
    const propuesto = contacto?.propuesto[name] || null;
    return { campo: name, etiqueta: term, actual: actual ?? 'Sin dato', propuesto: propuesto ?? 'Sin dato', cambia: actual !== propuesto };
  });
}

export const NACIMIENTO_INVALIDO = 'La fecha de nacimiento propuesta no es válida: tiene que ser desde 1900 y anterior a hoy. '
  + 'No se puede aprobar. Pedí correcciones para que la familia la revise.';

/** A request sent before the rule existed can still propose an impossible date. */
export const nacimientoInvalido = ({ identidad }: DetalleAdminCorreccion) =>
  Boolean(identidad?.propuesta.fechaNacimiento) && !isBirthDate(identidad?.propuesta.fechaNacimiento ?? '');

export const cambiaAlgo = (detalle: DetalleAdminCorreccion) => filasComparadas(detalle).some((fila) => fila.cambia);

/**
 * What the family declared against the athlete that already has that DNI. A field that neither has is left
 * out, and one the family did not declare is not a difference: only the DNI and the name are required. */
export function filasCoincidencia(ficha: DatosDeclarados, declarados: DatosDeclarados): FilaComparada[] {
  const mostrar = (campo: (typeof FIELDS)[number], valor: string | null | undefined) =>
    !valor ? 'Sin dato' : campo === 'fechaNacimiento' ? fechaLocal(valor) : valor;
  return FIELDS.filter((campo) => ficha[campo] || declarados[campo]).map((campo) => ({
    campo,
    etiqueta: FIELD_LABELS[campo],
    actual: mostrar(campo, ficha[campo]),
    propuesto: declarados[campo] ? mostrar(campo, declarados[campo]) : 'No declarado',
    cambia: Boolean(declarados[campo]) && declarados[campo] !== (ficha[campo] || null),
  }));
}
