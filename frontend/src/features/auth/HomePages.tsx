import { AdminIndicators } from '@/features/admin-inicio/AdminIndicators';
import { useSession } from './session';

function Identity({ rows }: { rows: [string, string][] }) {
  return (
    <dl className="grid gap-3">
      {rows.map(([term, value]) => (
        <div key={term}>
          <dt className="text-xs font-bold uppercase tracking-wider text-muted">{term}</dt>
          <dd className="mt-0.5 break-words font-medium">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

const today = () => {
  const text = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'America/Argentina/Buenos_Aires' }).format(new Date());
  return text.charAt(0).toUpperCase() + text.slice(1);
};

/** Admin home: what needs the club first, then the season, and the identity and security state of the session. */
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
      <AdminIndicators>
        <section aria-labelledby="account" className="rounded-2xl border border-line bg-surface p-5">
          <h2 id="account" className="mb-4 text-lg font-bold">
            Tu sesión
          </h2>
          <Identity
            rows={[
              ['Nombre', `${user.nombre} ${user.apellido}`],
              ['Correo', user.email],
              ['Rol', 'Administrador'],
              ['Verificación en dos pasos', user.mfaEnrolado ? 'Activa' : 'Sin configurar'],
            ]}
          />
        </section>
      </AdminIndicators>
    </div>
  );
}
