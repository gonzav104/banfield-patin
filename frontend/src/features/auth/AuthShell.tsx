import type { ReactNode } from 'react';
import { BrandMark, BrandName } from '@/components/brand';
import { ThemeSelect } from '@/components/theme/ThemeSelect';
import { Icon } from '@/components/ui/icon';

interface AuthShellProps {
  variant: 'family' | 'admin';
  title: string;
  description?: string;
  children: ReactNode;
  footer?: ReactNode;
}

const PRESENTATION = {
  family: {
    heading: 'El portal de las familias de Banfield San Pedro',
    points: [
      'Gestioná la información de tus deportistas desde cualquier dispositivo.',
      'Confirmá si participan en cada competencia.',
      'Mirá en qué estado está cada trámite.',
    ],
  },
  admin: {
    heading: 'Gestión de la escuela de patín carrera',
    points: [
      'Revisá documentos y aptos físicos de todos los deportistas.',
      'Seguí el empadronamiento de cada temporada.',
      'Armá las listas de buena fe de las competencias.',
    ],
  },
} as const;

/**
 * Shared frame for every pre-session screen: on a wide screen the club presents itself on the left and the form sits on the
 * right; below that the shield tops the form. Both follow the chosen theme.
 */
export function AuthShell({ variant, title, description, children, footer }: AuthShellProps) {
  const { heading, points } = PRESENTATION[variant];
  return (
    <div className="grid min-h-dvh grid-cols-[minmax(0,1fr)] bg-paper lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <aside aria-label="Banfield San Pedro" className="hidden content-center justify-items-start gap-8 border-r border-line bg-accent-soft p-12 lg:grid">
        <BrandMark size={220} />
        {/* The shield stays decorative; this names the club where the mobile header is hidden. */}
        <p className="sr-only">Banfield San Pedro, Patín Carrera</p>
        <p className="max-w-[16ch] text-3xl font-extrabold leading-tight tracking-tight">{heading}</p>
        <ul className="grid max-w-[34ch] gap-4 text-ink-soft">
          {points.map((point) => (
            <li key={point} className="flex items-start gap-3">
              <Icon name="circle-check" className="mt-0.5 size-6 text-accent-fg" />
              <span>{point}</span>
            </li>
          ))}
        </ul>
      </aside>
      <div className="relative flex min-w-0 flex-col">
        <header className="flex justify-end px-3 pt-[max(0.75rem,env(safe-area-inset-top))]">
          <ThemeSelect />
        </header>
        <main className="flex flex-1 flex-col items-center px-4 pb-[max(2rem,env(safe-area-inset-bottom))] pt-4 sm:justify-center sm:pt-0">
          <div className="grid w-full max-w-[26rem] gap-6">
            <div className="grid justify-items-center gap-3 text-center lg:hidden">
              <BrandMark size={96} />
              <BrandName tone="dark" />
            </div>
            <div>
              <h1 className="text-2xl font-extrabold tracking-tight">{title}</h1>
              {description ? <p className="mt-2 leading-relaxed text-muted">{description}</p> : null}
            </div>
            <div className="min-w-0">{children}</div>
            {footer ? <div className="text-sm text-muted">{footer}</div> : null}
          </div>
        </main>
      </div>
    </div>
  );
}
