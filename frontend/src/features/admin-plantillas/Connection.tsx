import { onlineManager } from '@tanstack/react-query';
import { useState, useSyncExternalStore } from 'react';
import { Outlet } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { BackLink } from './BackLink';
import { useTemplateBusy } from './hooks';
import { TEMPLATES_TITLE } from './location';

function Offline() {
  // Read once, as the screen is taken down: whatever was being written or downloaded then may not have got through.
  const busy = useTemplateBusy();
  const [interrupted] = useState(busy);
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
 * action. Coming back mounts them again, and they read everything anew.
 */
export function NeedsConnection() {
  return useSyncExternalStore(subscribe, isOnline) ? <Outlet /> : <Offline />;
}
