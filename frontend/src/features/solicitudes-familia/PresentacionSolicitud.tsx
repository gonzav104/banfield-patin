import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import type { z } from 'zod';
import { cn } from '@/lib/utils';
import { EstadoSolicitud } from './EstadoSolicitud';
import type { estadoSolicitud } from './lectura';

type Estado = z.infer<typeof estadoSolicitud>;

const fecha = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium' });

/** One request of the family's own list: state first, then what it is about and when it was sent. The whole card opens it. */
export function FilaSolicitud({ to, estado, creadaEn, prefijo, children }: { to: string; estado: Estado; creadaEn: string; prefijo?: string; children?: ReactNode }) {
  return (
    <li>
      <Link to={to} className="group block min-w-0 space-y-1 rounded-2xl border border-line bg-surface p-4 hover:bg-surface-2 focus-visible:outline-2">
        {prefijo ? <span className="sr-only">{prefijo}</span> : null}{' '}
        <EstadoSolicitud estado={estado} />{' '}
        {children ? <span className="block break-words font-semibold group-hover:underline">{children}</span> : null}{' '}
        <span className="block text-sm text-muted">Enviada el <time dateTime={creadaEn}>{fecha.format(new Date(creadaEn))}</time></span>
      </Link>
    </li>
  );
}

/** What the club answered. It labels the state of a request; it is not a live region. */
export function RespuestaDelClub({ estado, children }: { estado: Estado; children: ReactNode }) {
  return (
    <div className={cn('space-y-1 rounded-lg border px-4 py-3 text-sm leading-relaxed',
      estado === 'OBSERVADA' ? 'border-amber-300 bg-amber-50 text-amber-950' : 'border-red-300 bg-red-50 text-red-900')}>
      <p className="font-bold">{estado === 'OBSERVADA' ? 'Lo que pidió el club' : 'Lo que respondió el club'}</p>
      {children}
    </div>
  );
}
