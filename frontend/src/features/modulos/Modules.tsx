import { useState, type ReactNode } from 'react';
import { Link, Outlet } from 'react-router-dom';
import { ScreenHeading } from '@/app/screen-titles';
import { Alert } from '@/components/ui/alert';
import { ReadFailure } from '@/components/ui/read-failure';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { COMPETITIONS_READ_ONLY, MODULES_CHECKING, MODULES_ERROR, UNAVAILABLE } from './messages';
import { useModules, type ModuleKey } from './modules';

/** Said once per portal, above every screen, while the modules could not be read. Nothing that depends on them is offered. */
export function ModulesError() {
  const modules = useModules();
  if (modules.status !== 'error') return null;
  return (
    <div className="mb-4">
      <ReadFailure error={modules.error} message={MODULES_ERROR} fallback={MODULES_ERROR} onRetry={modules.retry} />
    </div>
  );
}

/** Actions and forms of a module: shown only once it is known to be switched on. */
export function WhenActive({ module, children, otherwise = null }: { module: ModuleKey; children: ReactNode; otherwise?: ReactNode }) {
  return <>{useModules().active(module) ? children : otherwise}</>;
}

/** Shown where a screen depends on the modules while they are being read: nothing is claimed about any of them yet. */
export function ModulesChecking() {
  return <p role="status" className="text-sm text-muted">{MODULES_CHECKING}</p>;
}

/**
 * What a screen says because a module is not switched on: only once the server has answered so. While it is asked the screen
 * says it is checking, and after a failed read the portal explains why.
 */
export function WhenOff({ module, children }: { module: ModuleKey; children: ReactNode }) {
  const modules = useModules();
  if (modules.status === 'loading') return <ModulesChecking />;
  return modules.status === 'ready' && !modules.active(module) ? <>{children}</> : null;
}

/**
 * The screens of a module: offered when any of `modules` is; with `write`, only when it is switched on. A typed address gets
 * an explanation and a way back, never a form. While unknown nothing of the screen is mounted.
 */
export function ModuleRoute({ modules: keys, write = false, home, message }: { modules: ModuleKey[]; write?: boolean; home: string; message?: string }) {
  const modules = useModules();
  const allowed = keys.some((key) => (write ? modules.active(key) : modules.offered(key)));
  // Once shown, the screen stays mounted while the modules of another account are read: it handles that change itself (it
  // says what it discarded), and that would be lost by unmounting it.
  const [shown, setShown] = useState(false);
  if (allowed && !shown) setShown(true);
  if (modules.status === 'loading') return shown ? <Outlet /> : <LoadingBlock label="Cargando…" />;
  if (modules.status === 'error') return <ScreenHeading />; // the portal says why, with a retry
  if (allowed) return <Outlet />;
  const readOnly = keys.some((key) => modules.offered(key));
  const key = keys[0]!;
  return (
    <div className="space-y-3">
      <ScreenHeading />
      <Alert tone="warning">{readOnly && key === 'competencias' ? COMPETITIONS_READ_ONLY : (message ?? UNAVAILABLE[key])}</Alert>
      <Link to={home} className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">
        Volver al inicio
      </Link>
    </div>
  );
}
