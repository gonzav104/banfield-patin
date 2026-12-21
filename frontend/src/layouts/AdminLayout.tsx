import { Alert } from '@/components/ui/alert';
import { useSession } from '@/features/auth/session';
import { ADMIN_SHELL } from './admin-nav';
import { AppShell } from './shell/AppShell';

/** Administration portal: the shared AppShell configured with the administration entries. */
export function AdminLayout() {
  const session = useSession();
  if (session.status !== 'authenticated') return null;
  const { user } = session;
  return (
    <AppShell
      config={ADMIN_SHELL}
      account={{ name: `${user.nombre} ${user.apellido}`, email: user.email, roleLabel: 'Administrador' }}
      logoutRedirect="/admin/login"
      notice={
        session.connectionIssue ? (
          <Alert tone="warning" className="mb-4">
            No pudimos actualizar tu sesión. Mostramos la última información conocida.
          </Alert>
        ) : null
      }
    />
  );
}
