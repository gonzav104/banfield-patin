import { AdminIndicators } from '@/features/admin-inicio/AdminIndicators';
import { useSession } from './session';

const today = () => {
  const text = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'America/Argentina/Buenos_Aires' }).format(new Date());
  return text.charAt(0).toUpperCase() + text.slice(1);
};

/** Admin home: what needs the club first, then the season. Who is signed in lives in the account menu. */
export function AdminHomePage() {
  const session = useSession();
  if (session.status !== 'authenticated') return null;
  const { user } = session;
  return (
    <div className="space-y-6">
      <section>
        <p className="text-sm font-semibold text-accent-fg">Panel administrativo</p>
        <h1 className="mt-1 break-words text-3xl font-extrabold tracking-tight">Hola, {user.nombre}</h1>
        <p className="mt-2 text-muted">{today()}</p>
      </section>
      <AdminIndicators />
    </div>
  );
}
