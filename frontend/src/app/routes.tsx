import { lazy, Suspense } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { AdminLoginPage } from '@/features/auth/AdminLoginPage';
import { PublicOnly, RequireMfaPending, RequireRole } from '@/features/auth/guards';
import { AdminHomePage } from '@/features/auth/HomePages';
import { AthletesPage } from '@/features/familia/AthletesPage';
import { AthleteSheetPage } from '@/features/familia/AthleteSheetPage';
import { TutorDocumentsPage } from '@/features/familia/TutorDocumentsPage';
import { AltaCorreccionAdultoPage, AltaCorreccionPage } from '@/features/correcciones-familia/AltaCorreccionPage';
import { TODAVIA_NO } from '@/features/correcciones-familia/lectura';
import { CorreccionesFamiliaPage } from '@/features/correcciones-familia/CorreccionesFamiliaPage';
import { ResponsabilidadesFamiliaPage } from '@/features/responsabilidades-familia/ResponsabilidadesFamiliaPage';
import { SolicitudesFamiliaPage } from '@/features/solicitudes-familia/SolicitudesFamiliaPage';
import { CompetitionsPage } from '@/features/familia-competencias/CompetitionsPage';
import { FamilyDashboardPage } from '@/features/familia/FamilyDashboardPage';
import { MisDatosPage } from '@/features/mis-datos/MisDatosPage';
import { AdultosFamiliaPage } from '@/features/adultos-familia/AdultosFamiliaPage';
import { AdminTutoresPorVerificarPage } from '@/features/admin-tutores-verificacion/AdminTutoresPorVerificarPage';
import { LoginPage } from '@/features/auth/LoginPage';
import { AdminFamiliaDetallePage } from '@/features/admin-familias/AdminFamiliaDetallePage';
import { AdminFamiliaNuevaPage } from '@/features/admin-familias/AdminFamiliaNuevaPage';
import { AdminFamiliasPage } from '@/features/admin-familias/AdminFamiliasPage';
import { AdminTutorEditarPage } from '@/features/admin-familias/AdminTutorEditarPage';
import { AdminTutorDetallePage } from '@/features/admin-familias/AdminTutorDetallePage';
import { AdminTutorNuevoPage } from '@/features/admin-familias/AdminTutorNuevoPage';
import { AdminDeportistaDetallePage } from '@/features/admin-deportistas/AdminDeportistaDetallePage';
import { AdminDatosDeportivosAltaPage } from '@/features/admin-datos-deportivos/AdminDatosDeportivosAltaPage';
import { AdminDatosDeportivosDetallePage } from '@/features/admin-datos-deportivos/AdminDatosDeportivosDetallePage';
import { AdminDatosDeportivosEdicionPage } from '@/features/admin-datos-deportivos/AdminDatosDeportivosEdicionPage';
import { AdminDatosDeportivosHistorialPage } from '@/features/admin-datos-deportivos/AdminDatosDeportivosHistorialPage';
import { AdminDeportistaEditarPage } from '@/features/admin-deportistas/AdminDeportistaEditarPage';
import { AdminDeportistaNuevoPage } from '@/features/admin-deportistas/AdminDeportistaNuevoPage';
import { AdminDeportistasPage } from '@/features/admin-deportistas/AdminDeportistasPage';
import { SolicitudesAdminPage } from '@/features/admin-solicitudes/SolicitudesAdminPage';
import { AuditoriaPage } from '@/features/admin-auditoria/AuditoriaPage';
import { AptosPendientesPage } from '@/features/admin-inicio/AptosPendientesPage';
import { AdminDocumentosPendientesPage } from '@/features/admin-documentos-pendientes/AdminDocumentosPendientesPage';
import { AdminTemporadasPage } from '@/features/admin-temporadas/AdminTemporadasPage';
import { AdminTransferenciasPage } from '@/features/admin-transferencias/AdminTransferenciasPage';
import { AdminArancelesPage } from '@/features/admin-licencias/AdminArancelesPage';
import { AdminLicenciasPage } from '@/features/admin-licencias/AdminLicenciasPage';
import { EmpadronamientoFichaPage } from '@/features/admin-empadronamiento/EmpadronamientoFichaPage';
import { EmpadronamientoPanelPage } from '@/features/admin-empadronamiento/EmpadronamientoPanelPage';
import { PresentacionFederativaPage } from '@/features/admin-presentacion-federativa/PresentacionFederativaPage';
import { AdminResponsablesPage } from '@/features/admin-responsables/AdminResponsablesPage';
import { AdminVinculosDeportistaPage } from '@/features/admin-vinculos/AdminVinculosDeportistaPage';
import { CompetenciaDetallePage } from '@/features/admin-competencias/CompetenciaDetallePage';
import { CompetenciaNuevaPage } from '@/features/admin-competencias/CompetenciaNuevaPage';
import { CompetenciasPage } from '@/features/admin-competencias/CompetenciasPage';
import { TEMPLATES_PATH } from '@/features/admin-plantillas/location';
import { NeedsConnection } from '@/features/admin-plantillas/Connection';
import { PlantillasPage } from '@/features/admin-plantillas/PlantillasPage';
import { AdminInvitationsPage } from '@/features/invitations/AdminInvitationsPage';
import { RegistrationPage } from '@/features/registration/RegistrationPage';
import { LoadingScreen, NotFoundScreen } from '@/features/auth/screens';
import { ModuleRoute } from '@/features/modulos/Modules';
import { AdminLayout } from '@/layouts/AdminLayout';
import { FamiliaLayout } from '@/layouts/FamiliaLayout';

// The MFA screen is the only one that needs the QR library, so it is split out of the login bundle.
const AdminMfaPage = lazy(() => import('@/features/auth/AdminMfaPage').then((m) => ({ default: m.AdminMfaPage })));

/**
 * Route map. There is deliberately no sign-up route and no link to /admin/login from any public screen.
 * `/` has no landing yet in this app: it sends visitors to the family login.
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/login" replace />} />

      {/* Registration exists only behind an invitation link; /registro without one explains that. */}
      <Route path="/registro/invitacion/:token?" element={<RegistrationPage />} />
      <Route path="/registro" element={<RegistrationPage />} />

      <Route element={<PublicOnly area="family" />}>
        <Route path="/login" element={<LoginPage />} />
      </Route>

      <Route element={<PublicOnly area="admin" />}>
        <Route path="/admin/login" element={<AdminLoginPage />} />
      </Route>
      <Route element={<RequireMfaPending />}>
        <Route
          path="/admin/mfa"
          element={
            <Suspense fallback={<LoadingScreen />}>
              <AdminMfaPage />
            </Suspense>
          }
        />
      </Route>

      <Route element={<RequireRole role="FAMILIA" />}>
        <Route element={<FamiliaLayout />}>
          <Route path="/familia" element={<FamilyDashboardPage />} />
          <Route path="/familia/deportistas" element={<AthletesPage />} />
          <Route path="/familia/deportistas/:deportistaId" element={<AthleteSheetPage />} />
          <Route path="/familia/tutores/:tutorId" element={<TutorDocumentsPage />} />
          <Route element={<ModuleRoute modules={['responsabilidades']} home="/familia" />}>
            <Route path="/familia/responsabilidades" element={<ResponsabilidadesFamiliaPage />} />
            <Route path="/familia/responsabilidades/:id" element={<ResponsabilidadesFamiliaPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['correcciones']} message={TODAVIA_NO} home="/familia" />}>
            <Route path="/familia/correcciones" element={<CorreccionesFamiliaPage />} />
            <Route path="/familia/correcciones/:id" element={<CorreccionesFamiliaPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['correcciones']} write message={TODAVIA_NO} home="/familia" />}>
            <Route path="/familia/deportistas/:deportistaId/correccion/:tipo" element={<AltaCorreccionPage />} />
            <Route path="/familia/adultos/:tutorId/correccion" element={<AltaCorreccionAdultoPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['solicitudes']} message="Las solicitudes no están disponibles por ahora." home="/familia" />}>
            <Route path="/familia/solicitudes" element={<SolicitudesFamiliaPage />} />
            <Route path="/familia/solicitudes/:solicitudId" element={<SolicitudesFamiliaPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['perfil']} home="/familia" />}>
            <Route path="/familia/mis-datos" element={<MisDatosPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['adultos']} home="/familia" />}>
            <Route path="/familia/adultos" element={<AdultosFamiliaPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['competencias']} message="Las competencias todavía no están disponibles." home="/familia" />}>
            <Route path="/familia/competencias" element={<CompetitionsPage />} />
          </Route>
          <Route path="/familia/*" element={<Navigate to="/familia" replace />} />
        </Route>
      </Route>

      <Route element={<RequireRole role="ADMIN" />}>
        <Route element={<AdminLayout />}>
          <Route path="/admin" element={<AdminHomePage />} />
          <Route path="/admin/familias" element={<AdminFamiliasPage />} />
          <Route path="/admin/familias/nueva" element={<AdminFamiliaNuevaPage />} />
          <Route path="/admin/familias/:id" element={<AdminFamiliaDetallePage />} />
          <Route path="/admin/familias/:id/tutores/nuevo" element={<AdminTutorNuevoPage />} />
          <Route path="/admin/familias/:id/tutores/:tutorId" element={<AdminTutorDetallePage />} />
          <Route path="/admin/familias/:id/tutores/:tutorId/editar" element={<AdminTutorEditarPage />} />
          <Route path="/admin/deportistas" element={<AdminDeportistasPage />} />
          <Route path="/admin/deportistas/nuevo" element={<AdminDeportistaNuevoPage />} />
          <Route path="/admin/deportistas/:id" element={<AdminDeportistaDetallePage />} />
          <Route path="/admin/deportistas/:id/editar" element={<AdminDeportistaEditarPage />} />
          <Route path="/admin/deportistas/:id/vinculos" element={<AdminVinculosDeportistaPage />} />
          <Route path="/admin/deportistas/:id/responsables" element={<AdminResponsablesPage />} />
          <Route path="/admin/deportistas/:id/temporadas" element={<AdminDatosDeportivosHistorialPage />} />
          <Route path="/admin/deportistas/:id/temporadas/nueva" element={<AdminDatosDeportivosAltaPage />} />
          <Route path="/admin/deportistas/:id/temporadas/:temporadaId" element={<AdminDatosDeportivosDetallePage />} />
          <Route path="/admin/deportistas/:id/temporadas/:temporadaId/editar" element={<AdminDatosDeportivosEdicionPage />} />
          <Route path="/admin/auditoria" element={<AuditoriaPage />} />
          <Route path="/admin/aptos/pendientes" element={<AptosPendientesPage />} />
          <Route path="/admin/documentos/pendientes" element={<AdminDocumentosPendientesPage />} />
          <Route path="/admin/tutores/por-verificar" element={<AdminTutoresPorVerificarPage />} />
          <Route path="/admin/temporadas" element={<AdminTemporadasPage />} />
          <Route path="/admin/invitaciones" element={<AdminInvitationsPage />} />
          <Route element={<ModuleRoute modules={['solicitudes', 'responsabilidades', 'correcciones']} home="/admin" />}>
            <Route path="/admin/solicitudes-familiares" element={<SolicitudesAdminPage />} />
            <Route path="/admin/solicitudes-familiares/:solicitudId" element={<SolicitudesAdminPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['empadronamiento']} home="/admin" />}>
            <Route path="/admin/temporadas/:temporadaId/transferencias" element={<AdminTransferenciasPage />} />
            <Route path="/admin/temporadas/:temporadaId/aranceles" element={<AdminArancelesPage />} />
            <Route path="/admin/deportistas/:id/temporadas/:temporadaId/licencias" element={<AdminLicenciasPage />} />
            <Route path="/admin/deportistas/:id/temporadas/:temporadaId/empadronamiento" element={<EmpadronamientoFichaPage />} />
            <Route path="/admin/deportistas/:id/temporadas/:temporadaId/presentacion-federativa/:tramite" element={<PresentacionFederativaPage />} />
            <Route path="/admin/empadronamiento" element={<EmpadronamientoPanelPage />} />
          </Route>
          <Route element={<ModuleRoute modules={['competencias']} home="/admin" />}>
            <Route path="/admin/competencias" element={<CompetenciasPage />} />
            <Route path="/admin/competencias/:id" element={<CompetenciaDetallePage />} />
          </Route>
          <Route element={<ModuleRoute modules={['competencias']} write home="/admin" />}>
            <Route path="/admin/competencias/nueva" element={<CompetenciaNuevaPage />} />
          </Route>
          {/* Outside the module guards: without a connection they would wait for ever too. */}
          <Route element={<NeedsConnection />}>
            <Route element={<ModuleRoute modules={['plantillas']} home="/admin" />}>
              {/* With the templates on, the address follows the same rule as the links that lead to it. */}
              <Route element={<ModuleRoute modules={['accesoPlantillas']} home="/admin" />}>
                <Route path={TEMPLATES_PATH} element={<PlantillasPage />} />
              </Route>
            </Route>
          </Route>
          <Route path="/admin/*" element={<Navigate to="/admin" replace />} />
        </Route>
      </Route>

      <Route path="*" element={<NotFoundScreen homePath="/" />} />
    </Routes>
  );
}
