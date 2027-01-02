import { Link } from 'react-router-dom';
import { useModules } from '@/features/modulos/modules';

/** On a phone there is no path above the page. It leads to «Competencias» only when that section exists for this account. */
export function BackLink() {
  const modules = useModules();
  if (modules.status !== 'ready') return null;
  const competitions = modules.offered('competencias');
  return (
    <Link to={competitions ? '/admin/competencias' : '/admin'} className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline md:hidden">
      {competitions ? 'Volver a competencias' : 'Volver al inicio'}
    </Link>
  );
}
