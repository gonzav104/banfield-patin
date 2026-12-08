import { FIELD_LABELS } from '@/features/admin-deportistas/athlete-form';
import { CONTACT_FIELDS } from '@/features/familia/contact-form';
import type { DetalleAdminCorreccion } from './api';

export const REVISION_DNI = 'Si el frente o el dorso del DNI estaban aprobados, volverán a revisión.';

const CAMPOS_IDENTIDAD = ['nombre', 'apellido', 'dni', 'cuil', 'fechaNacimiento'] as const;

export interface FilaComparada {
  campo: string;
  etiqueta: string;
  actual: string;
  propuesto: string;
  cambia: boolean;
}

const fechaLocal = (valor: string) => valor.split('-').reverse().join('/');

/** Identity applies only what was proposed; contact replaces the six fields, so an empty one is a change to «no data». */
export function filasComparadas({ identidad, contacto }: DetalleAdminCorreccion): FilaComparada[] {
  if (identidad) {
    return CAMPOS_IDENTIDAD.map((campo) => {
      const formato = campo === 'fechaNacimiento' ? fechaLocal : (valor: string) => valor;
      const actual = identidad.actual[campo];
      const propuesto = identidad.propuesta[campo];
      return {
        campo,
        etiqueta: FIELD_LABELS[campo],
        actual: actual ? formato(actual) : 'Sin dato',
        propuesto: propuesto ? formato(propuesto) : 'Sin cambio propuesto',
        cambia: Boolean(propuesto) && propuesto !== actual,
      };
    });
  }
  return CONTACT_FIELDS.map(({ name, term }) => {
    const actual = contacto?.actual[name] || null;
    const propuesto = contacto?.propuesto[name] || null;
    return { campo: name, etiqueta: term, actual: actual ?? 'Sin dato', propuesto: propuesto ?? 'Sin dato', cambia: actual !== propuesto };
  });
}

export const cambiaAlgo = (detalle: DetalleAdminCorreccion) => filasComparadas(detalle).some((fila) => fila.cambia);
