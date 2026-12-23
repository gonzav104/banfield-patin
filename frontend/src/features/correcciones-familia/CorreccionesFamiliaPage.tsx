import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { accountChangedNotice, useAccountChanged } from '@/features/auth/useAccountChanged';
import { useFamilyAccount } from '@/features/familia/account';
import { LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { identityKey } from '@/features/familia/identity';
import { Pagination } from '@/features/familia/Pagination';
import { FilaSolicitud } from '@/features/solicitudes-familia/PresentacionSolicitud';
import { ApiError } from '@/lib/api-error';
import { DetalleCorreccion } from './DetalleCorreccion';
import { apagada, claveLista, etiquetasTipo, listarCorrecciones, mensajeCorreccion, sujetoDe, TODAVIA_NO } from './lectura';
import { portalCorrecciones } from './rutas';

function Listado({ cuenta }: { cuenta: string }) {
  const [pagina, setPagina] = useState(0);
  const lista = useQuery({ queryKey: claveLista(cuenta, pagina), queryFn: () => listarCorrecciones(pagina), retry: false, gcTime: 0 });
  if (apagada(lista.error)) return <p role="status">{TODAVIA_NO}</p>;
  const reintentar = <Button variant="outline" onClick={() => void lista.refetch()}>Volver a intentar</Button>;
  // While the session is in doubt the cached rows are not shown.
  const datos = lista.isError && ApiError.from(lista.error).status === 401 ? undefined : lista.data;
  if (lista.isPending) return <LoadingBlock label="Cargando tus solicitudes…" />;
  const total = datos ? Math.ceil(datos.totalElementos / datos.tamanio) : 0;
  return (
    <>
      <p className="text-sm text-muted">
        Para pedir una corrección, abrí la ficha desde{' '}
        <Link className="font-semibold text-accent-fg underline" to="/familia/deportistas">tus deportistas</Link>. Para la de un
        adulto verificado, entrá a <Link className="font-semibold text-accent-fg underline" to="/familia/adultos">otros adultos</Link> o,
        si son tus datos, a <Link className="font-semibold text-accent-fg underline" to="/familia/mis-datos">mis datos</Link>.
      </p>
      {lista.isError && <div className="space-y-3"><Alert tone="error">{mensajeCorreccion(lista.error, 'lectura')}</Alert>{reintentar}</div>}
      {datos && datos.contenido.length === 0 && <p role="status" className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">Todavía no tenés solicitudes de corrección.</p>}
      {datos && datos.contenido.length > 0 && (
        <ul aria-label="Tus solicitudes de corrección" className="space-y-3">
          {datos.contenido.map((solicitud) => (
            <FilaSolicitud key={solicitud.id} to={`${portalCorrecciones}/${solicitud.id}`} estado={solicitud.estado} creadaEn={solicitud.creadaEn}>
              {etiquetasTipo[solicitud.tipo]} · {sujetoDe(solicitud)
                ?? (solicitud.tipo === 'CORRECCION_IDENTIDAD_ADULTO' ? 'Adulto no disponible' : 'Deportista no disponible')}
            </FilaSolicitud>
          ))}
        </ul>
      )}
      {datos && total > 1 && (
        <Pagination page={pagina} totalPages={total} total={datos.totalElementos}
          onPrevious={() => setPagina((p) => Math.max(0, p - 1))} onNext={() => setPagina((p) => p + 1)} />
      )}
    </>
  );
}

export function CorreccionesFamiliaPage() {
  const { id } = useParams();
  const cuenta = useFamilyAccount();
  const cambioDeCuenta = useAccountChanged(cuenta ? identityKey(cuenta.identity) : null);
  if (!cuenta) return null;
  if (!cuenta.familyId) return <NoFamilyNotice />;
  const identidad = identityKey(cuenta.identity);
  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link key={id ? 'lista' : 'inicio'} className="inline-flex min-h-11 items-center font-semibold text-accent-fg hover:underline"
        to={id ? portalCorrecciones : '/familia'}>
        {id ? 'Volver a solicitudes' : 'Volver a Mi familia'}
      </Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">Mi familia</p>
        <FocusIfLost key={id ?? 'lista'} as="h1" className="mt-1 text-3xl font-extrabold tracking-tight">Solicitudes de corrección</FocusIfLost>
      </header>
      {cambioDeCuenta && <Alert tone="warning">{accountChangedNotice}</Alert>}
      {id ? <DetalleCorreccion cuenta={identidad} id={id} /> : <Listado key={identidad} cuenta={identidad} />}
    </div>
  );
}
