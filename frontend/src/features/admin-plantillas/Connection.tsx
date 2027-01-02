import { onlineManager } from '@tanstack/react-query';
import { useMemo, useState, useSyncExternalStore } from 'react';
import { Outlet } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { BackLink } from './BackLink';
import { useTemplateBusy } from './hooks';
import { KeptContext, type Kept } from './kept';
import { TEMPLATES_TITLE } from './location';

function Offline({ interrupted }: { interrupted: boolean }) {
  const [stillOffline, setStillOffline] = useState(false);
  const retry = () => {
    // The browser's notice may have been missed: ask it again.
    onlineManager.setOnline(navigator.onLine);
    setStillOffline(!navigator.onLine);
  };
  return (
    <div className="max-w-7xl space-y-3">
      <BackLink />
      <h1 tabIndex={-1} className="text-3xl font-extrabold tracking-tight">{TEMPLATES_TITLE}</h1>
      <Alert tone="warning" icon="triangle-alert">
        <p>No hay conexión a internet. Las plantillas vuelven a aparecer cuando regrese.</p>
        {interrupted ? <p>Lo que estaba en curso puede no haberse completado: revisalo cuando vuelva la conexión.</p> : null}
      </Alert>
      <Button variant="outline" onClick={retry}>Reintentar</Button>
      {stillOffline ? <p role="status" className="text-sm text-muted">Seguimos sin conexión.</p> : null}
    </div>
  );
}

const subscribe = (notify: () => void) => onlineManager.subscribe(notify);
const isOnline = () => onlineManager.isOnline();

/**
 * Around the templates screens. Without a connection nothing of them can be checked, so nothing of them stays: no data and no
 * action. Coming back mounts them again, and they read everything anew. Only the answer to something already sent is kept here,
 * to be said then: the screen that asked is gone.
 */
export function NeedsConnection() {
  const online = useSyncExternalStore(subscribe, isOnline);
  const busy = useTemplateBusy();
  const [said, say] = useState<Kept['said']>(null);
  const [interrupted, setInterrupted] = useState(false);
  const [connected, setConnected] = useState(online);
  if (connected !== online) {
    setConnected(online);
    // What was said before the cut is already old. An answer that arrives during it is kept.
    if (!online) say(null);
  }
  if (!online && busy && !interrupted) setInterrupted(true);
  if (online && !busy && interrupted) setInterrupted(false);
  const kept = useMemo(() => ({ said, say, interrupted }), [said, interrupted]);
  return <KeptContext.Provider value={kept}>{online ? <Outlet /> : <Offline interrupted={interrupted} />}</KeptContext.Provider>;
}
