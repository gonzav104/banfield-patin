import { Component, useEffect, useRef, type ReactNode } from 'react';
import { BrandMark } from '@/components/brand';
import { Button } from '@/components/ui/button';
import { useScreenTitle } from './screen-titles';

const TITLE = 'Algo salió mal';

/** No router, session or data here: whatever failed may be any of those. «Ir al inicio» is a plain link, which starts over. */
function CrashScreen({ reload }: { reload: () => void }) {
  const heading = useRef<HTMLHeadingElement>(null);
  useScreenTitle(TITLE);
  useEffect(() => heading.current?.focus(), []);
  return (
    <main className="flex min-h-dvh items-center justify-center bg-paper px-4 py-10">
      <div className="w-full max-w-md rounded-2xl border border-line bg-surface p-8 text-center shadow-sm">
        <BrandMark size={56} className="mx-auto mb-4" />
        <h1 ref={heading} tabIndex={-1} className="text-xl font-extrabold tracking-tight">{TITLE}</h1>
        <p role="alert" className="mt-3 text-sm leading-relaxed text-muted">No pudimos mostrar esta pantalla. Volvé a cargarla o andá al inicio. Tu sesión no se cerró.</p>
        <div className="mt-5 flex flex-col gap-2">
          <Button onClick={reload} block>Volver a cargar</Button>
          <Button asChild variant="outline" block>
            <a href="/">Ir al inicio</a>
          </Button>
        </div>
      </div>
    </main>
  );
}

interface Props {
  children: ReactNode;
  reload?: () => void;
}

/** Last line of defence: without it, an error while rendering leaves the whole page blank. */
export class AppErrorBoundary extends Component<Props, { failed: boolean }> {
  override state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  override render() {
    if (!this.state.failed) return this.props.children;
    return <CrashScreen reload={this.props.reload ?? (() => window.location.reload())} />;
  }
}
