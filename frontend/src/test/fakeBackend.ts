import type { ModuleKey, ModuleState } from '@/features/modulos/modules';
import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { http } from '@/lib/http';
import { EMPTY, FIELDS, maskedDni, normalizeCuil, normalizeDni, toInput, validate } from '@/features/admin-deportistas/athlete-form';

/**
 * In-memory stand-in for the Spring backend, installed as the axios adapter of the REAL http client.
 * Everything above the adapter (CSRF handling, error mapping, query cache, guards, pages) runs for real.
 * It mirrors the contract read from the backend controllers; it is a MOCK, not proof against the real server.
 */

export interface FakeUser {
  id: string;
  nombre: string;
  apellido: string;
  email: string;
  password: string;
  rol: 'ADMIN' | 'FAMILIA';
  mfaEnrolado?: boolean;
  /** FAMILIA only. undefined = the default family 'familia-1'; null = an account with no family. */
  familiaId?: string | null;
  /** U21-BIS C0: undefined = active. */
  activo?: boolean;
  ultimoAccesoEn?: string | null;
}

export interface LoggedRequest {
  method: string;
  url: string;
  csrfHeader: string | null;
  /** The Idempotency-Key header, when the client sent one (document uploads). */
  idempotencyKey: string | null;
  body: unknown;
}

/** `lost`: the server PROCESSES the request (side effects happen) but the client gets a network error instead of the answer. */
type Override = { status: number; body?: unknown; /** A `hold` on the same request delays this answer too. */ held?: boolean } | 'network' | 'timeout' | 'lost';

export type FakeDocumentStatus = 'PENDIENTE' | 'CARGADO' | 'APROBADO' | 'OBSERVADO' | 'VENCIDO';

/** The two federation documents besides the DNI and the apto. */
const FEDERATION_TYPES = ['SOLICITUD_LICENCIA', 'CERTIFICADO_WADA'];

export interface FakeDocument {
  id: string;
  tipo: string;
  estado: FakeDocumentStatus;
  creadoEn: string;
  motivoObservacion: string | null;
  version?: string;
  /** Only of an approved WADA certificate (V37): both dates travel with the approval and never change after it. */
  fechaVencimiento?: string | null;
}

/** What the server received in one document upload (the mock's view, for assertions). */
export interface FakeDocumentUpload {
  athleteId: string;
  tipo: string;
  idempotencyKey: string;
  fileName: string;
  type: string;
  size: number;
  blob: Blob;
  status: number;
  /** The id of the OBSERVED document this upload replaces (POST .../reemplazo), absent for a first upload. */
  replaces?: string;
}

/** The apto of one athlete in one season: a version (current or historical) with the three data its uploader declared (U21). */
export interface FakeApto {
  id: string;
  athleteId: string;
  seasonId: string;
  estado: FakeDocumentStatus;
  fechaEmision: string;
  medicoNombre: string;
  medicoMatricula: string;
  motivoObservacion: string | null;
  cargadoEn: string;
  version: string;
  vigente: boolean;
  /** The family whose user uploaded this version; null when it was not a family (the data are then ADMIN-only). */
  uploaderFamilyId: string | null;
}

/** One read of a document file by an administrator (the mock's view of the DOCUMENTO_DESCARGADO audit). */
export interface FakeDocumentDownload {
  athleteId: string;
  documentId: string;
  status: number;
}

/** One row of the pending-documents inbox (GET /admin/documentos/pendientes): only what the backend sends, never file data. */
export interface FakePendingDocument {
  id: string;
  tipo: string;
  creadoEn: string;
  titularTipo: 'DEPORTISTA' | 'TUTOR';
  titularId: string;
  titularNombre: string;
  familiaId: string | null;
  reemplazo: boolean;
}

/** U21-BIS C2: an adult of a family as the (mock) server stores it; the views derive everything else from this. */
export interface FakeAdult {
  id: string;
  familyId: string;
  nombre: string;
  apellido: string;
  dni: string | null;
  telefono: string | null;
  email: string | null;
  parentesco: string | null;
  estado: 'DECLARADO' | 'VERIFICADO' | 'OBSERVADO';
  motivoObservacion: string | null;
  /** Who loaded it: FAMILIA counts against the cap, ADMIN does not. */
  origen: 'FAMILIA' | 'ADMIN';
  /** The user whose own profile this is (esMiPerfil for that user). */
  ownerUserId: string | null;
  /** Another account (not the viewer's) is this person. */
  hasAccount: boolean;
  /** State of the current DNI images (null = not loaded). Approving one never verifies the identity. */
  dniFrente: FakeDocumentStatus | null;
  dniDorso: FakeDocumentStatus | null;
  activo: boolean;
  version: number;
  /** Insertion order: the admin inbox lists the oldest first. */
  order: number;
  declaradoEn: string;
}

export type FakeAdultSeed = Partial<Omit<FakeAdult, 'id' | 'familyId' | 'order' | 'version'>> & { nombre: string; apellido: string };

export type FakeInvitationStatus = 'PENDIENTE' | 'USADA' | 'REVOCADA' | 'EXPIRADA';

interface FakeFamily {
  id: string;
  nombreReferencia: string;
  /** Administrative listing data (GET /admin/familias/listado); the legacy search only reads the name. */
  activa: boolean;
  cantidadTutores: number;
  cantidadDeportistasActivos: number;
  /** Administrative detail (GET /admin/familias/{id}): tutors with the DNI ALREADY masked, as the backend sends it. */
  tutores: FakeAdminTutor[];
  version: number;
}

interface FakeProfile {
  tutorId: string;
  familyId: string;
  nombre: string;
  apellido: string;
  dni: string | null;
  telefono: string | null;
  email: string | null;
  parentesco: string | null;
  estado: 'DECLARADO' | 'VERIFICADO' | 'OBSERVADO';
  /** U21-BIS C2: what the club asked to correct (only with OBSERVADO) and whether it approved a DNI image of this person. */
  motivoObservacion?: string | null;
  dniAprobado?: boolean;
  version: number;
}

export interface FakePerson {
  tutorId: string;
  familyId: string;
  nombre: string;
  apellido: string;
  parentesco: string | null;
  version: number;
  claimedBy: string | null;
}

export interface FakeAdminTutor {
  id: string;
  nombre: string;
  apellido: string;
  dniEnmascarado: string | null;
  telefono: string | null;
  email: string | null;
  parentesco: string | null;
  activo: boolean;
  /** Only the individual tutor detail (GET /admin/tutores/{id}) carries the FULL DNI and the revision; the family summary never does. */
  dni?: string | null;
  version?: number;
  /** U21-BIS C2: only in the individual detail (TutorRespuesta). */
  verificacion?: 'DECLARADO' | 'VERIFICADO' | 'OBSERVADO';
  origen?: 'ADMIN' | 'FAMILIA';
  motivoObservacion?: string | null;
}

export type FakeLinkState = 'PENDIENTE' | 'ACTIVO' | 'RECHAZADO' | 'REVOCADO';
export type FakeResponsableTipo = 'MADRE' | 'PADRE' | 'TUTOR_LEGAL' | 'OTRO_RESPONSABLE' | 'SIN_DETERMINAR' | null;
export type FakeClosureCause = 'REVOCACION_ADMIN' | 'TUTOR_INACTIVO' | 'FAMILIA_INACTIVA' | 'DEPORTISTA_INACTIVO' | 'FAMILIA_DEPORTISTA_REVOCADA';
/** An explicit tutor-athlete responsibility (vigencia): open while `cerradoEn` is null. The fake keeps it for the ADMIN view and, by family, for the portal. */
export interface FakeResponsable {
  id: string;
  athleteId: string;
  familyId: string;
  tutorId: string;
  nombre: string;
  apellido: string;
  tipo: FakeResponsableTipo;
  creadoEn: string;
  cerradoEn: string | null;
  causaCierre: FakeClosureCause | null;
  version: number;
}

/** A family-athlete link as the ADMIN endpoints of FE-05/U11-B see it (VinculoRespuesta): it never carries a DNI, a CUIL or who authorized it. */
export interface FakeAdminLink {
  id: string;
  familyId: string;
  athleteId: string;
  estado: FakeLinkState;
  esPrincipal: boolean;
}

interface FakeInvitation {
  id: string;
  token: string;
  familyId: string;
  emailSugerido: string | null;
  creadoEn: string;
  expiraEn: string;
  usadoEn: string | null;
  revocadaEn: string | null;
  /** Only when the invitation names a person of the family. */
  asociacionDePersona?: string;
}

/** An athlete as the ADMIN endpoints of FE-05/U7 see it (DeportistaDetalle). The list only shows the masked DNI; the detail the full one. */
export interface FakeAdminAthlete {
  id: string;
  dni: string;
  nombre: string;
  apellido: string;
  cuil: string | null;
  fechaNacimiento: string | null;
  nacionalidad: string | null;
  domicilio: string | null;
  otrosDatosDomicilio: string | null;
  localidad: string | null;
  partido: string | null;
  codigoPostal: string | null;
  telefonoContacto: string | null;
  emailFederativo: string | null;
  activo: boolean;
  version: number;
}

/** The procedure state and license of one athlete in one season, as the enrollment panel lists them (U22-5). */
export interface FakeEnrollment {
  deportistaId: string;
  temporadaId: string;
  estado: 'PENDIENTE' | 'LISTO_PARA_PRESENTAR' | 'PRESENTADO' | 'OBSERVADO' | 'EMPADRONADO' | null;
  licenciaTipo: 'FEDERATIVA' | 'NACIONAL' | null;
  cambioDeLicenciaEnCurso: boolean;
  /** The revision of the procedure (a decimal string on the wire). */
  version: number;
  observacion: string | null;
  fechaPresentacion: string | null;
  fechaConfirmacion: string | null;
  historial: { estadoAnterior: string | null; estadoNuevo: string; ocurridoEn: string; observacion: string | null }[];
}

/** A license of one athlete in one season (LicenciaDetalle): its frozen amount, its payment and its history. */
export interface FakeLicense {
  id: string;
  deportistaId: string;
  temporadaId: string;
  tipo: 'FEDERATIVA' | 'NACIONAL';
  estado: 'PENDIENTE' | 'SOLICITADA' | 'APROBADA' | 'OBSERVADA' | 'VENCIDA';
  situacion: 'VIGENTE' | 'PENDIENTE_REEMPLAZO' | 'REEMPLAZADA' | 'CANCELADA';
  reemplazaA: string | null;
  importe: string;
  pagoFecha: string | null;
  comprobanteId?: string;
  version: number;
  observacion: string | null;
  historial: { estadoAnterior: string | null; estadoNuevo: string; situacionAnterior: string | null; situacionNueva: string; ocurridoEn: string; observacion: string | null }[];
}

/** The federation checklist of one athlete in one season, seeded by the tests (complete and all fulfilled by default). */
export interface FakeChecklist {
  completo: boolean;
  requisitos: { codigo: string; estado: string; detalle: string[] }[];
  avisos: string[];
  desactualizado: boolean;
  incidencia: boolean;
}

/** A season of the school (GET /admin/temporadas: TemporadaRespuesta). */
export interface FakeSeason {
  id: string;
  anio: number;
  activa: boolean;
}

export type FakeSportsStatus = 'ACTIVO' | 'INACTIVO' | 'SUSPENDIDO';

/** The sports data of ONE athlete in ONE season (deportista_temporada). `version` is the per-row revision (a decimal string on the wire). */
export interface FakeSportsRow {
  id: string;
  deportistaId: string;
  temporadaId: string;
  categoria: string | null;
  rama: string | null;
  divisional: string | null;
  numeroCorredor: string | null;
  estadoDeportivo: FakeSportsStatus;
  version: number;
}

const ATHLETE_FIELDS = ['dni', 'nombre', 'apellido', 'cuil', 'fechaNacimiento', 'nacionalidad', 'domicilio', 'otrosDatosDomicilio', 'localidad', 'partido', 'codigoPostal', 'telefonoContacto', 'emailFederativo'];

/** The backend's EnmascaradoDni: only the last three digits are shown. */
const maskDni = (dni: string) => '•'.repeat(Math.max(dni.length - 3, 0)) + dni.slice(Math.max(dni.length - 3, 0));

/** DocumentoIdentidad.cuilValido: 11 digits and the check digit. */
function validCuil(raw: string): boolean {
  const cuil = raw.replace(/[.\-\s]/g, '');
  if (!/^[0-9]{11}$/.test(cuil)) return false;
  const weights = [5, 4, 3, 2, 7, 6, 5, 4, 3, 2];
  const sum = weights.reduce((total, w, i) => total + Number(cuil[i]) * w, 0);
  const rest = 11 - (sum % 11);
  return rest !== 10 && Number(cuil[10]) === (rest === 11 ? 0 : rest);
}

const FAKE_REQUIREMENTS = [
  'DEPORTISTA_ACTIVO', 'DATOS_PERSONALES', 'DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'LICENCIA_COMPETITIVA', 'PAGO_LICENCIA',
  'SOLICITUD_LICENCIA', 'APTO_FISICO', 'CERTIFICADO_WADA', 'RESPONSABLES', 'CORREO_FEDERATIVO',
];

/** AccionPresentacionApto (V38): one origin, one destination. */
const FAKE_APTO_TRANSITIONS: Record<string, { from: string; to: string }> = {
  MARCAR_LISTO: { from: 'PENDIENTE', to: 'LISTO_PARA_PRESENTAR' },
  VOLVER_A_PENDIENTE: { from: 'LISTO_PARA_PRESENTAR', to: 'PENDIENTE' },
  REGISTRAR_PRESENTACION: { from: 'LISTO_PARA_PRESENTAR', to: 'PRESENTADO' },
};

/** AccionLicencia: one origin, one destination; observing needs a reason. */
const FAKE_LICENSE_TRANSITIONS: Record<string, { from: string; to: string; observation: boolean }> = {
  SOLICITAR: { from: 'PENDIENTE', to: 'SOLICITADA', observation: false },
  APROBAR: { from: 'SOLICITADA', to: 'APROBADA', observation: false },
  OBSERVAR: { from: 'SOLICITADA', to: 'OBSERVADA', observation: true },
  REENVIAR_SOLICITUD: { from: 'OBSERVADA', to: 'SOLICITADA', observation: false },
};

/** AccionEmpadronamiento: one origin, one destination; two need the checklist and one needs an observation. */
const FAKE_TRANSITIONS: Record<string, { from: string; to: string; requirements: boolean; observation: boolean }> = {
  MARCAR_LISTO: { from: 'PENDIENTE', to: 'LISTO_PARA_PRESENTAR', requirements: true, observation: false },
  VOLVER_A_PENDIENTE: { from: 'LISTO_PARA_PRESENTAR', to: 'PENDIENTE', requirements: false, observation: false },
  REGISTRAR_PRESENTACION: { from: 'LISTO_PARA_PRESENTAR', to: 'PRESENTADO', requirements: true, observation: false },
  REGISTRAR_CONFIRMACION: { from: 'PRESENTADO', to: 'EMPADRONADO', requirements: false, observation: false },
  REGISTRAR_OBSERVACION: { from: 'PRESENTADO', to: 'OBSERVADO', requirements: false, observation: true },
  RETOMAR: { from: 'OBSERVADO', to: 'PENDIENTE', requirements: false, observation: false },
};

const DAY = 86_400_000;

export interface FakeTutor {
  id: string;
  nombre: string;
  apellido: string;
  parentesco: string | null;
  telefono: string | null;
  email: string | null;
}

export interface FakeCurrentSeason {
  anio: number;
  categoria: string | null;
  rama: string | null;
  divisional: string | null;
  numeroCorredor: string | null;
  estadoDeportivo: 'ACTIVO' | 'INACTIVO' | 'SUSPENDIDO';
}

const UUID_FORMAT = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export interface FakeAthlete {
  id: string;
  nombre: string;
  apellido: string;
  /** Stored by the server and available to ADMIN; the family list does NOT send it (only `edad`). Tests may force it in via `extra`. */
  fechaNacimiento?: string | null;
  /** What the server computes (backend `EdadDeportista`); null without a reliable birth date. The client shows it as is. */
  edad?: number | null;
  /** The current-season data the server returns in the sheet (null = no data). The season SELECTION is the backend's. */
  vigente?: FakeCurrentSeason | null;
  activo: boolean;
  /** Fields the REAL list never sends (DNI, address...): used to prove the client never renders what it does not need. */
  extra?: Record<string, unknown>;
}

interface PortalFamily {
  id: string;
  nombreReferencia: string | null;
  activa: boolean;
  tutores: FakeTutor[];
  /** athleteId -> link is ACTIVE. A revoked link keeps the athlete out of the family's list. */
  links: Map<string, boolean>;
}

export const VALID_TOTP = '123456';
export const FAKE_SECRET = 'JBSWY3DPEHPK3PXP';

type FakeSolicitudAdminDatos = {
  escuelaId?: string;
  datosDeclarados?: unknown;
  relacionDeclarada?: string;
  coincidencia?: unknown;
  otrasSolicitudesAbiertas?: unknown[];
};

type FakeSolicitudFamiliaLectura = {
  id: string;
  estado: string;
  version: string;
  creadaEn: string;
  actualizadaEn: string;
  nombre?: string;
  apellido?: string;
  dniEnmascarado?: string;
  motivoCodigo?: string;
  motivoDetalle?: string;
  relacionDeclarada?: string;
  telefonoContacto?: string;
};

/** U21-BIS C5-2/C5-4: one family request to correct an athlete or an adult, as the mock stores it (the proposal in clear). */
export interface FakeCorreccion {
  id: string;
  familiaId: string;
  /** Athlete requests only. */
  deportistaId?: string | undefined;
  /** Adult requests only (C5-4). */
  tutorId?: string | undefined;
  tipo: 'CORRECCION_IDENTIDAD' | 'CORRECCION_CONTACTO' | 'CORRECCION_IDENTIDAD_ADULTO';
  estado: 'PENDIENTE' | 'OBSERVADA' | 'APROBADA' | 'RECHAZADA' | 'CANCELADA';
  version: number;
  creadaEn: string;
  actualizadaEn: string;
  datos: Record<string, string>;
  motivoCodigo?: string | undefined;
  motivoDetalle?: string | undefined;
}

const CORRECTION_FIELDS = {
  CORRECCION_IDENTIDAD: ['nombre', 'apellido', 'dni', 'cuil', 'fechaNacimiento'],
  CORRECCION_CONTACTO: ['domicilio', 'otrosDatosDomicilio', 'localidad', 'partido', 'codigoPostal', 'telefonoContacto'],
  CORRECCION_IDENTIDAD_ADULTO: ['nombre', 'apellido', 'dni'],
};

export class FakeBackend {
  readonly requests: LoggedRequest[] = [];
  private users = new Map<string, FakeUser>();
  private session: { userId: string; pending: boolean } | null = null;
  private csrfToken: string | null = null;
  private overrides: { method: string; url: string; value: Override; once: boolean }[] = [];
  private holds: { method: string; url: string; deliver?: () => void }[] = [];
  private enrolledInFlight = new Set<string>();
  private families: FakeFamily[] = [];
  private adminAthletes: FakeAdminAthlete[] = [];
  private adminLinks: FakeAdminLink[] = [];
  private adminLinkVersions = new Map<string, number>();
  private responsables: FakeResponsable[] = [];
  /** U21-BIS C5-1: contact and address per athlete, with its revision. */
  contactEnabled = true;
  private contacts = new Map<string, { data: Record<string, string>; version: number }>();
  /** Mirrors `AUTOSERVICIO_CORRECCIONES_HABILITADO` (U21-BIS C5-2): off by default, like the real backend. */
  correctionsEnabled = false;
  readonly corrections: FakeCorreccion[] = [];
  private correctionKeys = new Map<string, { huella: string; status: number; body: { id: string; estado: string } }>();
  private altaEnabled = false;
  private altaKeys = new Map<string, { huella: string; id: string }>();
  private seasons: FakeSeason[] = [];
  private sportsRows: FakeSportsRow[] = [];
  /** The federation procedure (empadronamiento) and the current license of an athlete in a season, seeded by the tests (U22-5). */
  private enrollments: FakeEnrollment[] = [];
  private checklists = new Map<string, FakeChecklist>();
  private licenses: FakeLicense[] = [];
  private aptoPresentations = new Map<string, { id: string; estado: 'PENDIENTE' | 'LISTO_PARA_PRESENTAR' | 'PRESENTADO'; version: number; observacion: string | null; historial: { estadoAnterior: string | null; estadoNuevo: string; ocurridoEn: string; observacion: string | null }[] }>();
  /** Whether the athlete has a current approved certificate (what opening or advancing the presentation needs). */
  private aptoApproved = new Set<string>();
  /** The module flag as the family portal sees it (GET …/empadronamiento answers `habilitado`). */
  private familyEnrollmentEnabled = true;
  /**
   * What `GET /modulos` answers is derived from the switches of this fake. An entry here forces a module, for the ones whose
   * endpoints a test overrides instead of configuring; 'AUSENTE' leaves it out.
   */
  modules: Partial<Record<ModuleKey, ModuleState | 'AUSENTE'>> = {};
  private transfers = new Map<string, { id: string; version: number; fecha: string; estado: 'VIGENTE' | 'ANULADA' }[]>();
  private tariffs = new Map<string, { tipo: 'FEDERATIVA' | 'NACIONAL'; importe: string; version: number }[]>();
  private receipts = new Map<string, { athleteId: string; key: string; size: number; type: string }>();
  /** Receipts already backing a payment (a receipt supports one payment only). */
  private usedReceipts = new Set<string>();
  private invitations: FakeInvitation[] = [];
  private counter = 0;
  private solicitudesFamiliaDisponibles = false;
  private solicitudesFamilia = new Map<string, { familiaId: string; detalle: FakeSolicitudFamiliaLectura }>();
  private datosSolicitudesAdmin = new Map<string, FakeSolicitudAdminDatos>();
  private resultadosSolicitudesAdmin = new Map<string, { deportistaId: string; vinculoId: string }>();

  private dniDeclaradoSolicitud(id: string): string | null {
    const datos = this.datosSolicitudesAdmin.get(id)?.datosDeclarados;
    if (!datos || typeof datos !== 'object' || !('dni' in datos) || typeof datos.dni !== 'string') return null;
    return normalizeDni(datos.dni);
  }

  private coincidenciaSolicitud(id: string, familiaId: string) {
    const dni = this.dniDeclaradoSolicitud(id);
    const atleta = dni ? this.adminAthletes.find((a) => a.dni === dni) : undefined;
    if (!atleta) return null;
    const vinculos = this.adminLinks.filter((v) => v.athleteId === atleta.id);
    return { deportistaId: atleta.id, activo: atleta.activo, datos: this.athleteDetail(atleta),
      estadoVinculoPropio: vinculos.find((v) => v.familyId === familiaId)?.estado ?? null,
      otrasFamiliasVinculadas: vinculos.filter((v) => v.familyId !== familiaId && v.estado === 'ACTIVO').map((v) => v.familyId) };
  }

  private resolverSolicitudAdmin(id: string, escuela: string, body: unknown) {
    const invalida = () => this.error(400, 'SOLICITUD_INVALIDA');
    if (!body || typeof body !== 'object' || Array.isArray(body)) return invalida();
    const { accion, versionEsperada, deportistaId, motivoCodigo, motivoDetalle } = body as Record<string, unknown>;
    if (Object.keys(body).some((k) => !['accion', 'versionEsperada', 'deportistaId', 'motivoCodigo', 'motivoDetalle'].includes(k))
      || typeof versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(versionEsperada)
      || BigInt(versionEsperada) > 9223372036854775807n
      || (accion !== 'CREAR_Y_VINCULAR' && accion !== 'VINCULAR_EXISTENTE' && accion !== 'OBSERVAR' && accion !== 'RECHAZAR')) return invalida();
    const aprueba = accion === 'CREAR_Y_VINCULAR' || accion === 'VINCULAR_EXISTENTE';
    if (accion === 'VINCULAR_EXISTENTE' ? (typeof deportistaId !== 'string' || !UUID_FORMAT.test(deportistaId)) : deportistaId != null) return invalida();
    if (aprueba ? motivoCodigo != null : typeof motivoCodigo !== 'string' ||
      !['DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB'].includes(motivoCodigo)) return invalida();
    if (accion === 'OBSERVAR' ? (typeof motivoDetalle !== 'string' || !motivoDetalle.trim() || motivoDetalle.length > 500) : motivoDetalle != null) return invalida();

    const fila = this.solicitudesFamilia.get(id);
    if (!fila || !this.solicitudDeEscuela(id, escuela)) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
    if (BigInt(fila.detalle.version) !== BigInt(versionEsperada)) return this.error(409, 'EDICION_DESACTUALIZADA');
    const datos = this.datosSolicitudesAdmin.get(id)?.datosDeclarados;
    if (fila.detalle.estado !== 'PENDIENTE' || !datos) return this.error(409, 'ESTADO_INCOMPATIBLE');

    const { familiaId } = fila;
    let resultado: { deportistaId: string; vinculoId: string } | null = null;
    if (aprueba) {
      if (!this.portalFamilies.get(familiaId)?.activa || !this.families.find((f) => f.id === familiaId)?.activa) {
        return this.error(409, 'FAMILIA_INACTIVA');
      }
      let atleta: FakeAdminAthlete;
      if (accion === 'CREAR_Y_VINCULAR') {
        const alta = this.createAthlete(datos);
        if (alta.status !== 201) return alta.status === 400 ? this.error(409, 'DATOS_INCOMPLETOS') : alta;
        // Los endpoints C3 usan UUID reales también en las respuestas del doble.
        atleta = this.adminAthletes.at(-1)!;
        atleta.id = crypto.randomUUID();
      } else {
        const existente = this.adminAthletes.find((item) => item.id === deportistaId);
        if (!existente?.activo || existente.dni !== this.dniDeclaradoSolicitud(id)) {
          return this.error(409, 'COINCIDENCIA_NO_DISPONIBLE');
        }
        atleta = existente;
      }
      let vinculo = this.adminLinks.find((l) => l.familyId === familiaId && l.athleteId === atleta.id);
      if (vinculo && vinculo.estado !== 'ACTIVO') return this.error(409, 'VINCULO_PROPIO_INACTIVO');
      if (!vinculo) {
        const principal = !this.adminLinks.some((l) => l.athleteId === atleta.id && l.estado === 'ACTIVO' && l.esPrincipal);
        vinculo = this.addAdminLink(familiaId, atleta.id, { esPrincipal: principal });
      }
      if (!this.athletes.has(atleta.id)) {
        this.athletes.set(atleta.id, { id: atleta.id, nombre: atleta.nombre, apellido: atleta.apellido, activo: atleta.activo });
      }
      this.linkAthlete(familiaId, atleta.id);
      resultado = { deportistaId: atleta.id, vinculoId: vinculo.id };
      this.resultadosSolicitudesAdmin.set(id, resultado);
      this.datosSolicitudesAdmin.set(id, { escuelaId: escuela });
      this.solicitudesDni.delete(id);
    }

    const estado = aprueba ? 'APROBADA' : accion === 'OBSERVAR' ? 'OBSERVADA' : 'RECHAZADA';
    const version = (BigInt(versionEsperada) + 1n).toString();
    const actualizadaEn = new Date().toISOString();
    const { creadaEn } = fila.detalle;
    fila.detalle = aprueba ? { id, creadaEn, estado, version, actualizadaEn }
      : { ...fila.detalle, estado, version, actualizadaEn,
        motivoCodigo: typeof motivoCodigo === 'string' ? motivoCodigo : undefined,
        motivoDetalle: accion === 'OBSERVAR' && typeof motivoDetalle === 'string' ? motivoDetalle.trim() : undefined };
    return { status: 200, body: { id, estado, version, deportistaId: resultado?.deportistaId ?? null, vinculoId: resultado?.vinculoId ?? null } };
  }


  agregarSolicitudAdmin(familiaId: string, resumen: FakeSolicitudFamiliaLectura, datos: FakeSolicitudAdminDatos): this {
    this.agregarSolicitudFamilia(familiaId, resumen);
    this.datosSolicitudesAdmin.set(resumen.id, datos);
    return this;
  }

  private solicitudDeEscuela(id: string, escuelaId: string): boolean {
    return (this.datosSolicitudesAdmin.get(id)?.escuelaId ?? 'escuela-1') === escuelaId;
  }

  private solicitudesAdminRoute(method: string, path: string, params: URLSearchParams, current: FakeUser | undefined, body: unknown) {
    const ruta = /^\/admin\/solicitudes-familiares(?:\/([^/]+)(\/resolucion)?)?$/.exec(path);
    if (!ruta || (ruta[2] ? method !== 'post' : method !== 'get')) return null;
    if (!current || !this.session) return this.error(401, 'NO_AUTENTICADO');
    if (current.rol !== 'ADMIN' || this.session.pending) return this.error(403, 'ACCESO_DENEGADO');
    const id = ruta[1];
    const familiaId = params.get('familiaId');
    const estado = params.get('estado');
    const tipo = params.get('tipo');
    const pagina = Number(params.get('page') ?? 0);
    const tamanio = Number(params.get('size') ?? 20);
    if ((id && !UUID_FORMAT.test(id)) || (familiaId !== null && !UUID_FORMAT.test(familiaId))
      || (estado !== null && !['PENDIENTE', 'OBSERVADA', 'APROBADA', 'RECHAZADA', 'CANCELADA'].includes(estado))
      || (tipo !== null && tipo !== 'ALTA_DEPORTISTA' && tipo !== 'TODAS') || !Number.isSafeInteger(pagina) || pagina < 0
      || !Number.isSafeInteger(tamanio) || tamanio < 1 || tamanio > 100) return this.error(400, 'SOLICITUD_INVALIDA');
    if (!this.solicitudesFamiliaDisponibles) return this.error(503, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO');
    const escuela = this.identity(current, false).escuelaId;
    if (id && ruta[2]) return this.resolverSolicitudAdmin(id, escuela, body);
    const alcance = [...this.solicitudesFamilia.values()].filter((fila) =>
      this.solicitudDeEscuela(fila.detalle.id, escuela));
    const resumen = (fila: (typeof alcance)[number]) => {
      const { id, estado, version, creadaEn, actualizadaEn } = fila.detalle;
      return { id, estado, version, creadaEn, actualizadaEn, familiaId: fila.familiaId,
        familiaNombre: this.portalFamilies.get(fila.familiaId)?.nombreReferencia ?? 'Familia de prueba', tipo: 'ALTA_DEPORTISTA' };
    };
    if (id) {
      const fila = alcance.find((r) => r.detalle.id === id);
      if (!fila) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
      const admin = this.datosSolicitudesAdmin.get(id);
      return { status: 200, body: { solicitud: resumen(fila), datosDeclarados: admin?.datosDeclarados ?? null,
        relacionDeclarada: admin?.relacionDeclarada ?? fila.detalle.relacionDeclarada ?? null, motivoCodigo: fila.detalle.motivoCodigo ?? null,
        resultadoDeportistaId: this.resultadosSolicitudesAdmin.get(id)?.deportistaId ?? null,
        resultadoVinculoId: this.resultadosSolicitudesAdmin.get(id)?.vinculoId ?? null,
        coincidencia: admin?.coincidencia ?? this.coincidenciaSolicitud(id, fila.familiaId),
        otrasSolicitudesAbiertas: admin?.otrasSolicitudesAbiertas ?? [] } };
    }
    const base = alcance.filter((r) => familiaId === null || familiaId === r.familiaId);
    const filtradas = base.filter((r) => estado === null || estado === r.detalle.estado).map(resumen)
      .sort((a, b) => Date.parse(a.creadaEn) - Date.parse(b.creadaEn) || a.id.localeCompare(b.id));
    return { status: 200, body: { contenido: filtradas.slice(pagina * tamanio, (pagina + 1) * tamanio),
      pagina, tamanio, totalElementos: filtradas.length, pendientes: base.filter((r) => r.detalle.estado === 'PENDIENTE').length } };
  }

  private solicitudesDni = new Map<string, string>();
  private enviosSolicitudes = new Map<string, { familiaId: string; vence: number; huella: string; status: number; resultado: { id: string; estado: string } }>();

  private interpretarDatosSolicitud(input: Record<string, unknown>) {
    if (!input.datos || typeof input.datos !== 'object' || Array.isArray(input.datos)) return { error: this.error(400, 'SOLICITUD_INVALIDA') };
    const declarados = input.datos as Record<string, unknown>;
    if (Object.keys(declarados).some((k) => !ATHLETE_FIELDS.includes(k))
      || Object.values(declarados).some((v) => v !== null && typeof v !== 'string')) return { error: this.error(400, 'SOLICITUD_INVALIDA') };
    const valores = { ...EMPTY };
    for (const k of FIELDS) {
      const valor = declarados[k];
      if (typeof valor === 'string') valores[k] = valor;
    }
    const relacion = typeof input.relacionDeclarada === 'string' ? input.relacionDeclarada.trim() : '';
    if (!relacion || relacion.length > 100 || Object.keys(validate(valores)).length) return { error: this.error(400, 'VALIDACION') };
    const datos = toInput(valores);
    datos.dni = normalizeDni(datos.dni);
    if (datos.cuil) datos.cuil = normalizeCuil(datos.cuil);
    if (datos.emailFederativo) datos.emailFederativo = datos.emailFederativo.toLowerCase();
    return { datos, relacion };
  }

  /** Refleja alta y reenvío C3: clave por cuenta, cupos por familia y sin consultar deportistas. */
  private crearSolicitudFamilia(familiaId: string, usuarioId: string, clave: string | null, body: unknown) {
    if (!clave || !UUID_FORMAT.test(clave) || !body || typeof body !== 'object' || Array.isArray(body)) {
      return this.error(400, 'SOLICITUD_INVALIDA');
    }
    const input = body as Record<string, unknown>;
    if (Object.keys(input).some((k) => k !== 'datos' && k !== 'relacionDeclarada')) return this.error(400, 'SOLICITUD_INVALIDA');
    const valores = this.interpretarDatosSolicitud(input);
    if (valores.error) return valores.error;
    const { datos, relacion } = valores;
    const huella = JSON.stringify([datos, relacion]);
    const ahora = Date.now();
    const cuentaClave = JSON.stringify([familiaId, usuarioId, clave.toLowerCase()]);
    const respuesta = (status: number, resultado: { id: string; estado: string }) =>
      ({ status, body: resultado, ...(status === 201 ? { headers: { Location: '/api/familia/solicitudes/deportistas/' + resultado.id } } : {}) });
    const previo = this.enviosSolicitudes.get(cuentaClave);
    if (previo && ahora < previo.vence) {
      return previo.huella === huella ? respuesta(previo.status, previo.resultado) : this.error(409, 'OPERACION_NO_REPETIBLE');
    }
    const abiertas = [...this.solicitudesFamilia.entries()].filter(([, r]) =>
      r.familiaId === familiaId && (r.detalle.estado === 'PENDIENTE' || r.detalle.estado === 'OBSERVADA'));
    const anterior = abiertas.find(([id]) => this.solicitudesDni.get(id) === datos.dni);
    if ([...this.enviosSolicitudes.values()].filter((r) => r.familiaId === familiaId && r.vence > ahora).length >= 100) {
      return this.error(429, 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO');
    }
    if (!anterior && abiertas.length >= 5) return this.error(409, 'TOPE_SOLICITUDES_ALCANZADO');
    for (const [key, replay] of this.enviosSolicitudes) {
      if (replay.familiaId === familiaId && replay.vence <= ahora) this.enviosSolicitudes.delete(key);
    }
    const estado = anterior?.[1].detalle.estado ?? 'PENDIENTE';
    const id = anterior?.[0] ?? crypto.randomUUID();
    if (!anterior) {
      const creadaEn = new Date(ahora).toISOString();
      const { dni, cuil: _cuil, ...aprobadosParaLectura } = datos;
      void _cuil;
      this.agregarSolicitudFamilia(familiaId, { ...aprobadosParaLectura, dniEnmascarado: maskedDni(dni), id, estado, creadaEn,
        actualizadaEn: creadaEn, version: '0', relacionDeclarada: relacion });
      this.solicitudesDni.set(id, dni);
      this.datosSolicitudesAdmin.set(id, { datosDeclarados: datos, relacionDeclarada: relacion });
    }
    const status = anterior ? 200 : 201;
    const resultado = { id, estado };
    this.enviosSolicitudes.set(cuentaClave, { familiaId, huella, vence: ahora + 30 * 86_400_000, status, resultado });
    return respuesta(status, resultado);
  }


  /** Una escritura ajena e inexistente también comparten exactamente el mismo 404. */
  private cambiarSolicitudFamilia(familiaId: string, escuelaId: string, id: string, method: string, body: unknown, params: URLSearchParams) {
    const fallo = () => this.error(400, 'SOLICITUD_INVALIDA');
    const input = (body ?? {}) as Record<string, unknown>;
    let version: unknown;
    let nuevos: ReturnType<FakeBackend['interpretarDatosSolicitud']> | null = null;
    if (method === 'put') {
      if (!body || Array.isArray(body) || typeof body !== 'object'
        || Object.keys(input).some((k) => k !== 'datos' && k !== 'relacionDeclarada' && k !== 'versionEsperada')) return fallo();
      version = input.versionEsperada;
      nuevos = this.interpretarDatosSolicitud(input);
      if (nuevos.error) return nuevos.error;
    } else {
      version = params.get('versionEsperada');
    }
    if (typeof version !== 'string' || !/^[0-9]{1,19}$/.test(version) || BigInt(version) > 9223372036854775807n) return fallo();

    const existente = this.solicitudesFamilia.get(id);
    if (!existente || existente.familiaId !== familiaId || !this.solicitudDeEscuela(id, escuelaId)) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
    const anterior = existente.detalle;
    if (BigInt(anterior.version) !== BigInt(version)) return this.error(409, 'EDICION_DESACTUALIZADA');
    if (anterior.estado !== 'PENDIENTE' && anterior.estado !== 'OBSERVADA') return this.error(409, 'ESTADO_INCOMPATIBLE');
    const resumen = { id, version: (BigInt(version) + 1n).toString(), creadaEn: anterior.creadaEn, actualizadaEn: new Date().toISOString() };
    if (!nuevos?.datos) {
      this.agregarSolicitudFamilia(familiaId, { ...anterior, ...resumen, estado: 'CANCELADA', motivoCodigo: undefined, motivoDetalle: undefined });
      return { status: 204 };
    }
    const { dni, cuil: _cuil, ...visibles } = nuevos.datos;
    void _cuil;
    const duplicada = [...this.solicitudesFamilia.entries()].some(([otraId, r]) =>
      otraId !== id && r.familiaId === familiaId && (r.detalle.estado === 'PENDIENTE' || r.detalle.estado === 'OBSERVADA')
      && this.solicitudesDni.get(otraId) === dni);
    if (duplicada) return this.error(409, 'SOLICITUD_ABIERTA_DUPLICADA');
    const detalle = { ...resumen, ...visibles, estado: 'PENDIENTE', dniEnmascarado: maskedDni(dni), relacionDeclarada: nuevos.relacion };
    this.agregarSolicitudFamilia(familiaId, detalle);
    this.solicitudesDni.set(id, dni);
    this.datosSolicitudesAdmin.set(id, { ...this.datosSolicitudesAdmin.get(id), datosDeclarados: nuevos.datos, relacionDeclarada: nuevos.relacion });
    return { status: 200, body: detalle };
  }

  habilitarSolicitudesFamilia(): this {
    this.solicitudesFamiliaDisponibles = true;
    return this;
  }

  agregarSolicitudFamilia(familiaId: string, detalle: FakeSolicitudFamiliaLectura): this {
    if (!UUID_FORMAT.test(detalle.id) || !/^[0-9]{1,19}$/.test(detalle.version)) throw new Error('Fixture de solicitud inválido.');
    this.solicitudesFamilia.set(detalle.id, { familiaId, detalle });
    return this;
  }

  private portalFamilies = new Map<string, PortalFamily>();
  private athletes = new Map<string, FakeAthlete>();
  private documents = new Map<string, FakeDocument[]>();
  private pendingInbox: FakePendingDocument[] = [];
  private aptos: FakeApto[] = [];
  /** athleteId -> the seasons the family portal lists for that athlete (with the sports fields the allow-list must drop). */
  private familySeasons = new Map<string, { temporadaId: string; anio: number; temporadaActiva: boolean }[]>();
  private aptoKeys = new Map<string, { athleteId: string; scope: string; signature: string; size: number; type: string; docId: string }>();
  /** The multipart part names of every apto upload (for «only these fields were sent» assertions). */
  readonly aptoUploadParts: string[][] = [];
  private uploadKeys = new Map<string, { athleteId: string; tipo: string; size: number; type: string; documentId: string; replaces?: string }>();
  /** The bytes of a stored document, by document id (an upload stores what it received). */
  private documentFiles = new Map<string, { file: Blob; disposition: string | null }>();
  /** Every upload that reached the (mock) server, in order. */
  readonly documentUploads: FakeDocumentUpload[] = [];
  /** Every request for a document file that reached the (mock) server past CSRF and session, in order. */
  readonly documentDownloads: FakeDocumentDownload[] = [];
  /** Mirrors `DOCUMENTOS_CARGA_HABILITADA`: off by default, like the real backend. */
  documentUpload: { enabled: boolean; maxBytes: number } = { enabled: false, maxBytes: 5_000_000 };
  /** Mirrors `AUTOSERVICIO_PERFIL_HABILITADO` (U21-BIS C1): off by default, like the real backend. */
  profileSelfService: { enabled: boolean } = { enabled: false };
  /** Mirrors `AUTOSERVICIO_TUTORES_HABILITADO` and the cap (U21-BIS C2): off by default, like the real backend. */
  adultsSelfService: { enabled: boolean; cap: number } = { enabled: false, cap: 10 };
  private adults: FakeAdult[] = [];
  private adultKeys = new Map<string, { signature: string; id: string }>();
  private busyAdults = new Set<string>();
  private profiles = new Map<string, FakeProfile>();
  private peopleWithoutAccount: FakePerson[] = [];

  /** A person of the family that the club loaded and that has no account yet («¿Sos esta persona?»). */
  addPersonWithoutAccount(familyId: string, nombre: string, apellido: string, parentesco: string | null = null): FakePerson {
    const person: FakePerson = { tutorId: `per-${++this.counter}`, familyId, nombre, apellido, parentesco, version: 0, claimedBy: null };
    this.peopleWithoutAccount.push(person);
    return person;
  }


  /** An adult already loaded (by the club, by the family, with or without account). */
  addAdult(familyId: string, seed: FakeAdultSeed): FakeAdult {
    const adult: FakeAdult = {
      id: `adu-${++this.counter}`,
      familyId,
      dni: null,
      telefono: null,
      email: null,
      parentesco: null,
      estado: 'DECLARADO',
      motivoObservacion: null,
      origen: 'FAMILIA',
      ownerUserId: null,
      hasAccount: false,
      dniFrente: null,
      dniDorso: null,
      activo: true,
      declaradoEn: new Date(1_700_000_000_000 + this.counter * 60_000).toISOString(),
      ...seed,
      version: 0,
      order: this.counter,
    };
    this.adults.push(adult);
    return adult;
  }

  adultById(id: string): FakeAdult | undefined {
    return this.adults.find((a) => a.id === id);
  }

  /** What another process did to the adult meanwhile (a stale revision on the next save). */
  touchAdult(id: string): void {
    const adult = this.adultById(id);
    if (adult) adult.version += 1;
  }

  /** The next batch finds this adult locked by another operation (`OCUPADO`). */
  markAdultBusy(id: string): void {
    this.busyAdults.add(id);
  }

  /** The club verified the account's profile identity (name and DNI become read-only for the family). */
  userId(email: string): string {
    return this.users.get(email)!.id;
  }

  /** Seeds the own profile of an account of the first family, as «Mis datos» reads it. */
  setProfile(email: string, profile: Pick<FakeProfile, 'tutorId' | 'nombre' | 'apellido' | 'estado'>): this {
    this.profiles.set(this.userId(email), { familyId: 'familia-1', dni: null, telefono: null, email: null, parentesco: null, version: 0, ...profile });
    return this;
  }

  verifyProfileIdentity(userId: string): void {
    const profile = this.profiles.get(userId);
    if (profile) profile.estado = 'VERIFICADO';
  }

  /** The club observed the account's profile data (U21-BIS C2): the family sees the reason. */
  observeProfile(userId: string, motivo: string): void {
    const profile = this.profiles.get(userId);
    if (profile) Object.assign(profile, { estado: 'OBSERVADO', motivoObservacion: motivo });
  }

  /** The club approved a DNI image of the account's person: the identity is backed even though the data are not verified. */
  approveProfileDni(userId: string): void {
    const profile = this.profiles.get(userId);
    if (profile) profile.dniAprobado = true;
  }

  /** Sets what another process did to the profile meanwhile (a stale revision on the next save). */
  touchProfile(userId: string): void {
    const profile = this.profiles.get(userId);
    if (profile) profile.version += 1;
  }

  /** Mirrors `CUENTAS_GESTION_HABILITADA` (U21-BIS C0): off by default, like the real backend. */
  accountsManagement: { enabled: boolean } = { enabled: false };
  /** Mirrors FRONTEND_URL_BASE: when null the backend returns `enlaceRegistro: null`. */
  frontendBase: string | null = 'http://app.test';

  addUser(user: FakeUser): this {
    this.users.set(user.email, user);
    return this;
  }

  /** Simulates a session cookie already present in the browser (page reload / returning visitor). */
  signIn(email: string, pending = false): this {
    const user = this.users.get(email);
    if (!user) throw new Error(`Unknown fake user ${email}`);
    this.session = { userId: user.id, pending };
    return this;
  }

  /** Names only: active tutors, and active athletes with an active link, in the backend order (surname, name). */
  private familyMembers(family: FakeFamily) {
    const names = (people: { nombre: string; apellido: string }[]) =>
      people.map(({ nombre, apellido }) => ({ nombre, apellido })).sort((a, b) => a.apellido.localeCompare(b.apellido) || a.nombre.localeCompare(b.nombre));
    const linked = this.adminLinks.filter((l) => l.familyId === family.id && l.estado === 'ACTIVO').map((l) => l.athleteId);
    return { tutores: names(family.tutores.filter((t) => t.activo)), deportistas: names(this.adminAthletes.filter((a) => a.activo && linked.includes(a.id))) };
  }

  addFamily(nombreReferencia: string, extra: Partial<Omit<FakeFamily, 'id' | 'nombreReferencia'>> = {}): FakeFamily {
    const family: FakeFamily = {
      id: `fam-${++this.counter}`,
      nombreReferencia,
      activa: true,
      cantidadTutores: 0,
      cantidadDeportistasActivos: 0,
      tutores: [],
      version: 0,
      ...extra,
    };
    this.families.push(family);
    return family;
  }

  /** Inserts an invitation in the given state and returns its (plaintext) token, as the link would carry it. */
  seedInvitation(options: { status: FakeInvitationStatus; family?: string; email?: string | null; person?: 'PENDIENTE' | 'ASOCIADA' | 'NO_ASOCIADA' }): string {
    const family = this.families.find((f) => f.nombreReferencia === options.family) ?? this.addFamily(options.family ?? `Familia ${this.counter + 1}`);
    const now = Date.now();
    const invitation: FakeInvitation = {
      id: `inv-${++this.counter}`,
      token: `tok-${this.counter}-${'x'.repeat(20)}`,
      familyId: family.id,
      emailSugerido: options.email ?? null,
      creadoEn: new Date(now - 3 * DAY).toISOString(),
      expiraEn: new Date(now + 4 * DAY).toISOString(),
      usadoEn: null,
      revocadaEn: null,
    };
    if (options.status === 'EXPIRADA') invitation.expiraEn = new Date(now - DAY).toISOString();
    if (options.status === 'USADA') invitation.usadoEn = new Date(now - DAY).toISOString();
    if (options.status === 'REVOCADA') invitation.revocadaEn = new Date(now - DAY).toISOString();
    if (options.person) invitation.asociacionDePersona = options.person;
    this.invitations.push(invitation);
    return invitation.token;
  }

  statusOfToken(token: string): FakeInvitationStatus | undefined {
    const invitation = this.invitations.find((i) => i.token === token);
    return invitation ? this.statusOf(invitation) : undefined;
  }

  invitationId(token: string): string {
    const invitation = this.invitations.find((i) => i.token === token);
    if (!invitation) throw new Error('Unknown invitation token');
    return invitation.id;
  }

  hasUser(email: string): boolean {
    return this.users.has(email);
  }

  private statusOf(i: FakeInvitation): FakeInvitationStatus {
    if (i.usadoEn) return 'USADA';
    if (i.revocadaEn) return 'REVOCADA';
    return new Date(i.expiraEn).getTime() <= Date.now() ? 'EXPIRADA' : 'PENDIENTE';
  }

  private view(i: FakeInvitation) {
    const family = this.families.find((f) => f.id === i.familyId)!;
    return {
      id: i.id,
      familia: family,
      emailSugerido: i.emailSugerido,
      estado: this.statusOf(i),
      creadoEn: i.creadoEn,
      expiraEn: i.expiraEn,
      usadoEn: i.usadoEn,
      revocadaEn: i.revocadaEn,
      asociacionDePersona: i.asociacionDePersona ?? null,
    };
  }

  /** Another administrator changes the family: the revision moves on, exactly as the real backend would. */
  changeFamilyBehindTheScenes(id: string, change: { nombreReferencia?: string; activa?: boolean }): void {
    const family = this.families.find((f) => f.id === id);
    if (!family) throw new Error(`Unknown fake family ${id}`);
    Object.assign(family, change);
    family.version += 1;
  }

  familyVersion(id: string): string {
    return String(this.families.find((f) => f.id === id)?.version);
  }

  /**
   * Mirrors PUT /admin/familias/{id} (FamiliaActualizacion) and POST .../activar|desactivar (FamiliaVersionEsperada):
   * bean validation first (400), then 404, then the revision (409 EDICION_DESACTUALIZADA, even when the value already
   * matches), then a no-op (same revision) or a change (revision + 1).
   */
  private writeFamily(id: string, status: 'activar' | 'desactivar' | undefined, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = status ? ['versionEsperada'] : ['nombreReferencia', 'versionEsperada'];
    if (Object.keys(input).some((k) => !allowed.includes(k))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const bad = { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    if (input.versionEsperada === undefined || input.versionEsperada === null) return bad;
    if (typeof input.versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(input.versionEsperada)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const name = typeof input.nombreReferencia === 'string' ? input.nombreReferencia.trim() : '';
    if (!status && (name === '' || name.length > 150)) return bad;
    const family = this.families.find((f) => f.id === id);
    if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
    if (String(family.version) !== input.versionEsperada) {
      return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    }
    if (status) {
      const target = status === 'activar';
      if (family.activa !== target) {
        family.activa = target;
        family.version += 1;
        if (!target) this.closeOpen((r) => r.familyId === family.id, 'FAMILIA_INACTIVA');
      }
    } else if (family.nombreReferencia !== name) {
      family.nombreReferencia = name;
      family.version += 1;
    }
    return { status: 200, body: this.familyDetail(family) };
  }

  /** The backend's TutorResumen: masked DNI, no revision. */
  private tutorSummary(t: FakeAdminTutor, familiaId: string) {
    return { id: t.id, familiaId, nombre: t.nombre, apellido: t.apellido, dniEnmascarado: t.dniEnmascarado, telefono: t.telefono, email: t.email, parentesco: t.parentesco, activo: t.activo };
  }

  /** The backend's TutorRespuesta: FULL DNI and the revision (decimal string). */
  private tutorFull(t: FakeAdminTutor, familiaId: string) {
    return { id: t.id, familiaId, nombre: t.nombre, apellido: t.apellido, dni: t.dni ?? null, telefono: t.telefono, email: t.email, parentesco: t.parentesco, activo: t.activo, version: String(t.version ?? 0), // Like the backend, always present: a tutor without a seeded state is one the club loaded (VERIFICADO, ADMIN).
      verificacion: t.verificacion ?? 'VERIFICADO', motivoObservacion: t.motivoObservacion ?? null, origen: t.origen ?? (t.verificacion ? 'FAMILIA' : 'ADMIN') };
  }

  private findTutor(id: string): { tutor: FakeAdminTutor; family: FakeFamily } | undefined {
    for (const family of this.families) {
      const tutor = family.tutores.find((t) => t.id === id);
      if (tutor) return { tutor, family };
    }
    return undefined;
  }

  /** What really happened on the server although the client never saw the answer (a lost response): the tutor exists, nothing else moved. */
  addTutorBehindTheScenes(familyId: string, data: { nombre: string; apellido: string; dni?: string }): FakeAdminTutor {
    const family = this.families.find((f) => f.id === familyId);
    if (!family) throw new Error(`Unknown fake family ${familyId}`);
    const dni = data.dni ?? null;
    const tutor: FakeAdminTutor = {
      id: `t-${++this.counter}`,
      nombre: data.nombre,
      apellido: data.apellido,
      dni,
      dniEnmascarado: dni ? `${'•'.repeat(Math.max(0, dni.length - 3))}${dni.slice(-3)}` : null,
      telefono: null,
      email: null,
      parentesco: null,
      activo: true,
      version: 0,
    };
    family.tutores.push(tutor);
    return tutor;
  }

  /**
   * Mirrors POST /admin/familias/{id}/tutores (TutorSolicitud): bean validation first (400), then 404, then FAMILIA_INACTIVA
   * (before the revision), then the family revision (409 EDICION_DESACTUALIZADA), then the write. Creating a tutor does NOT
   * move the family revision, exactly like the backend: a blind retry after a lost answer would create a SECOND tutor.
   */
  private createTutor(familyId: string, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = ['nombre', 'apellido', 'dni', 'telefono', 'email', 'parentesco', 'versionFamiliaEsperada'];
    if (Object.keys(input).some((k) => !allowed.includes(k))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const bad = { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    const revision = input.versionFamiliaEsperada;
    if (revision === undefined || revision === null) return bad;
    if (typeof revision !== 'string' || !/^[0-9]{1,19}$/.test(revision)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const text = (v: unknown) => (typeof v === 'string' ? v.trim() : '');
    const optional = (v: unknown) => (text(v) === '' ? null : text(v));
    const nombre = text(input.nombre);
    const apellido = text(input.apellido);
    const dniRaw = optional(input.dni);
    const dni = dniRaw === null ? null : dniRaw.replace(/[.\s]/g, '');
    if (nombre === '' || apellido === '' || nombre.length > 100 || apellido.length > 100) return bad;
    if (dniRaw !== null && (dniRaw.length > 20 || !/^[0-9]{7,9}$/.test(dni as string))) return bad;
    const email = optional(input.email);
    if (email !== null && (email.length > 180 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email))) return bad;
    if ((optional(input.telefono)?.length ?? 0) > 40 || (optional(input.parentesco)?.length ?? 0) > 40) return bad;
    const family = this.families.find((f) => f.id === familyId);
    if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
    if (!family.activa) return this.error(409, 'FAMILIA_INACTIVA', 'La familia esta inactiva. Reactivala para realizar esta operacion.');
    if (String(family.version) !== revision) {
      return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    }
    const tutor = this.addTutorBehindTheScenes(familyId, { nombre, apellido, ...(dni ? { dni } : {}) });
    tutor.telefono = optional(input.telefono);
    tutor.email = email === null ? null : email.toLowerCase();
    tutor.parentesco = optional(input.parentesco);
    return { status: 201, body: this.tutorFull(tutor, familyId) };
  }

  /** Another administrator edits the tutor while this one is editing: the tutor revision moves, the family revision does not. */
  changeTutorBehindTheScenes(id: string, change: { nombre?: string; apellido?: string; dni?: string | null; telefono?: string | null; email?: string | null; parentesco?: string | null }): void {
    const found = this.findTutor(id);
    if (!found) throw new Error(`Unknown fake tutor ${id}`);
    const { dni, ...rest } = change;
    Object.assign(found.tutor, rest);
    if (dni !== undefined) {
      found.tutor.dni = dni;
      found.tutor.dniEnmascarado = dni ? `${'•'.repeat(Math.max(0, dni.length - 3))}${dni.slice(-3)}` : null;
    }
    found.tutor.version = (found.tutor.version ?? 0) + 1;
  }

  tutorVersion(id: string): string {
    return String(this.findTutor(id)?.tutor.version ?? 0);
  }

  /**
   * Mirrors PUT /admin/tutores/{id} (TutorActualizacion, a COMPLETE replacement): bean validation first (400, both revisions are
   * required), then 404, then FAMILIA_INACTIVA (before the revisions), then the family revision and the tutor revision (one 409
   * EDICION_DESACTUALIZADA for both, even when the data is equal), then the write. Without changes it answers 200 without writing
   * and without moving the revision. Editing a tutor does NOT move the family revision.
   */
  private updateTutor(id: string, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = ['nombre', 'apellido', 'dni', 'telefono', 'email', 'parentesco', 'versionEsperada', 'versionFamiliaEsperada'];
    if (Object.keys(input).some((k) => !allowed.includes(k))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const bad = { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    for (const key of ['versionEsperada', 'versionFamiliaEsperada']) {
      const revision = input[key];
      if (revision === undefined || revision === null) return bad;
      if (typeof revision !== 'string' || !/^[0-9]{1,19}$/.test(revision)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    }
    const text = (v: unknown) => (typeof v === 'string' ? v.trim() : '');
    const optional = (v: unknown) => (text(v) === '' ? null : text(v));
    const nombre = text(input.nombre);
    const apellido = text(input.apellido);
    const dniRaw = optional(input.dni);
    const dni = dniRaw === null ? null : dniRaw.replace(/[.\s]/g, '');
    if (nombre === '' || apellido === '' || nombre.length > 100 || apellido.length > 100) return bad;
    if (dniRaw !== null && (dniRaw.length > 20 || !/^[0-9]{7,9}$/.test(dni as string))) return bad;
    const emailRaw = optional(input.email);
    if (emailRaw !== null && (emailRaw.length > 180 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(emailRaw))) return bad;
    const telefono = optional(input.telefono);
    const parentesco = optional(input.parentesco);
    if ((telefono?.length ?? 0) > 40 || (parentesco?.length ?? 0) > 40) return bad;
    const found = this.findTutor(id);
    if (!found) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.');
    const { tutor, family } = found;
    if (!family.activa) return this.error(409, 'FAMILIA_INACTIVA', 'La familia esta inactiva. Reactivala para realizar esta operacion.');
    const stale = () => this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    if (String(family.version) !== input.versionFamiliaEsperada) return stale();
    if (String(tutor.version ?? 0) !== input.versionEsperada) return stale();
    const email = emailRaw === null ? null : emailRaw.toLowerCase();
    const changed = tutor.nombre !== nombre || tutor.apellido !== apellido || (tutor.dni ?? null) !== dni || tutor.telefono !== telefono || tutor.email !== email || tutor.parentesco !== parentesco;
    if (changed) {
      Object.assign(tutor, { nombre, apellido, telefono, email, parentesco });
      tutor.dni = dni;
      tutor.dniEnmascarado = dni ? `${'•'.repeat(Math.max(0, dni.length - 3))}${dni.slice(-3)}` : null;
      tutor.version = (tutor.version ?? 0) + 1;
    }
    return { status: 200, body: this.tutorFull(tutor, family.id) };
  }


  /** An athlete that already exists in the school (GET/POST /admin/deportistas see it). */
  private preparations = new Map<string, Record<string, unknown>>();

  /** MOCK of U22-8: the package the server would calculate, with an open-submission machine like the real one. */
  setPreparation(athleteId: string, seasonId: string, procedure: string, data: Record<string, unknown>): void {
    this.preparations.set(`${athleteId}:${seasonId}:${procedure}`, data);
  }

  preparationOf(athleteId: string, seasonId: string, procedure: string): Record<string, unknown> | undefined {
    return this.preparations.get(`${athleteId}:${seasonId}:${procedure}`);
  }

  private preparationRoute(method: string, key: string, action: string, body: unknown) {
    const preparation = this.preparations.get(key);
    if (!preparation) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (method === 'get') return { status: 200, body: structuredClone(preparation) };
    const input = (typeof body === 'string' ? JSON.parse(body) : body) as Record<string, string>;
    const now = '2026-12-12T12:00:00Z';
    if (action === '/envios') {
      if (input.huella !== preparation.huella) return this.error(409, 'PREPARACION_DESACTUALIZADA', 'Cambió.');
      preparation.envio = { id: 'envio-1', estado: 'EN_ENVIO', version: '0', iniciadoEn: now, actualizadoEn: now, observacionInicio: input.observacion ?? null, datosCambiados: false };
      return { status: 201, body: structuredClone(preparation) };
    }
    const submission = preparation.envio as Record<string, unknown>;
    if (input.versionEsperada !== submission.version) return this.error(409, 'EDICION_DESACTUALIZADA', 'Cambió.');
    preparation.envio = { ...submission, estado: input.resultado, version: String(Number(submission.version) + 1), observacionResolucion: input.observacion ?? null };
    if (input.resultado === 'CONFIRMADO') preparation.estadoTramite = 'PRESENTADO';
    return { status: 200, body: structuredClone(preparation) };
  }

  addAdminAthlete(data: Partial<Omit<FakeAdminAthlete, 'id' | 'version'>> & { nombre: string; apellido: string; dni: string }): FakeAdminAthlete {
    const athlete: FakeAdminAthlete = {
      id: `dep-${++this.counter}`,
      cuil: null,
      fechaNacimiento: null,
      nacionalidad: null,
      domicilio: null,
      otrosDatosDomicilio: null,
      localidad: null,
      partido: null,
      codigoPostal: null,
      telefonoContacto: null,
      emailFederativo: null,
      activo: true,
      version: 0,
      ...data,
    };
    this.adminAthletes.push(athlete);
    return athlete;
  }

  /** What really happened on the server although the client never saw the answer (a lost response): the athlete exists. */
  addAdminAthleteBehindTheScenes(data: { nombre: string; apellido: string; dni: string }): FakeAdminAthlete {
    return this.addAdminAthlete(data);
  }

  adminAthleteCount(): number {
    return this.adminAthletes.length;
  }

  private athleteDetail(a: FakeAdminAthlete) {
    const { version, ...rest } = a;
    return { ...rest, version: String(version) };
  }

  /**
   * Mirrors POST /admin/deportistas (DeportistaSolicitud): any other property -> 400 SOLICITUD_INVALIDA, bean validation (400
   * VALIDACION), then DNI_DUPLICADO (active holder) / DNI_RESERVADO_POR_INACTIVO (inactive holder: the unique index is not
   * partial), then CUIL_DUPLICADO. No revision travels: a new athlete has none. Blank optionals become null, e-mail lowercase.
   */
  private createAthlete(body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (Object.keys(input).some((k) => !ATHLETE_FIELDS.includes(k))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const bad = { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    const text = (v: unknown) => (typeof v === 'string' ? v.trim() : '');
    const optional = (v: unknown) => (text(v) === '' ? null : text(v));
    const dniRaw = text(input.dni);
    const dni = dniRaw.replace(/[.\s]/g, '');
    const nombre = text(input.nombre);
    const apellido = text(input.apellido);
    if (dniRaw === '' || dniRaw.length > 20 || !/^[0-9]{7,9}$/.test(dni) || nombre === '' || apellido === '' || nombre.length > 100 || apellido.length > 100) return bad;
    const cuilRaw = optional(input.cuil);
    if (cuilRaw !== null && (cuilRaw.length > 20 || !validCuil(cuilRaw))) return bad;
    const birth = optional(input.fechaNacimiento);
    if (birth !== null && (!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(birth) || birth >= new Date().toISOString().slice(0, 10))) return bad;
    const limits: Record<string, number> = { nacionalidad: 80, domicilio: 180, otrosDatosDomicilio: 250, localidad: 100, partido: 100, codigoPostal: 15, telefonoContacto: 40 };
    for (const [field, max] of Object.entries(limits)) if ((optional(input[field])?.length ?? 0) > max) return bad;
    const email = optional(input.emailFederativo);
    if (email !== null && (email.length > 180 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email))) return bad;
    const holder = this.adminAthletes.find((a) => a.dni === dni);
    if (holder) return holder.activo ? this.error(409, 'DNI_DUPLICADO', 'Ya existe un deportista con ese DNI.') : this.error(409, 'DNI_RESERVADO_POR_INACTIVO', 'Ya existe un deportista inactivo con ese DNI.');
    const cuil = cuilRaw === null ? null : cuilRaw.replace(/[.\-\s]/g, '');
    if (cuil !== null && this.adminAthletes.some((a) => a.cuil === cuil)) return this.error(409, 'CUIL_DUPLICADO', 'Ya existe un deportista con ese CUIL.');
    const athlete = this.addAdminAthlete({
      dni,
      nombre,
      apellido,
      cuil,
      fechaNacimiento: birth,
      nacionalidad: optional(input.nacionalidad),
      domicilio: optional(input.domicilio),
      otrosDatosDomicilio: optional(input.otrosDatosDomicilio),
      localidad: optional(input.localidad),
      partido: optional(input.partido),
      codigoPostal: optional(input.codigoPostal),
      telefonoContacto: optional(input.telefonoContacto),
      emailFederativo: email === null ? null : email.toLowerCase(),
    });
    return { status: 201, body: this.athleteDetail(athlete) };
  }

  /** Another administrator edits the athlete while this one is editing: the revision moves on, as the real backend would. */
  changeAdminAthleteBehindTheScenes(id: string, change: Partial<Omit<FakeAdminAthlete, 'id' | 'version'>>): void {
    const athlete = this.adminAthletes.find((a) => a.id === id);
    if (!athlete) throw new Error(`Unknown fake athlete ${id}`);
    Object.assign(athlete, change);
    athlete.version += 1;
  }

  adminAthleteVersion(id: string): string {
    return String(this.adminAthletes.find((a) => a.id === id)?.version);
  }

  adminAthlete(id: string): FakeAdminAthlete | undefined {
    return this.adminAthletes.find((a) => a.id === id);
  }

  /** A season of the school, seeded directly (the screens create them through POST /admin/temporadas, FE-05/U14). */
  addSeason(anio: number, activa = false): FakeSeason {
    const season: FakeSeason = { id: `temp-${++this.counter}`, anio, activa };
    this.seasons.push(season);
    return season;
  }

  /** Seeds the procedure and license of an athlete in a season (the athlete must have sports data in it to appear in the panel). */
  setEnrollment(data: Pick<FakeEnrollment, 'deportistaId' | 'temporadaId'> & Partial<FakeEnrollment>): void {
    this.enrollments = this.enrollments.filter((e) => !(e.deportistaId === data.deportistaId && e.temporadaId === data.temporadaId));
    this.enrollments.push({
      estado: null, licenciaTipo: null, cambioDeLicenciaEnCurso: false, version: 0, observacion: null, fechaPresentacion: null,
      fechaConfirmacion: null, historial: [], ...data,
    });
  }

  /** Seeds the checklist an athlete has in a season (`completo` is derived from the requirements when not given). */
  setChecklist(deportistaId: string, temporadaId: string, data: Partial<FakeChecklist> & { requisitos?: FakeChecklist['requisitos'] } = {}): void {
    const requisitos = data.requisitos ?? FAKE_REQUIREMENTS.map((codigo) => ({ codigo, estado: 'CUMPLIDO', detalle: [] as string[] }));
    const completo = data.completo ?? requisitos.every((r) => r.estado === 'CUMPLIDO' || r.estado === 'NO_APLICA');
    this.checklists.set(`${deportistaId}:${temporadaId}`, { avisos: [], desactualizado: false, incidencia: false, ...data, requisitos, completo });
  }

  /** Seeds a license (the athlete must exist). The panel and the ficha follow the current one through the enrollment summary. */
  addLicense(data: Pick<FakeLicense, 'deportistaId' | 'temporadaId'> & Partial<FakeLicense>): FakeLicense {
    const tipo = data.tipo ?? 'FEDERATIVA';
    const license: FakeLicense = {
      id: `lic-${++this.counter}`, tipo, estado: 'PENDIENTE', situacion: 'VIGENTE', reemplazaA: null, importe: tipo === 'FEDERATIVA' ? '15000.00' : '42000.50',
      pagoFecha: null, version: 0, observacion: null,
      historial: [{ estadoAnterior: null, estadoNuevo: data.estado ?? 'PENDIENTE', situacionAnterior: null, situacionNueva: data.situacion ?? 'VIGENTE', ocurridoEn: '2026-12-01T10:00:00Z', observacion: null }],
      ...data,
    };
    this.licenses.push(license);
    this.syncLicenseSummary(data.deportistaId, data.temporadaId);
    return license;
  }

  /** Seeds an open presentation of the apto (pending unless told otherwise). */
  addAptoPresentation(athleteId: string, seasonId: string, estado: 'PENDIENTE' | 'LISTO_PARA_PRESENTAR' | 'PRESENTADO' = 'PENDIENTE'): void {
    this.aptoPresentations.set(`${athleteId}:${seasonId}`, { id: `ap-${++this.counter}`, estado, version: 0, observacion: null, historial: [{ estadoAnterior: null, estadoNuevo: estado, ocurridoEn: '2026-12-01T10:00:00Z', observacion: null }] });
  }

  /** Switches the module off or on for the family portal. */
  setFamilyEnrollmentEnabled(enabled: boolean): this {
    this.familyEnrollmentEnabled = enabled;
    return this;
  }

  /** Marks the athlete as having a current approved certificate. */
  approveApto(athleteId: string, approved = true): void {
    if (approved) this.aptoApproved.add(athleteId);
    else this.aptoApproved.delete(athleteId);
  }

  aptoPresentationOf(athleteId: string, seasonId: string) {
    return this.aptoPresentations.get(`${athleteId}:${seasonId}`);
  }

  private presentationView(athleteId: string, seasonId: string) {
    const p = this.aptoPresentations.get(`${athleteId}:${seasonId}`)!;
    const prepared = p.estado !== 'PENDIENTE';
    return {
      id: p.id, deportistaId: athleteId, temporadaId: seasonId, estado: p.estado, version: String(p.version), documentoId: prepared ? 'doc-1' : null,
      fechaEmision: prepared ? '2026-10-01' : null, medicoNombre: prepared ? 'Dra. Prueba' : null, medicoMatricula: prepared ? 'MP-123' : null, observacion: p.observacion,
      fechaPresentacion: p.estado === 'PRESENTADO' ? '2026-12-11T12:00:00Z' : null, presentadoPor: null, creadoEn: '2026-12-01T10:00:00Z', actualizadoEn: '2026-12-01T10:00:00Z',
      historial: p.historial.map((h) => ({ ...h, documentoId: null, actorId: 'u-admin' })),
    };
  }

  /** Mirrors the apto presentation routes (U22-4): open needs a confirmed enrollment and an approved certificate, transitions follow V38 with a revision check. */
  private aptoPresentationRoute(method: string, athleteId: string, seasonId: string, tail: string, body: unknown) {
    const athlete = this.adminAthletes.find((a) => a.id === athleteId);
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (!this.seasons.some((s) => s.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const key = `${athleteId}:${seasonId}`;
    const current = this.aptoPresentations.get(key);
    if (tail === '' && method === 'get') return current ? { status: 200, body: this.presentationView(athleteId, seasonId) } : this.error(404, 'PRESENTACION_APTO_NO_ENCONTRADA', 'No existe.');
    const confirmed = this.enrollmentOf(athleteId, seasonId)?.estado === 'EMPADRONADO';
    if (tail === '' && method === 'post') {
      if (!athlete.activo) return this.error(409, 'DEPORTISTA_INACTIVO', 'Inactivo.');
      if (current) return this.error(409, 'PRESENTACION_APTO_YA_ABIERTA', 'Ya abierta.');
      if (!confirmed) return this.error(409, 'EMPADRONAMIENTO_NO_CONFIRMADO', 'No confirmado.');
      if (!this.aptoApproved.has(athleteId)) return this.error(409, 'APTO_NO_VIGENTE_APROBADO', 'Sin apto aprobado.');
      this.addAptoPresentation(athleteId, seasonId);
      return { status: 201, body: this.presentationView(athleteId, seasonId) };
    }
    if (tail !== '/transicion' || method !== 'post') return this.error(404, 'NO_ENCONTRADO', 'No existe.');
    if (!current) return this.error(404, 'PRESENTACION_APTO_NO_ENCONTRADA', 'No existe.');
    const request = (body ?? {}) as { accion?: string; versionEsperada?: string; observacion?: string };
    const rule = FAKE_APTO_TRANSITIONS[request.accion ?? ''];
    if (!rule || typeof request.versionEsperada !== 'string' || !/^(0|[1-9][0-9]{0,17})$/.test(request.versionEsperada)) return this.error(400, 'VALIDACION', 'La solicitud no es válida.');
    if (request.versionEsperada !== String(current.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'La presentación cambió.');
    if (rule.from !== current.estado) return this.error(409, 'TRANSICION_NO_PERMITIDA', 'No se puede.');
    if (rule.to !== 'PENDIENTE') {
      if (!athlete.activo) return this.error(409, 'DEPORTISTA_INACTIVO', 'Inactivo.');
      if (!confirmed) return this.error(409, 'EMPADRONAMIENTO_NO_CONFIRMADO', 'No confirmado.');
      if (!this.aptoApproved.has(athleteId)) return this.error(409, 'APTO_NO_VIGENTE_APROBADO', 'Sin apto aprobado.');
    }
    const observation = (request.observacion ?? '').trim() || null;
    current.historial.push({ estadoAnterior: current.estado, estadoNuevo: rule.to, ocurridoEn: '2026-12-11T13:00:00Z', observacion: observation });
    current.estado = rule.to as typeof current.estado;
    current.observacion = observation;
    current.version += 1;
    return { status: 200, body: this.presentationView(athleteId, seasonId) };
  }

  /** The id of the current transfer mark of a license (to address its annulment). */
  transferIdOf(licenseId: string): string {
    return (this.transfers.get(licenseId) ?? []).find((m) => m.estado === 'VIGENTE')?.id ?? '';
  }

  /** Seeds a current transfer mark on a license (it must have its payment). */
  addTransfer(licenseId: string, fecha = '2026-12-05'): string {
    const id = `tr-${++this.counter}`;
    const marks = this.transfers.get(licenseId) ?? [];
    marks.push({ id, version: 0, fecha, estado: 'VIGENTE' });
    this.transfers.set(licenseId, marks);
    return id;
  }

  /**
   * Mirrors GET …/transferencias-federacion: one row per license that was paid or is current/pending replacement, totals counted
   * once; an unpaid license in a pending replacement is listed but not added to «pendienteCobro»: its amount is «pendienteCambio».
   */
  private transferSummary(seasonId: string) {
    const money = (n: number) => n.toFixed(2);
    const rows = this.licenses
      .filter((l) => l.temporadaId === seasonId && (l.pagoFecha !== null || l.situacion === 'VIGENTE' || l.situacion === 'PENDIENTE_REEMPLAZO'))
      .map((l) => {
        const athlete = this.adminAthletes.find((a) => a.id === l.deportistaId);
        const mark = (this.transfers.get(l.id) ?? []).find((m) => m.estado === 'VIGENTE');
        const estado = l.pagoFecha === null ? 'COBRO_PENDIENTE' : mark ? 'TRANSFERIDA' : 'TRANSFERENCIA_PENDIENTE';
        return {
          licenciaId: l.id, deportistaId: l.deportistaId, nombre: athlete?.nombre ?? '', apellido: athlete?.apellido ?? '', tipo: l.tipo, situacion: l.situacion,
          importe: l.importe, estado, fechaPago: l.pagoFecha, transferenciaId: mark?.id ?? null, fechaTransferencia: mark?.fecha ?? null,
          version: mark ? String(mark.version) : null, amount: Number(l.importe),
        };
      })
      .sort((a, b) => a.apellido.localeCompare(b.apellido) || a.nombre.localeCompare(b.nombre));
    const sum = (pick: (r: (typeof rows)[number]) => boolean) => rows.filter(pick).reduce((total, r) => total + r.amount, 0);
    const paid = sum((r) => r.estado !== 'COBRO_PENDIENTE');
    const transferred = sum((r) => r.estado === 'TRANSFERIDA');
    return {
      temporadaId: seasonId, recaudado: money(paid), pendienteCobro: money(sum((r) => r.estado === 'COBRO_PENDIENTE' && r.situacion !== 'PENDIENTE_REEMPLAZO')),
      pendienteCambio: money(sum((r) => r.estado === 'COBRO_PENDIENTE' && r.situacion === 'PENDIENTE_REEMPLAZO')),
      transferido: money(transferred), pendienteTransferir: money(paid - transferred), licencias: rows.map((row) => ({ ...row, amount: undefined })),
    };
  }

  /** Mirrors POST …/transferencia-federacion[/{id}/anulacion]: needs a payment, one current mark per license, CAS and a reason to annul. */
  private transferWrite(athleteId: string, seasonId: string, licenseId: string, tail: string, body: unknown) {
    const license = this.licenses.find((l) => l.id === licenseId && l.deportistaId === athleteId && l.temporadaId === seasonId);
    if (!license) return this.error(404, 'LICENCIA_NO_ENCONTRADA', 'La licencia no existe.');
    const marks = this.transfers.get(licenseId) ?? [];
    const current = marks.find((m) => m.estado === 'VIGENTE');
    const answer = (status: number) => ({ status, body: { licenciaId: licenseId, deportistaId: athleteId, temporadaId: seasonId, vigente: (this.transfers.get(licenseId) ?? []).filter((m) => m.estado === 'VIGENTE').map((m) => ({ id: m.id, version: String(m.version) }))[0] ?? null } });
    if (tail === '') {
      const request = (body ?? {}) as { fechaTransferencia?: string; nota?: string };
      if (typeof request.fechaTransferencia !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(request.fechaTransferencia) || (request.nota ?? '').length > 500) return this.error(400, 'VALIDACION', 'Datos inválidos.');
      if (license.pagoFecha === null) return this.error(409, 'TRANSFERENCIA_SIN_PAGO', 'Sin pago.');
      if (request.fechaTransferencia > new Date().toISOString().slice(0, 10) || request.fechaTransferencia < license.pagoFecha) return this.error(400, 'VALIDACION', 'La fecha no es válida.');
      if (current) return this.error(409, 'TRANSFERENCIA_YA_REGISTRADA', 'Ya registrada.');
      marks.push({ id: `tr-${++this.counter}`, version: 0, fecha: request.fechaTransferencia, estado: 'VIGENTE' });
      this.transfers.set(licenseId, marks);
      return answer(201);
    }
    const annul = /^\/([^/]+)\/anulacion$/.exec(tail);
    const mark = annul ? marks.find((m) => m.id === annul[1]) : undefined;
    if (!annul || !mark) return this.error(404, 'TRANSFERENCIA_NO_ENCONTRADA', 'No existe.');
    const request = (body ?? {}) as { versionEsperada?: string; motivo?: string };
    if (typeof request.versionEsperada !== 'string' || !/^(0|[1-9][0-9]{0,17})$/.test(request.versionEsperada) || (request.motivo ?? '').trim() === '') return this.error(400, 'VALIDACION', 'Datos inválidos.');
    if (mark.estado !== 'VIGENTE') return this.error(409, 'TRANSICION_NO_PERMITIDA', 'Ya anulada.');
    if (request.versionEsperada !== String(mark.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'La transferencia cambió.');
    mark.estado = 'ANULADA';
    mark.version += 1;
    return answer(200);
  }

  /** Seeds the tariff of a license type for a season (what GET …/aranceles answers). */
  setTariff(seasonId: string, tipo: 'FEDERATIVA' | 'NACIONAL', importe: string): void {
    const rows = this.tariffs.get(seasonId) ?? [];
    const existing = rows.find((r) => r.tipo === tipo);
    if (existing) existing.importe = importe;
    else rows.push({ tipo, importe, version: 0 });
    this.tariffs.set(seasonId, rows);
  }

  /** The id of a receipt stored for an athlete, to seed a payment. */
  addReceipt(athleteId: string): string {
    const id = `rec-${++this.counter}`;
    this.receipts.set(id, { athleteId, key: id, size: 1, type: 'application/pdf' });
    return id;
  }

  tariffsOf(seasonId: string) {
    return (this.tariffs.get(seasonId) ?? []).map((r) => ({ ...r }));
  }

  private tariffView(seasonId: string) {
    const rows = [...(this.tariffs.get(seasonId) ?? [])].sort((a, b) => a.tipo.localeCompare(b.tipo));
    return { temporadaId: seasonId, aranceles: rows.map((r) => ({ tipo: r.tipo, importe: r.importe, version: String(r.version), actualizadoEn: '2026-12-01T10:00:00Z' })) };
  }

  /** Mirrors GET/PUT /api/admin/temporadas/{id}/aranceles[/{tipo}]: two decimals, greater than zero, revision check (null the first time). */
  private tariffRoute(method: string, seasonId: string, type: string, body: unknown) {
    if (!this.seasons.some((s) => s.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    if (method === 'get' && type === '') return { status: 200, body: this.tariffView(seasonId) };
    if (method !== 'put' || (type !== 'FEDERATIVA' && type !== 'NACIONAL')) return this.error(404, 'NO_ENCONTRADO', 'No existe.');
    const request = (body ?? {}) as { importe?: unknown; versionEsperada?: unknown };
    if (typeof request.importe !== 'string' || !/^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/.test(request.importe) || Number(request.importe) <= 0) {
      return this.error(400, 'VALIDACION', 'El importe no es válido.');
    }
    const rows = this.tariffs.get(seasonId) ?? [];
    const existing = rows.find((r) => r.tipo === type);
    const expected = request.versionEsperada ?? null;
    if ((existing === undefined) !== (expected === null) || (existing && String(existing.version) !== expected)) return this.error(409, 'EDICION_DESACTUALIZADA', 'El arancel cambió.');
    const amount = Number(request.importe).toFixed(2);
    if (existing) { existing.importe = amount; existing.version += 1; } else rows.push({ tipo: type, importe: amount, version: 0 });
    this.tariffs.set(seasonId, rows);
    return { status: 200, body: this.tariffView(seasonId) };
  }

  /**
   * Mirrors POST /api/admin/deportistas/{id}/comprobantes-pago: one `archivo`, a mandatory Idempotency-Key; the same key and bytes
   * answer the same receipt (200), another file under that key is a 409. A MOCK: the server compares the SHA-256.
   */
  private uploadReceipt(athleteId: string, body: unknown, key: string | null) {
    if (!key || !UUID_FORMAT.test(key) || !(body instanceof FormData)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (!this.adminAthletes.some((a) => a.id === athleteId)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    const archivo = body.get('archivo');
    if (!(archivo instanceof Blob) || body.getAll('archivo').length !== 1) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (archivo.size > this.documentUpload.maxBytes) return this.error(413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera el límite permitido.');
    if (!['image/jpeg', 'image/png', 'application/pdf'].includes(archivo.type)) return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    for (const [id, receipt] of this.receipts) {
      if (receipt.key !== key) continue;
      const same = receipt.athleteId === athleteId && receipt.size === archivo.size && receipt.type === archivo.type;
      return same ? { status: 200, body: { id, tipo: 'COMPROBANTE_PAGO_LICENCIA', estado: 'CARGADO' } } : this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    const id = `rec-${++this.counter}`;
    this.receipts.set(id, { athleteId, key, size: archivo.size, type: archivo.type });
    return { status: 201, body: { id, tipo: 'COMPROBANTE_PAGO_LICENCIA', estado: 'CARGADO' } };
  }

  licensesOf(athleteId: string, seasonId: string): FakeLicense[] {
    return this.licenses.filter((l) => l.deportistaId === athleteId && l.temporadaId === seasonId);
  }

  /** Keeps the enrollment summary (what the panel lists) in line with the licenses, as the backend's joins do. */
  private syncLicenseSummary(athleteId: string, seasonId: string): void {
    const current = this.licensesOf(athleteId, seasonId).find((l) => l.situacion === 'VIGENTE');
    const pending = this.licensesOf(athleteId, seasonId).some((l) => l.situacion === 'PENDIENTE_REEMPLAZO');
    const existing = this.enrollmentOf(athleteId, seasonId);
    if (existing) {
      existing.licenciaTipo = current?.tipo ?? null;
      existing.cambioDeLicenciaEnCurso = pending;
    } else {
      this.setEnrollment({ deportistaId: athleteId, temporadaId: seasonId, licenciaTipo: current?.tipo ?? null, cambioDeLicenciaEnCurso: pending });
    }
  }

  private licenseView(l: FakeLicense) {
    return {
      id: l.id, deportistaId: l.deportistaId, temporadaId: l.temporadaId, tipo: l.tipo, estado: l.estado, situacion: l.situacion,
      reemplazaA: l.reemplazaA, importe: l.importe, version: String(l.version), observacion: l.observacion, creadoEn: '2026-12-01T10:00:00Z',
      actualizadoEn: '2026-12-01T10:00:00Z', fechaSolicitud: null, fechaAprobacion: null, historial: l.historial.map((h) => ({ ...h, actorId: 'u-admin' })),
      pago: l.pagoFecha ? { importe: l.importe, fechaPago: l.pagoFecha, comprobanteId: l.comprobanteId ?? 'comp-1', registradoPor: 'u-admin', registradoEn: '2026-12-01T10:00:00Z' } : null,
    };
  }

  private licensesView(athleteId: string, seasonId: string) {
    return { deportistaId: athleteId, temporadaId: seasonId, licencias: this.licensesOf(athleteId, seasonId).map((l) => this.licenseView(l)) };
  }

  /**
   * Mirrors the license routes of LicenciaAdminController: registration, change request, the table of transitions with the revision
   * check, making the change effective and cancelling a pending request. 404 for unknown ids.
   */
  private licenseRoute(method: string, athleteId: string, seasonId: string, tail: string, body: unknown) {
    const athlete = this.adminAthletes.find((a) => a.id === athleteId);
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (!this.seasons.some((s) => s.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const all = this.licensesOf(athleteId, seasonId);
    if (tail === '' && method === 'get') return { status: 200, body: this.licensesView(athleteId, seasonId) };
    const request = (body ?? {}) as { fechaPago?: string; comprobanteId?: string; tipo?: string; accion?: string; versionEsperada?: string; observacion?: string; motivo?: string; confirmacion?: boolean };
    const valid = (v: unknown) => typeof v === 'string' && /^(0|[1-9][0-9]{0,17})$/.test(v);
    if ((tail === '' || tail === '/cambio') && method === 'post') {
      if (request.tipo !== 'FEDERATIVA' && request.tipo !== 'NACIONAL') return this.error(400, 'VALIDACION', 'El tipo no es válido.');
      if (!athlete.activo) return this.error(409, 'DEPORTISTA_INACTIVO', 'El deportista está inactivo.');
      const current = all.find((l) => l.situacion === 'VIGENTE');
      if (tail === '') {
        if (current) return this.error(409, 'LICENCIA_YA_REGISTRADA', 'Ya tiene licencia.');
        const tariff = (this.tariffs.get(seasonId) ?? []).find((r) => r.tipo === request.tipo);
        const created = this.addLicense({ deportistaId: athleteId, temporadaId: seasonId, tipo: request.tipo, ...(tariff ? { importe: tariff.importe } : {}) });
        return { status: 201, body: this.licenseView(created) };
      }
      if (!current || current.tipo !== 'FEDERATIVA' || request.tipo !== 'NACIONAL') return this.error(409, 'CAMBIO_LICENCIA_NO_PERMITIDO', 'No se puede.');
      if (all.some((l) => l.situacion === 'PENDIENTE_REEMPLAZO')) return this.error(409, 'CAMBIO_LICENCIA_EN_CURSO', 'Ya hay un cambio.');
      const created = this.addLicense({ deportistaId: athleteId, temporadaId: seasonId, tipo: 'NACIONAL', situacion: 'PENDIENTE_REEMPLAZO', reemplazaA: current.id });
      return { status: 201, body: this.licenseView(created) };
    }
    const action = /^\/([^/]+)\/(transicion|efectivizar|cancelar|pago)$/.exec(tail);
    if (!action || method !== 'post') return this.error(404, 'NO_ENCONTRADO', 'No existe.');
    const license = all.find((l) => l.id === action[1]);
    if (!license) return this.error(404, 'LICENCIA_NO_ENCONTRADA', 'La licencia no existe.');
    if (action[2] === 'pago') {
      if (license.situacion !== 'VIGENTE' && license.situacion !== 'PENDIENTE_REEMPLAZO') return this.error(409, 'PAGO_LICENCIA_NO_PERMITIDO', 'No se puede pagar.');
      if (license.pagoFecha) return this.error(409, 'PAGO_LICENCIA_YA_REGISTRADO', 'Ya está pago.');
      if (typeof request.fechaPago !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(request.fechaPago) || typeof request.comprobanteId !== 'string') return this.error(400, 'VALIDACION', 'Datos inválidos.');
      if (request.fechaPago > new Date().toISOString().slice(0, 10)) return this.error(400, 'VALIDACION', 'La fecha de pago no puede ser futura.');
      const receipt = this.receipts.get(request.comprobanteId);
      if (!receipt || receipt.athleteId !== athleteId || this.usedReceipts.has(request.comprobanteId)) return this.error(409, 'COMPROBANTE_PAGO_INVALIDO', 'El comprobante no sirve.');
      this.usedReceipts.add(request.comprobanteId);
      license.pagoFecha = request.fechaPago;
      license.comprobanteId = request.comprobanteId;
      license.version += 1;
      return { status: 201, body: this.licenseView(license) };
    }
    if (!valid(request.versionEsperada)) return this.error(400, 'VALIDACION', 'La solicitud no es válida.');
    const record = (estado: FakeLicense['estado'], situacion: FakeLicense['situacion'], observation: string | null) => {
      license.historial.push({ estadoAnterior: license.estado, estadoNuevo: estado, situacionAnterior: license.situacion, situacionNueva: situacion, ocurridoEn: '2026-12-11T13:00:00Z', observacion: observation });
      license.estado = estado;
      license.situacion = situacion;
      license.version += 1;
    };
    if (action[2] === 'transicion') {
      const rule = FAKE_LICENSE_TRANSITIONS[request.accion ?? ''];
      if (!rule) return this.error(400, 'VALIDACION', 'La acción no es válida.');
      const observation = (request.observacion ?? '').trim();
      if (rule.observation && observation === '') return this.error(400, 'VALIDACION', 'La observación es obligatoria.');
      if (request.versionEsperada !== String(license.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'La licencia cambió.');
      if (rule.from !== license.estado || (license.situacion !== 'VIGENTE' && license.situacion !== 'PENDIENTE_REEMPLAZO')) return this.error(409, 'TRANSICION_NO_PERMITIDA', 'No se puede.');
      record(rule.to as FakeLicense['estado'], license.situacion, observation || null);
      license.observacion = observation || license.observacion;
      return { status: 200, body: this.licenseView(license) };
    }
    if (request.versionEsperada !== String(license.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'La licencia cambió.');
    if (license.situacion !== 'PENDIENTE_REEMPLAZO') return this.error(409, 'TRANSICION_NO_PERMITIDA', 'No se puede.');
    if (action[2] === 'efectivizar') {
      if (license.estado !== 'APROBADA') return this.error(409, 'LICENCIA_NO_APROBADA', 'No está aprobada.');
      if (!license.pagoFecha) return this.error(409, 'PAGO_LICENCIA_INCOMPLETO', 'Falta el pago.');
      const previous = all.find((l) => l.id === license.reemplazaA);
      if (previous) {
        previous.historial.push({ estadoAnterior: previous.estado, estadoNuevo: previous.estado, situacionAnterior: 'VIGENTE', situacionNueva: 'REEMPLAZADA', ocurridoEn: '2026-12-11T13:00:00Z', observacion: null });
        previous.situacion = 'REEMPLAZADA';
        previous.version += 1;
      }
      record(license.estado, 'VIGENTE', null);
    } else {
      const motivo = (request.motivo ?? '').trim();
      if (motivo === '' || request.confirmacion !== true) return this.error(400, 'VALIDACION', 'Falta el motivo o la confirmación.');
      if (license.estado !== 'PENDIENTE' || license.pagoFecha) return this.error(409, 'CAMBIO_LICENCIA_NO_CANCELABLE', 'No se puede cancelar.');
      record(license.estado, 'CANCELADA', motivo);
      license.observacion = motivo;
    }
    this.syncLicenseSummary(athleteId, seasonId);
    return { status: 200, body: this.licensesView(athleteId, seasonId) };
  }

  /** What the server really has about a procedure (read by the tests, never by the screens). */
  enrollmentOf(deportistaId: string, temporadaId: string): FakeEnrollment | undefined {
    return this.enrollments.find((e) => e.deportistaId === deportistaId && e.temporadaId === temporadaId);
  }

  private enrollmentView(athleteId: string, seasonId: string, e: FakeEnrollment) {
    return {
      id: `emp-${athleteId}-${seasonId}`, deportistaId: athleteId, temporadaId: seasonId, estado: e.estado, version: String(e.version),
      observacion: e.observacion, fechaPresentacion: e.fechaPresentacion, fechaConfirmacion: e.fechaConfirmacion,
      creadoEn: '2026-12-01T10:00:00Z', actualizadoEn: '2026-12-01T10:00:00Z', historial: e.historial.map((h) => ({ ...h, actorId: 'u-admin' })),
    };
  }

  /**
   * Mirrors GET/POST …/empadronamiento and POST …/empadronamiento/transicion (EmpadronamientoAdminService): the table of transitions,
   * the checklist requirement, the mandatory observation and the revision check (EDICION_DESACTUALIZADA). 404 for unknown ids.
   */
  private enrollmentRoute(method: string, athleteId: string, seasonId: string, tail: string, body: unknown) {
    if (!this.adminAthletes.some((a) => a.id === athleteId)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (!this.seasons.some((s) => s.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const current = this.enrollmentOf(athleteId, seasonId);
    const opened = current !== undefined && current.estado !== null;
    if (tail === '' && method === 'get') {
      return opened ? { status: 200, body: this.enrollmentView(athleteId, seasonId, current) } : this.error(404, 'EMPADRONAMIENTO_NO_ENCONTRADO', 'El trámite no existe.');
    }
    if (tail === '' && method === 'post') {
      const athlete = this.adminAthletes.find((a) => a.id === athleteId)!;
      if (!athlete.activo) return this.error(409, 'DEPORTISTA_INACTIVO', 'El deportista está inactivo.');
      if (opened) return this.error(409, 'EMPADRONAMIENTO_YA_ABIERTO', 'El trámite ya está abierto.');
      if (current?.licenciaTipo == null) return this.error(409, 'LICENCIA_COMPETITIVA_REQUERIDA', 'Falta la licencia.');
      current.estado = 'PENDIENTE';
      current.historial.push({ estadoAnterior: null, estadoNuevo: 'PENDIENTE', ocurridoEn: '2026-12-11T12:00:00Z', observacion: null });
      return { status: 201, body: this.enrollmentView(athleteId, seasonId, current) };
    }
    if (tail === '/transicion' && method === 'post') {
      if (!opened) return this.error(404, 'EMPADRONAMIENTO_NO_ENCONTRADO', 'El trámite no existe.');
      const request = (body ?? {}) as { accion?: string; versionEsperada?: string; observacion?: string };
      const rule = FAKE_TRANSITIONS[request.accion ?? ''];
      if (!rule || typeof request.versionEsperada !== 'string' || !/^(0|[1-9][0-9]{0,17})$/.test(request.versionEsperada)) {
        return this.error(400, 'VALIDACION', 'La solicitud no es válida.');
      }
      const observation = (request.observacion ?? '').trim();
      if (rule.observation && observation === '') return this.error(400, 'VALIDACION', 'La observación es obligatoria.');
      if (request.versionEsperada !== String(current.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'El trámite cambió.');
      if (rule.from !== current.estado) return this.error(409, 'TRANSICION_NO_PERMITIDA', 'No se puede.');
      const checklist = this.checklists.has(`${athleteId}:${seasonId}`) ? this.currentChecklist(athleteId, seasonId) : undefined;
      if (rule.requirements && checklist && !checklist.completo) return this.error(409, 'REQUISITOS_INCOMPLETOS', 'El checklist no está completo.');
      current.historial.push({ estadoAnterior: current.estado, estadoNuevo: rule.to, ocurridoEn: '2026-12-11T13:00:00Z', observacion: observation || null });
      current.estado = rule.to as FakeEnrollment['estado'];
      current.version += 1;
      current.observacion = observation || current.observacion;
      if (rule.to === 'PRESENTADO') current.fechaPresentacion = '2026-12-11T13:00:00Z';
      if (rule.to === 'EMPADRONADO') current.fechaConfirmacion = '2026-12-11T13:00:00Z';
      return { status: 200, body: this.enrollmentView(athleteId, seasonId, current) };
    }
    return this.error(404, 'NO_ENCONTRADO', 'No existe.');
  }

  /** Mirrors GET …/checklist-federativo: calculated on every read; the state of the procedure comes from the procedure itself. */
  private checklistRoute(athleteId: string, seasonId: string) {
    if (!this.adminAthletes.some((a) => a.id === athleteId)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    const season = this.seasons.find((s) => s.id === seasonId);
    if (!season) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const checklist = this.currentChecklist(athleteId, seasonId);
    return {
      status: 200,
      body: { deportistaId: athleteId, temporadaId: seasonId, anio: season.anio, estadoTramite: this.enrollmentOf(athleteId, seasonId)?.estado ?? null, ...checklist },
    };
  }

  /**
   * With `checklistFollowsDocuments`, the two federation documents take the state of what is really loaded, as ChecklistFederativoService
   * does (the best state among the current ones, and an approved certificate past its date is expired). NO_APLICA is never touched.
   */
  checklistFollowsDocuments = false;

  private currentChecklist(athleteId: string, seasonId: string): FakeChecklist {
    this.setChecklistIfMissing(athleteId, seasonId);
    const checklist = this.checklists.get(`${athleteId}:${seasonId}`)!;
    if (!this.checklistFollowsDocuments) return checklist;
    const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Argentina/Buenos_Aires' }).format(new Date());
    const requisitos = checklist.requisitos.map((r) => {
      if (!FEDERATION_TYPES.includes(r.codigo) || r.estado === 'NO_APLICA' || r.detalle.length > 0) return r;
      const states = this.documentsOf(athleteId).filter((d) => d.tipo === r.codigo)
        .map((d) => d.estado === 'APROBADO' ? (d.fechaVencimiento && d.fechaVencimiento < today ? 'VENCIDO' : 'CUMPLIDO') : d.estado === 'CARGADO' ? 'EN_REVISION' : d.estado);
      return { ...r, estado: ['CUMPLIDO', 'EN_REVISION', 'VENCIDO', 'OBSERVADO'].find((state) => states.includes(state as never)) ?? 'FALTA' };
    });
    return { ...checklist, requisitos, completo: requisitos.every((r) => r.estado === 'CUMPLIDO' || r.estado === 'NO_APLICA') };
  }

  private setChecklistIfMissing(athleteId: string, seasonId: string): void {
    if (!this.checklists.has(`${athleteId}:${seasonId}`)) this.setChecklist(athleteId, seasonId);
  }

  /**
   * Mirrors GET /admin/temporadas/{id}/empadronamientos (PanelEmpadronamientoService): the active athletes with sports data in the season;
   * `estadoTramite` and the search narrow the page, the counts follow the search only. 404 for a season that is not the school's.
   */
  private enrollmentPanel(seasonId: string, params: URLSearchParams) {
    if (!this.seasons.some((s) => s.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const filter = params.get('estadoTramite') ?? 'TODOS';
    const states = ['SIN_TRAMITE', 'PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'OBSERVADO', 'EMPADRONADO'];
    if (filter !== 'TODOS' && !states.includes(filter)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const term = (params.get('busqueda') ?? '').trim().toLowerCase();
    const digits = term.replace(/\D/g, '');
    const page = Math.max(Number(params.get('page') ?? 0), 0);
    const size = Math.min(Math.max(Number(params.get('size') ?? 20), 1), 100);
    const rows = this.sportsRows
      .filter((r) => r.temporadaId === seasonId)
      .map((r) => ({ row: r, athlete: this.adminAthletes.find((a) => a.id === r.deportistaId) }))
      .filter((x): x is { row: FakeSportsRow; athlete: FakeAdminAthlete } => x.athlete !== undefined && x.athlete.activo)
      .filter(({ athlete }) =>
        term === '' ||
        `${athlete.nombre} ${athlete.apellido}`.toLowerCase().includes(term) ||
        `${athlete.apellido} ${athlete.nombre}`.toLowerCase().includes(term) ||
        (digits !== '' && athlete.dni.startsWith(digits)))
      .map(({ row, athlete }) => {
        const enrollment = this.enrollments.find((e) => e.deportistaId === athlete.id && e.temporadaId === seasonId);
        return {
          deportistaId: athlete.id, nombre: athlete.nombre, apellido: athlete.apellido, dniEnmascarado: maskDni(athlete.dni),
          categoria: row.categoria, estadoTramite: enrollment?.estado ?? 'SIN_TRAMITE', licenciaTipo: enrollment?.licenciaTipo ?? null,
          licenciaSituacion: enrollment?.licenciaTipo ? 'VIGENTE' : null, cambioDeLicenciaEnCurso: enrollment?.cambioDeLicenciaEnCurso ?? false,
        };
      })
      .sort((a, b) => a.apellido.localeCompare(b.apellido) || a.nombre.localeCompare(b.nombre));
    const conteos = Object.fromEntries(states.map((s) => [s, rows.filter((r) => r.estadoTramite === s).length]));
    const filtered = filter === 'TODOS' ? rows : rows.filter((r) => r.estadoTramite === filter);
    return {
      status: 200,
      body: { temporadaId: seasonId, conteos, deportistas: { contenido: filtered.slice(page * size, page * size + size), pagina: page, tamanio: size, totalElementos: filtered.length } },
    };
  }

  /** What the server really has (read by the tests, never by the screens): a copy, newest year first. */
  seasonsOnServer(): FakeSeason[] {
    return this.seasons.map((s) => ({ ...s })).sort((a, b) => b.anio - a.anio);
  }

  /** What another administrator (or a request whose answer was lost) did: the season is really activated, the previous one stops being. */
  activateSeasonBehindTheScenes(id: string): void {
    const season = this.seasons.find((s) => s.id === id);
    if (!season) throw new Error(`Unknown fake season ${id}`);
    this.seasons.forEach((s) => { s.activa = s.id === id; });
  }

  /**
   * Mirrors POST /admin/temporadas (TemporadaSolicitud). A property that is not `anio`, or a JSON year that is not an integer (a decimal,
   * a string, a boolean, an array...) -> 400 SOLICITUD_INVALIDA; a missing/null year or one outside 2020-2100 -> 400 VALIDACION;
   * a year the school already has -> 409 TEMPORADA_ANIO_DUPLICADO. A new season is INACTIVE (201, TemporadaRespuesta).
   */
  private createSeason(body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (typeof body !== 'object' || body === null || Array.isArray(body) || Object.keys(input).some((k) => k !== 'anio')) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const year = input.anio;
    if (year !== undefined && year !== null && (typeof year !== 'number' || !Number.isInteger(year))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (typeof year !== 'number' || year < 2020 || year > 2100) return this.error(400, 'VALIDACION', 'Hay datos inválidos en la solicitud.');
    if (this.seasons.some((s) => s.anio === year)) return this.error(409, 'TEMPORADA_ANIO_DUPLICADO', 'Ya existe una temporada para ese año.');
    return { status: 201, body: { ...this.addSeason(year, false) } };
  }

  /**
   * Mirrors POST /admin/temporadas/{id}/activar (FE-05/U13): the body is MANDATORY and carries only `activaEsperadaId` (a string or null;
   * absent key, other properties or another type -> 400 SOLICITUD_INVALIDA). Order: 404 season, 200 when it is already the active one (even
   * with a stale intent), 409 EDICION_DESACTUALIZADA when the confirmed active season is not the expected one, otherwise the previous one
   * stops being active and the requested one is.
   */
  private activateSeason(id: string, body: unknown): { status: number; body?: unknown } {
    const input = body as Record<string, unknown> | null | undefined;
    if (typeof input !== 'object' || input === null || Array.isArray(input) || Object.keys(input).some((k) => k !== 'activaEsperadaId')
      || !('activaEsperadaId' in input) || (input.activaEsperadaId !== null && typeof input.activaEsperadaId !== 'string')) {
      return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    }
    const season = this.seasons.find((s) => s.id === id);
    if (!season) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    if (season.activa) return { status: 200, body: { ...season } };
    const current = this.seasons.find((s) => s.activa)?.id ?? null;
    if (current !== input.activaEsperadaId) return this.error(409, 'EDICION_DESACTUALIZADA', 'La temporada activa cambió.');
    this.activateSeasonBehindTheScenes(id);
    return { status: 200, body: { ...season } };
  }

  /** The sports data an athlete already has in a season. */
  addSportsRow(athleteId: string, seasonId: string, data: Partial<Omit<FakeSportsRow, 'id' | 'deportistaId' | 'temporadaId'>> = {}): FakeSportsRow {
    const row: FakeSportsRow = {
      id: `dt-${++this.counter}`,
      deportistaId: athleteId,
      temporadaId: seasonId,
      categoria: null,
      rama: null,
      divisional: null,
      numeroCorredor: null,
      estadoDeportivo: 'ACTIVO',
      version: 0,
      ...data,
    };
    this.sportsRows.push(row);
    return row;
  }

  private sportsRowView(row: FakeSportsRow) {
    const { version, ...rest } = row;
    const season = this.seasons.find((t) => t.id === row.temporadaId);
    return { ...rest, anio: season?.anio ?? 0, version: String(version) };
  }

  /** Mirrors Pagina.pedir: a negative page is 0 and the size is cut to [1, 100]. Newest year first. */
  private seasonPage(params: URLSearchParams) {
    const page = Math.max(Number(params.get('page') ?? 0), 0);
    const size = Math.min(Math.max(Number(params.get('size') ?? 20), 1), 100);
    const all = [...this.seasons].sort((a, b) => b.anio - a.anio);
    return { contenido: all.slice(page * size, page * size + size), pagina: page, tamanio: size, totalElementos: all.length };
  }

  /** What the server really has for one athlete (read by the tests, never by the screens). */
  sportsRowsOf(athleteId: string): FakeSportsRow[] {
    return this.sportsRows.filter((r) => r.deportistaId === athleteId);
  }

  /**
   * The normalisation and the bean validation the sports DTOs share: blank optionals become null, category/branch/division are trimmed and
   * their inner spaces collapsed, the runner number is only trimmed (leading zeros kept), nothing may contain a control character and the
   * LENGTHS are those of the NORMALISED values. `valid: false` is a 400 VALIDACION.
   */
  private sportsText(input: Record<string, unknown>): { valid: boolean; values: { categoria: string | null; rama: string | null; divisional: string | null; numeroCorredor: string | null } } {
    const text = (value: unknown): string | null => (typeof value === 'string' ? (value.trim().replace(/\s+/g, ' ') || null) : null);
    const code = (value: unknown): string | null => (typeof value === 'string' ? (value.trim() || null) : null);
    const values = { categoria: text(input.categoria), rama: text(input.rama), divisional: text(input.divisional), numeroCorredor: code(input.numeroCorredor) };
    const limits: [keyof typeof values, number][] = [['categoria', 80], ['rama', 40], ['divisional', 80], ['numeroCorredor', 30]];
    const noControl = (value: string | null) => value === null || ![...value].some((character) => (character.codePointAt(0) ?? 0) < 32 || character === '\u007f');
    const textFields = [input.categoria, input.rama, input.divisional, input.numeroCorredor];
    const valid =
      !textFields.some((value) => value !== undefined && value !== null && typeof value !== 'string') &&
      !limits.some(([field, max]) => (values[field]?.length ?? 0) > max) &&
      Object.values(values).every(noControl);
    return { valid, values };
  }

  /**
   * Mirrors POST /admin/deportistas/{id}/temporadas (DeportistaTemporadaSolicitud, U9). A property that is not part of the request ->
   * 400 SOLICITUD_INVALIDA (also an unknown sports status); bean validation (a season id, the lengths of the NORMALISED values, no control
   * characters) -> 400 VALIDACION. Then, in the backend's order: 404 athlete, 404 season, 409 inactive athlete, 409 pair already there,
   * 409 runner number already taken in that season (by anybody). The status defaults to ACTIVO.
   */
  private createSportsRow(athleteId: string, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = ['temporadaId', 'categoria', 'rama', 'divisional', 'numeroCorredor', 'estadoDeportivo'];
    const invalidRequest = () => this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (Object.keys(input).some((k) => !allowed.includes(k))) return invalidRequest();
    if (input.estadoDeportivo !== undefined && input.estadoDeportivo !== null && (typeof input.estadoDeportivo !== 'string' || !['ACTIVO', 'INACTIVO', 'SUSPENDIDO'].includes(input.estadoDeportivo))) return invalidRequest();
    const { valid, values } = this.sportsText(input);
    if (typeof input.temporadaId !== 'string' || !valid) return this.error(400, 'VALIDACION', 'Hay datos inválidos en la solicitud.');
    const athlete = this.adminAthletes.find((a) => a.id === athleteId);
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    const season = this.seasons.find((t) => t.id === input.temporadaId);
    if (!season) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    if (!athlete.activo) return this.error(409, 'DEPORTISTA_INACTIVO', 'El deportista está inactivo.');
    if (this.sportsRows.some((r) => r.deportistaId === athleteId && r.temporadaId === season.id)) return this.error(409, 'DEPORTISTA_TEMPORADA_DUPLICADA', 'Ya tiene datos en esa temporada.');
    if (values.numeroCorredor !== null && this.sportsRows.some((r) => r.temporadaId === season.id && r.numeroCorredor === values.numeroCorredor)) {
      return this.error(409, 'NUMERO_CORREDOR_DUPLICADO', 'El número de corredor ya está en uso en esa temporada.');
    }
    const row = this.addSportsRow(athleteId, season.id, { ...values, estadoDeportivo: (input.estadoDeportivo as FakeSportsStatus | null | undefined) ?? 'ACTIVO' });
    return { status: 201, body: this.sportsRowView(row) };
  }

  /**
   * Mirrors PUT /admin/deportistas/{id}/temporadas/{temporadaId} (DeportistaTemporadaActualizacion, U9): a COMPLETE replacement protected by
   * the revision of THAT row. Deserialisation first (any other property, a revision that is not a decimal string within BIGINT, an unknown
   * status -> 400 SOLICITUD_INVALIDA), then bean validation (no revision or no status, the lengths -> 400 VALIDACION). Then the
   * backend's order: 404 athlete, season, row; the REVISION (409 EDICION_DESACTUALIZADA, even when the values sent equal the stored
   * ones); the uniqueness of the runner number in the season among the OTHER rows (409 NUMERO_CORREDOR_DUPLICADO); and the write. With
   * the current revision and nothing that really changes nothing is written and the revision does not move; every real write adds 1.
   */
  private updateSportsRow(athleteId: string, seasonId: string, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = ['categoria', 'rama', 'divisional', 'numeroCorredor', 'estadoDeportivo', 'versionEsperada'];
    const invalidRequest = () => this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (Object.keys(input).some((k) => !allowed.includes(k))) return invalidRequest();
    const version = input.versionEsperada;
    if (version !== undefined && version !== null && (typeof version !== 'string' || !/^[0-9]{1,19}$/.test(version) || BigInt(version) > 9223372036854775807n)) return invalidRequest();
    const status = input.estadoDeportivo;
    if (status !== undefined && status !== null && (typeof status !== 'string' || !['ACTIVO', 'INACTIVO', 'SUSPENDIDO'].includes(status))) return invalidRequest();
    const { valid, values } = this.sportsText(input);
    if (version === undefined || version === null || status === undefined || status === null || !valid) return this.error(400, 'VALIDACION', 'Hay datos inválidos en la solicitud.');
    if (!this.adminAthletes.some((a) => a.id === athleteId)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (!this.seasons.some((t) => t.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const row = this.sportsRows.find((r) => r.deportistaId === athleteId && r.temporadaId === seasonId);
    if (!row) return this.error(404, 'DEPORTISTA_TEMPORADA_NO_ENCONTRADA', 'El deportista no tiene datos deportivos en esa temporada.');
    if (BigInt(row.version) !== BigInt(version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'Los datos cambiaron mientras los editabas.');
    if (values.numeroCorredor !== null && this.sportsRows.some((r) => r !== row && r.temporadaId === seasonId && r.numeroCorredor === values.numeroCorredor)) {
      return this.error(409, 'NUMERO_CORREDOR_DUPLICADO', 'El número de corredor ya está en uso en esa temporada.');
    }
    const next = { ...values, estadoDeportivo: status as FakeSportsStatus };
    const changes = (Object.keys(next) as (keyof typeof next)[]).some((field) => next[field] !== row[field]);
    if (changes) {
      Object.assign(row, next);
      row.version += 1;
    }
    return { status: 200, body: this.sportsRowView(row) };
  }

  /** What another administrator (or a request whose answer was lost) did on the server: a real write, so the revision moves when something changes. */
  changeSportsRowBehindTheScenes(athleteId: string, seasonId: string, change: Partial<Pick<FakeSportsRow, 'categoria' | 'rama' | 'divisional' | 'numeroCorredor' | 'estadoDeportivo'>>): void {
    const row = this.sportsRows.find((r) => r.deportistaId === athleteId && r.temporadaId === seasonId);
    if (!row) throw new Error('Unknown fake sports row');
    const changes = (Object.keys(change) as (keyof typeof change)[]).some((field) => change[field] !== undefined && change[field] !== row[field]);
    Object.assign(row, change);
    if (changes) row.version += 1;
  }

  /** The revision of one row as the server holds it (a decimal string, as on the wire). */
  sportsRowVersion(athleteId: string, seasonId: string): string {
    const row = this.sportsRows.find((r) => r.deportistaId === athleteId && r.temporadaId === seasonId);
    if (!row) throw new Error('Unknown fake sports row');
    return String(row.version);
  }

  /**
   * A link between a family and an athlete of the ADMIN model (GET /admin/deportistas/{id}/vinculos, GET /admin/familias/{id}/deportistas).
   * It sits on the families and athletes that already exist here; it does not touch the portal model (`linkAthlete`/`revokeLink`).
   * Mirrors rules F1 (at most one ACTIVE principal per athlete) and one link per pair; the principal flag only makes sense when ACTIVE.
   */
  addAdminLink(familyId: string, athleteId: string, data: { estado?: FakeLinkState; esPrincipal?: boolean } = {}): FakeAdminLink {
    if (!this.families.some((f) => f.id === familyId)) throw new Error('Unknown fake family');
    if (!this.adminAthletes.some((a) => a.id === athleteId)) throw new Error('Unknown fake athlete');
    if (this.adminLinks.some((l) => l.familyId === familyId && l.athleteId === athleteId)) throw new Error('The fake family and athlete are already linked');
    const numero = ++this.counter;
    // Los escenarios con deportistas UUID usan también vínculos UUID; se conservan los alias de los fixtures anteriores.
    const id = UUID_FORMAT.test(athleteId) ? `00000000-0000-4000-8100-${String(numero).padStart(12, '0')}` : `vin-${numero}`;
    const link: FakeAdminLink = { id, familyId, athleteId, estado: data.estado ?? 'ACTIVO', esPrincipal: data.esPrincipal ?? false };
    if (link.esPrincipal && link.estado !== 'ACTIVO') throw new Error('Only an ACTIVE fake link can be the principal');
    if (link.esPrincipal && this.adminLinks.some((l) => l.athleteId === athleteId && l.estado === 'ACTIVO' && l.esPrincipal)) throw new Error('The fake athlete already has a principal link');
    if (!this.adminLinkVersions.has(athleteId)) this.adminLinkVersions.set(athleteId, this.adminAthletes.find((a) => a.id === athleteId)!.version);
    this.adminLinks.push(link);
    return link;
  }

  /** Another administrator changes a link while this one is looking at it: the revision of that athlete's links moves on. Revoking never promotes another link. */
  changeAdminLinkBehindTheScenes(linkId: string, change: { estado?: FakeLinkState; esPrincipal?: boolean }): void {
    const link = this.adminLinks.find((l) => l.id === linkId);
    if (!link) throw new Error('Unknown fake link');
    Object.assign(link, change);
    if (link.estado !== 'ACTIVO') link.esPrincipal = false;
    const athlete = this.adminAthletes.find((a) => a.id === link.athleteId);
    if (athlete) this.adminLinkVersions.set(athlete.id, (this.adminLinkVersions.get(athlete.id) ?? athlete.version) + 1);
  }

  /** An open responsibility of a tutor over an athlete. The ADMIN view lists it by athlete; the portal shows it only to the tutor's own family. */
  addResponsable(athleteId: string, familyId: string, data: { nombre: string; apellido: string; tipo?: FakeResponsableTipo; tutorId?: string; creadoEn?: string }): FakeResponsable {
    const item: FakeResponsable = {
      id: `resp-${++this.counter}`, athleteId, familyId, tutorId: data.tutorId ?? `tutor-${++this.counter}`,
      nombre: data.nombre, apellido: data.apellido, tipo: data.tipo ?? null, creadoEn: data.creadoEn ?? '2026-03-01T12:00:00Z',
      cerradoEn: null, causaCierre: null, version: 0,
    };
    this.responsables.push(item);
    return item;
  }

  /** Another administrator closes a responsibility (revocation, tutor/family/athlete deactivation): it is irreversible and leaves the open list. */
  closeResponsableBehindTheScenes(id: string, causa: FakeClosureCause = 'REVOCACION_ADMIN'): void {
    const item = this.responsables.find((r) => r.id === id);
    if (!item) throw new Error('Unknown fake responsable');
    item.cerradoEn = '2026-04-01T12:00:00Z';
    item.causaCierre = causa;
    item.version += 1;
  }

  /** The product default is disabled; a test turns the alta flag on explicitly, like the disposable E2E backend does. */
  setAltaResponsables(enabled: boolean): this {
    this.altaEnabled = enabled;
    return this;
  }

  /** An open responsibility of a tutor that EXISTS in a family (so the alta can find the tutor and its revision). */
  responsablesOf(athleteId: string): FakeResponsable[] {
    return this.responsables.filter((r) => r.athleteId === athleteId);
  }

  private closeOpen(match: (r: FakeResponsable) => boolean, causa: FakeClosureCause): void {
    for (const r of this.responsables) {
      if (r.cerradoEn === null && match(r)) {
        r.cerradoEn = '2026-04-01T12:00:00Z';
        r.causaCierre = causa;
        r.version += 1;
      }
    }
  }

  private responsableView(r: FakeResponsable) {
    return { id: r.id, familiaId: r.familyId, tutorId: r.tutorId, nombreTutor: r.nombre, apellidoTutor: r.apellido, tipo: r.tipo,
      creadoEn: r.creadoEn, cerradoEn: r.cerradoEn, causaCierre: r.causaCierre, version: String(r.version) };
  }

  /** The count of links the ADMIN model holds (every state). */
  adminLinkCount(): number {
    return this.adminLinks.length;
  }

  private linkView(link: FakeAdminLink) {
    const family = this.families.find((f) => f.id === link.familyId)!;
    const athlete = this.adminAthletes.find((a) => a.id === link.athleteId)!;
    return {
      vinculoId: link.id,
      familiaId: family.id,
      familiaNombre: family.nombreReferencia,
      deportistaId: athlete.id,
      deportistaNombre: athlete.nombre,
      deportistaApellido: athlete.apellido,
      deportistaActivo: athlete.activo,
      estado: link.estado,
      esPrincipal: link.esPrincipal,
      autorizadoEn: link.estado === 'ACTIVO' || link.estado === 'REVOCADO' ? '2026-03-01T12:00:00Z' : null,
      versionVinculos: String(this.adminLinkVersions.get(athlete.id) ?? athlete.version),
    };
  }

  /**
   * Mirrors GET /admin/deportistas/{id}/vinculos (VinculosDeDeportista: the revision of the athlete's links and ALL its links, every state, from
   * the same snapshot; 404 DEPORTISTA_NO_ENCONTRADO) and GET /admin/familias/{id}/deportistas (the links of the family, every state, ordered by
   * surname and name; 404 FAMILIA_NO_ENCONTRADA). Writes also mirror the revocar/principal commands with aggregate revision checks.
   */
  private linksRoute(method: string, path: string, body: unknown): { status: number; body?: unknown } | null {
    const batch = /^\/admin\/familias\/([^/]+)\/deportistas$/.exec(path);
    if (method === 'post' && batch) {
      const family = this.families.find((f) => f.id === batch[1]);
      if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'No existe.');
      if (!family.activa) return this.error(409, 'FAMILIA_INACTIVA', 'Familia inactiva.');
      const items = (body as { deportistas?: { deportistaId: string; versionEsperada: string }[] })?.deportistas;
      if (!Array.isArray(items) || items.length < 1 || items.length > 50 || items.some((e) => !e || typeof e.deportistaId !== 'string' || typeof e.versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(e.versionEsperada) || BigInt(e.versionEsperada) > 9223372036854775807n)) return this.error(400, 'VALIDACION', 'Lote inválido.');
      const unique = new Map<string, string>();
      for (const item of items) {
        if (unique.has(item.deportistaId) && unique.get(item.deportistaId) !== item.versionEsperada) return this.error(400, 'VALIDACION', 'Revisiones diferentes.');
        unique.set(item.deportistaId, item.versionEsperada);
      }
      const indexedError = (code: string, index: number) => ({ status: 409, body: { codigo: code, mensaje: 'El lote no se aplicó.', detalles: [{ campo: `deportistas[${index}]`, mensaje: code }] } });
      // Validate the WHOLE batch before changing a single link or revision.
      for (const [index, item] of items.entries()) {
        const athlete = this.adminAthletes.find((a) => a.id === item.deportistaId);
        if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'No existe.');
        if (item.versionEsperada !== String(this.adminLinkVersions.get(athlete.id) ?? athlete.version)) return indexedError('EDICION_DESACTUALIZADA', index);
      }
      for (const [index, item] of items.entries()) if (!this.adminAthletes.find((a) => a.id === item.deportistaId)!.activo) return indexedError('DEPORTISTA_INACTIVO', index);
      const resultados = [...unique.keys()].map((id) => {
        let link = this.adminLinks.find((l) => l.familyId === family.id && l.athleteId === id);
        const resultado = !link ? 'CREADO' : link.estado === 'ACTIVO' ? 'SIN_CAMBIOS' : 'REACTIVADO';
        if (resultado !== 'SIN_CAMBIOS') {
          const principal = !this.adminLinks.some((l) => l.athleteId === id && l.estado === 'ACTIVO' && l.esPrincipal);
          if (!link) link = this.addAdminLink(family.id, id);
          this.changeAdminLinkBehindTheScenes(link.id, { estado: 'ACTIVO', esPrincipal: principal });
        }
        return { vinculo: this.linkView(link!), resultado };
      });
      return { status: 200, body: { resultados } };
    }
    const write = /^\/admin\/familias\/([^/]+)\/deportistas\/([^/]+)\/(revocar|principal)$/.exec(path);
    if (method === 'post' && write) {
      const family = this.families.find((f) => f.id === write[1]);
      const athlete = this.adminAthletes.find((a) => a.id === write[2]);
      const link = this.adminLinks.find((l) => l.familyId === write[1] && l.athleteId === write[2]);
      if (!family || !athlete || !link) return this.error(404, 'VINCULO_NO_ENCONTRADO', 'No existe.');
      if (write[3] === 'principal' && !family.activa) return this.error(409, 'FAMILIA_INACTIVA', 'Familia inactiva.');
      if ((body as { versionEsperada?: string })?.versionEsperada !== String(this.adminLinkVersions.get(athlete.id) ?? athlete.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'Revisión desactualizada.');
      if (write[3] === 'revocar' && link.estado === 'REVOCADO') return { status: 200, body: this.linkView(link) };
      if (link.estado !== 'ACTIVO') return this.error(409, 'VINCULO_NO_ACTIVO', 'Vínculo no activo.');
      if (write[3] === 'revocar') {
        this.changeAdminLinkBehindTheScenes(link.id, { estado: 'REVOCADO' });
        this.closeOpen((r) => r.athleteId === link.athleteId && r.familyId === link.familyId, 'FAMILIA_DEPORTISTA_REVOCADA');
      }
      else if (!link.esPrincipal) {
        this.adminLinks.filter((l) => l.athleteId === athlete.id).forEach((l) => { l.esPrincipal = false; });
        this.changeAdminLinkBehindTheScenes(link.id, { esPrincipal: true });
      }
      return { status: 200, body: this.linkView(link) };
    }
    const ofAthlete = /^\/admin\/deportistas\/([^/]+)\/vinculos$/.exec(path);
    const ofFamily = /^\/admin\/familias\/([^/]+)\/deportistas$/.exec(path);
    if (method !== 'get' || (!ofAthlete && !ofFamily)) return null;
    if (ofAthlete) {
      const athlete = this.adminAthletes.find((a) => a.id === ofAthlete[1]);
      if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      const vinculos = this.adminLinks
        .filter((l) => l.athleteId === athlete.id)
        .map((l) => this.linkView(l))
        .sort((a, b) => a.familiaNombre.toLowerCase().localeCompare(b.familiaNombre.toLowerCase()) || a.vinculoId.localeCompare(b.vinculoId));
      return { status: 200, body: { deportistaId: athlete.id, versionVinculos: String(this.adminLinkVersions.get(athlete.id) ?? athlete.version), vinculos } };
    }
    const family = this.families.find((f) => f.id === ofFamily![1]);
    if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
    const rows = this.adminLinks
      .filter((l) => l.familyId === family.id)
      .map((l) => this.linkView(l))
      .sort(
        (a, b) =>
          a.deportistaApellido.toLowerCase().localeCompare(b.deportistaApellido.toLowerCase()) ||
          a.deportistaNombre.toLowerCase().localeCompare(b.deportistaNombre.toLowerCase()) ||
          a.vinculoId.localeCompare(b.vinculoId),
      );
    return { status: 200, body: rows };
  }

  /**
   * Mirrors GET /admin/deportistas/{id}/temporadas[/{temporadaId}] (U9) and the POST of the history path. The history is an UNPAGED
   * array, newest year first; the single row answers 404 in the backend's order: athlete, then season, then the row (another school's
   * athlete is just «not found»).
   */
  private sportsRoute(method: string, path: string, body?: unknown): { status: number; body?: unknown } | null {
    const history = /^\/admin\/deportistas\/([^/]+)\/temporadas$/.exec(path);
    const one = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)$/.exec(path);
    if (method === 'post' && history) return this.createSportsRow(history[1]!, body);
    if (method === 'put' && one) return this.updateSportsRow(one[1]!, one[2]!, body);
    if (method !== 'get' || (!history && !one)) return null;
    const athleteId = (history ?? one)![1]!;
    if (!this.adminAthletes.some((a) => a.id === athleteId)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (history) {
      const rows = this.sportsRows.filter((r) => r.deportistaId === athleteId).map((r) => this.sportsRowView(r));
      return { status: 200, body: rows.sort((a, b) => b.anio - a.anio) };
    }
    const seasonId = one![2]!;
    if (!this.seasons.some((t) => t.id === seasonId)) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const row = this.sportsRows.find((r) => r.deportistaId === athleteId && r.temporadaId === seasonId);
    if (!row) return this.error(404, 'DEPORTISTA_TEMPORADA_NO_ENCONTRADA', 'El deportista no tiene datos deportivos en esa temporada.');
    return { status: 200, body: this.sportsRowView(row) };
  }

  /**
   * Mirrors PUT /admin/deportistas/{id} (DeportistaActualizacion, a COMPLETE replacement): any other property -> 400
   * SOLICITUD_INVALIDA, bean validation (400 VALIDACION, the revision is required), 404, the revision (409 EDICION_DESACTUALIZADA,
   * BEFORE any uniqueness rule and even when the data already match), then DNI/CUIL uniqueness only when the value changes and
   * ignoring the athlete itself. A write with no change does not move the revision; a real one does. `activo` is never touched.
   */
  private updateAthlete(id: string, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (Object.keys(input).some((k) => ![...ATHLETE_FIELDS, 'versionEsperada'].includes(k))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const bad = { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    const revision = input.versionEsperada;
    if (revision === undefined || revision === null) return bad;
    if (typeof revision !== 'string' || !/^[0-9]{1,19}$/.test(revision)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const text = (v: unknown) => (typeof v === 'string' ? v.trim() : '');
    const optional = (v: unknown) => (text(v) === '' ? null : text(v));
    const dniRaw = text(input.dni);
    const dni = dniRaw.replace(/[.\s]/g, '');
    const nombre = text(input.nombre);
    const apellido = text(input.apellido);
    if (dniRaw === '' || dniRaw.length > 20 || !/^[0-9]{7,9}$/.test(dni) || nombre === '' || apellido === '' || nombre.length > 100 || apellido.length > 100) return bad;
    const cuilRaw = optional(input.cuil);
    if (cuilRaw !== null && (cuilRaw.length > 20 || !validCuil(cuilRaw))) return bad;
    const birth = optional(input.fechaNacimiento);
    if (birth !== null && (!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(birth) || birth >= new Date().toISOString().slice(0, 10))) return bad;
    const limits: Record<string, number> = { nacionalidad: 80, domicilio: 180, otrosDatosDomicilio: 250, localidad: 100, partido: 100, codigoPostal: 15, telefonoContacto: 40 };
    for (const [field, max] of Object.entries(limits)) if ((optional(input[field])?.length ?? 0) > max) return bad;
    const email = optional(input.emailFederativo);
    if (email !== null && (email.length > 180 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email))) return bad;
    const athlete = this.adminAthletes.find((a) => a.id === id);
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (String(athlete.version) !== revision) return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    const cuil = cuilRaw === null ? null : cuilRaw.replace(/[.\-\s]/g, '');
    if (dni !== athlete.dni) {
      const holder = this.adminAthletes.find((a) => a.dni === dni && a.id !== id);
      if (holder) return holder.activo ? this.error(409, 'DNI_DUPLICADO', 'Ya existe un deportista con ese DNI.') : this.error(409, 'DNI_RESERVADO_POR_INACTIVO', 'Ya existe un deportista inactivo con ese DNI.');
    }
    if (cuil !== null && cuil !== athlete.cuil && this.adminAthletes.some((a) => a.cuil === cuil && a.id !== id)) return this.error(409, 'CUIL_DUPLICADO', 'Ya existe un deportista con ese CUIL.');
    const next = {
      dni,
      nombre,
      apellido,
      cuil,
      fechaNacimiento: birth,
      nacionalidad: optional(input.nacionalidad),
      domicilio: optional(input.domicilio),
      otrosDatosDomicilio: optional(input.otrosDatosDomicilio),
      localidad: optional(input.localidad),
      partido: optional(input.partido),
      codigoPostal: optional(input.codigoPostal),
      telefonoContacto: optional(input.telefonoContacto),
      emailFederativo: email === null ? null : email.toLowerCase(),
    };
    const changed = (Object.keys(next) as (keyof typeof next)[]).some((key) => athlete[key] !== next[key]);
    if (changed) {
      Object.assign(athlete, next);
      athlete.version += 1;
    }
    return { status: 200, body: this.athleteDetail(athlete) };
  }

  /** Mirrors POST /admin/deportistas/{id}/activar|desactivar: 404, the revision (even when the state already matches), then an idempotent change that moves the revision only when the state really changes. */
  private writeAthleteStatus(id: string, action: 'activar' | 'desactivar', body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (Object.keys(input).some((k) => k !== 'versionEsperada')) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (input.versionEsperada === undefined || input.versionEsperada === null) {
      return { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'x', mensaje: 'detalle del servidor' }] } };
    }
    if (typeof input.versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(input.versionEsperada)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const athlete = this.adminAthletes.find((a) => a.id === id);
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    if (String(athlete.version) !== input.versionEsperada) return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    const target = action === 'activar';
    if (athlete.activo !== target) {
      athlete.activo = target;
      athlete.version += 1;
      if (!target) this.closeOpen((r) => r.athleteId === athlete.id, 'DEPORTISTA_INACTIVO');
    }
    return { status: 200, body: this.athleteDetail(athlete) };
  }

  /** Mirrors GET /admin/deportistas: `estado` defaults to ACTIVOS (unknown -> 400), «contains» search over names and DNI prefix, order apellido, nombre, id. */
  private listAthletes(params: URLSearchParams): { status: number; body?: unknown } {
    const estado = (params.get('estado') ?? '').trim() || 'ACTIVOS';
    if (!['TODOS', 'ACTIVOS', 'INACTIVOS'].includes(estado)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const search = (params.get('busqueda') ?? '').trim().slice(0, 100).toLowerCase();
    const digits = search.replace(/[.\s]/g, '');
    const dniSearch = /^[0-9]+$/.test(digits) ? digits : '';
    const rows = this.adminAthletes
      .filter((a) => (estado === 'TODOS' ? true : estado === 'ACTIVOS' ? a.activo : !a.activo))
      .filter(
        (a) =>
          search === '' ||
          [a.apellido, a.nombre, `${a.nombre} ${a.apellido}`, `${a.apellido} ${a.nombre}`].some((v) => v.toLowerCase().includes(search)) ||
          (dniSearch !== '' && a.dni.startsWith(dniSearch)),
      )
      .sort((a, b) => a.apellido.toLowerCase().localeCompare(b.apellido.toLowerCase()) || a.nombre.toLowerCase().localeCompare(b.nombre.toLowerCase()) || a.id.localeCompare(b.id));

    // The data of ONE season (the asked one, or the active one); category and division filter BEFORE paginating.
    const asked = params.get('temporadaId');
    const season = asked ? this.seasons.find((s) => s.id === asked) : this.seasons.find((s) => s.activa);
    if (asked && !season) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const ofSeason = this.sportsRows.filter((r) => r.temporadaId === season?.id);
    const same = (value: string | null, wanted: string) => wanted === '' || (value ?? '').toLowerCase() === wanted.toLowerCase();
    const category = (params.get('categoria') ?? '').trim();
    const division = (params.get('divisional') ?? '').trim();
    const filtered = rows.filter((a) => {
      if (category === '' && division === '') return true;
      const row = ofSeason.find((r) => r.deportistaId === a.id);
      return row !== undefined && same(row.categoria, category) && same(row.divisional, division);
    });
    const options = (values: (string | null)[]) => [...new Set(values.filter((v): v is string => !!v))].sort((a, b) => a.localeCompare(b));
    const page = this.page(filtered, params);
    // Season data, states and options only on demand, as in the backend.
    if (params.get('incluirEstados') !== 'true') {
      const plain = { deportivo: null, estadoDni: null, apto: null, empadronamiento: null };
      const contenido = page.contenido.map((a) => ({ id: a.id, nombre: a.nombre, apellido: a.apellido, dniEnmascarado: maskDni(a.dni), activo: a.activo, ...plain }));
      return { status: 200, body: { ...page, contenido, temporadaId: null, categorias: null, divisionales: null, modulos: null } };
    }
    // The options are those of the athletes of the chosen status.
    const offered = ofSeason.filter((r) => this.adminAthletes.some((a) => a.id === r.deportistaId && (estado === 'TODOS' || a.activo === (estado === 'ACTIVOS'))));
    const { documentos, empadronamiento } = this.listModules;
    return {
      status: 200,
      body: {
        ...page,
        // DeportistaResumen: the DNI is MASKED and nothing else of the detail travels.
        contenido: page.contenido.map((a) => {
          const row = ofSeason.find((r) => r.deportistaId === a.id);
          return {
            id: a.id,
            nombre: a.nombre,
            apellido: a.apellido,
            dniEnmascarado: maskDni(a.dni),
            activo: a.activo,
            deportivo: row ? { categoria: row.categoria, rama: row.rama, divisional: row.divisional, numeroCorredor: row.numeroCorredor } : null,
            estadoDni: documentos ? this.listDniState(a.id) : null,
            apto: documentos && season ? (this.listAptos.get(`${a.id}:${season.id}`) ?? 'FALTA') : null,
            empadronamiento: empadronamiento && season ? (this.enrollmentOf(a.id, season.id)?.estado ?? 'SIN_TRAMITE') : null,
          };
        }),
        temporadaId: season?.id ?? null,
        categorias: options(offered.map((r) => r.categoria)),
        divisionales: options(offered.map((r) => r.divisional)),
        modulos: this.listModules,
      },
    };
  }

  /** Which modules the athlete list reports as enabled. */
  listModules = { documentos: true, empadronamiento: true };

  private listAptos = new Map<string, string>();

  /** The apto state the list shows for one athlete in one season (FALTA otherwise). */
  setListApto(athleteId: string, seasonId: string, state: string) {
    this.listAptos.set(`${athleteId}:${seasonId}`, state);
  }

  /** The worst side of the athlete's DNI, as the backend reduces it. */
  private listDniState(athleteId: string): string {
    const states: string[] = ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO'].map((tipo) => {
      const found = (this.documents.get(athleteId) ?? []).filter((d) => d.tipo === tipo).at(-1)?.estado;
      return found === 'APROBADO' ? 'CUMPLIDO' : found === 'CARGADO' ? 'EN_REVISION' : found === 'OBSERVADO' ? 'OBSERVADO' : 'FALTA';
    });
    return ['OBSERVADO', 'FALTA', 'EN_REVISION'].find((s) => states.includes(s)) ?? 'CUMPLIDO';
  }

  private familyDetail(f: FakeFamily) {
    return { id: f.id, nombreReferencia: f.nombreReferencia, activa: f.activa, tutores: f.tutores.map((t) => this.tutorSummary(t, f.id)), version: String(f.version) };
  }

  private page<T>(items: T[], params: URLSearchParams) {
    const size = Number(params.get('size') ?? 20);
    const page = Number(params.get('page') ?? 0);
    return { contenido: items.slice(page * size, page * size + size), pagina: page, tamanio: size, totalElementos: items.length };
  }

  /**
   * Mirrors /api/admin/deportistas/{id}/vinculos-tutores: GET (open ones by default, `historial=true` adds closed ones, newest first),
   * POST (the idempotent alta: flag 503, key, strict body, 404, replay, the four revisions, states, duplicate), PUT {id} (type) and
   * POST {id}/revocar. A closed responsibility is never reopened or edited.
   */
  private responsablesAdminRoute(method: string, path: string, params: URLSearchParams, current: FakeUser | undefined, body?: unknown, idempotencyKey: string | null = null): { status: number; body?: unknown } | null {
    const match = /^\/admin\/deportistas\/([^/]+)\/vinculos-tutores(?:\/([^/]+)(\/revocar)?)?$/.exec(path);
    if (!match) return null;
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
    const athlete = this.adminAthletes.find((a) => a.id === match[1]);
    const itemId = match[2];
    if (method === 'get' && !itemId) {
      if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      const historial = params.get('historial') === 'true';
      const rows = this.responsables
        .filter((r) => r.athleteId === athlete.id && (historial || r.cerradoEn === null))
        .sort((a, b) => b.creadoEn.localeCompare(a.creadoEn) || b.id.localeCompare(a.id))
        .map((r) => this.responsableView(r));
      return { status: 200, body: this.page(rows, params) };
    }
    if (method === 'post' && !itemId) return this.createResponsable(athlete, body, idempotencyKey);
    if (!itemId || (method !== 'put' && !(method === 'post' && match[3]))) return null;
    const item = this.responsables.find((r) => r.id === itemId && r.athleteId === match[1]);
    if (!athlete || !item) return this.error(404, 'RESPONSABLE_NO_ENCONTRADO', 'El responsable no existe.');
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = method === 'put' ? ['tipo', 'versionEsperada'] : ['versionEsperada'];
    if (Object.keys(input).some((k) => !allowed.includes(k)) || typeof input.versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(input.versionEsperada)
      || (method === 'put' && !Object.hasOwn(input, 'tipo'))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const tipos = ['MADRE', 'PADRE', 'TUTOR_LEGAL', 'OTRO_RESPONSABLE', 'SIN_DETERMINAR'];
    if (method === 'put' && input.tipo !== null && !tipos.includes(input.tipo as string)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (String(item.version) !== input.versionEsperada) return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    if (item.cerradoEn !== null) return this.error(409, 'ESTADO_INCOMPATIBLE', 'El estado actual no permite esta operación.');
    if (method === 'put') {
      if (item.tipo !== input.tipo) {
        item.tipo = input.tipo as FakeResponsableTipo;
        item.version += 1;
      }
    } else {
      this.closeOpen((r) => r.id === item.id, 'REVOCACION_ADMIN');
    }
    return { status: 200, body: this.responsableView(item) };
  }

  private createResponsable(athlete: FakeAdminAthlete | undefined, body: unknown, key: string | null): { status: number; body?: unknown } {
    if (!this.altaEnabled) return this.error(503, 'ALTA_RESPONSABLES_DESHABILITADA', 'El alta de responsables no está habilitada.');
    if (key === null || !UUID_FORMAT.test(key)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    const input = (body ?? {}) as Record<string, unknown>;
    const allowed = ['tutorId', 'tipo', 'versionFamilia', 'versionDeportista', 'versionTutor', 'versionVinculos'];
    const revisions = ['versionFamilia', 'versionDeportista', 'versionTutor', 'versionVinculos'];
    const tipos = ['MADRE', 'PADRE', 'TUTOR_LEGAL', 'OTRO_RESPONSABLE', 'SIN_DETERMINAR'];
    if (Object.keys(input).some((k) => !allowed.includes(k)) || typeof input.tutorId !== 'string'
      || revisions.some((k) => typeof input[k] !== 'string' || !/^[0-9]{1,19}$/.test(input[k]))
      || (input.tipo !== undefined && input.tipo !== null && !tipos.includes(input.tipo as string))) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    const tipo = (input.tipo ?? null) as FakeResponsableTipo;
    const huella = `${athlete.id}|${input.tutorId}|${tipo ?? '-'}`;
    const previous = this.altaKeys.get(key);
    if (previous) {
      if (previous.huella !== huella) return this.error(409, 'IDEMPOTENCY_KEY_REUTILIZADA', 'La clave de idempotencia ya se usó con otro contenido.');
      return { status: 201, body: this.responsableView(this.responsables.find((r) => r.id === previous.id)!) };
    }
    const found = this.findTutor(input.tutorId);
    if (!found) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.');
    const { tutor, family } = found;
    const stale: { campo: string; mensaje: string }[] = [];
    if (String(family.version) !== input.versionFamilia) stale.push({ campo: 'versionFamilia', mensaje: 'La revisión de la familia cambió.' });
    if (String(athlete.version) !== input.versionDeportista) stale.push({ campo: 'versionDeportista', mensaje: 'La revisión del deportista cambió.' });
    if (String(tutor.version ?? 0) !== input.versionTutor) stale.push({ campo: 'versionTutor', mensaje: 'La revisión del tutor cambió.' });
    if (String(this.adminLinkVersions.get(athlete.id) ?? athlete.version) !== input.versionVinculos) stale.push({ campo: 'versionVinculos', mensaje: 'La revisión de los vínculos del deportista cambió.' });
    if (stale.length > 0) return { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.', detalles: stale } };
    const linked = this.adminLinks.some((l) => l.familyId === family.id && l.athleteId === athlete.id && l.estado === 'ACTIVO');
    if (!family.activa || !athlete.activo || !tutor.activo || !linked) return this.error(409, 'ESTADO_INCOMPATIBLE', 'El estado actual no permite esta operación.');
    if (this.responsables.some((r) => r.athleteId === athlete.id && r.tutorId === tutor.id && r.cerradoEn === null)) {
      return this.error(409, 'RESPONSABLE_YA_VIGENTE', 'El tutor ya es responsable vigente del deportista.');
    }
    const created = this.addResponsable(athlete.id, family.id, { nombre: tutor.nombre, apellido: tutor.apellido, tipo, tutorId: tutor.id, creadoEn: '2026-05-01T12:00:00Z' });
    this.altaKeys.set(key, { huella, id: created.id });
    return { status: 201, body: this.responsableView(created) };
  }

  /** Mirrors POST /admin/tutores/{id}/activar|desactivar: 404, the revision (even when the state already matches), then an idempotent change; deactivating closes its open responsibilities. */
  private writeTutorStatus(id: string, action: 'activar' | 'desactivar', body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (Object.keys(input).some((k) => k !== 'versionEsperada') || typeof input.versionEsperada !== 'string' || !/^[0-9]{1,19}$/.test(input.versionEsperada)) {
      return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    }
    const found = this.findTutor(id);
    if (!found) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.');
    const { tutor, family } = found;
    if (String(tutor.version ?? 0) !== input.versionEsperada) return this.error(409, 'EDICION_DESACTUALIZADA', 'El registro fue modificado. Es necesario volver a cargarlo antes de guardar.');
    const target = action === 'activar';
    if (tutor.activo !== target) {
      tutor.activo = target;
      tutor.version = (tutor.version ?? 0) + 1;
      if (!target) this.closeOpen((r) => r.tutorId === tutor.id, 'TUTOR_INACTIVO');
    }
    return { status: 200, body: this.tutorFull(tutor, family.id) };
  }

  private invitationsRoute(
    method: string,
    path: string,
    params: URLSearchParams,
    body: unknown,
    current: FakeUser | undefined,
    idempotencyKey: string | null = null,
  ): { status: number; body?: unknown } | null {
    const unavailable = () => this.error(400, 'INVITACION_NO_DISPONIBLE', 'La invitación no está disponible.');
    const pending = (token: unknown) => this.invitations.find((i) => i.token === token && this.statusOf(i) === 'PENDIENTE');

    if (method === 'post' && path === '/auth/invitaciones/validar') {
      const invitation = pending((body as { token?: string }).token);
      if (!invitation) return unavailable();
      return { status: 200, body: { valida: true, escuelaNombre: 'Banfield Patín Carrera', emailSugerido: invitation.emailSugerido, expiraEn: invitation.expiraEn } };
    }

    if (method === 'post' && path === '/auth/registro/invitacion') {
      const input = body as { token: string; nombre: string; apellido: string; email: string; password: string };
      const invitation = pending(input.token);
      if (!invitation) return unavailable();
      if (input.password.length < 10) {
        return { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Datos inválidos.', detalles: [{ campo: 'password', mensaje: 'La contraseña no cumple la política.' }] } };
      }
      if (this.users.has(input.email)) return this.error(409, 'EMAIL_YA_REGISTRADO', 'Ya existe una cuenta con ese correo.');
      const user: FakeUser = { id: `u-${++this.counter}`, nombre: input.nombre, apellido: input.apellido, email: input.email, password: input.password, rol: 'FAMILIA' };
      this.users.set(user.email, user);
      invitation.usadoEn = new Date().toISOString();
      // 201 and, deliberately, no session: the person signs in afterwards through /auth/login.
      return { status: 201, body: this.identity(user, false) };
    }

    if (!path.startsWith('/admin/')) return null;
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');

    if (method === 'get' && path === '/admin/familias') {
      const search = (params.get('busqueda') ?? '').toLowerCase();
      return { status: 200, body: this.page(this.families.filter((f) => f.nombreReferencia.toLowerCase().includes(search)), params) };
    }
    if (method === 'get' && path === '/admin/familias/listado') {
      // Mirrors the real endpoint: estado TODOS|ACTIVOS|INACTIVOS (unknown -> 400), case-insensitive name search
      // (trimmed, at most 100 characters) and the backend order `lower(nombre), id`.
      const estado = (params.get('estado') ?? '').trim() || 'TODOS';
      if (!['TODOS', 'ACTIVOS', 'INACTIVOS'].includes(estado)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      // With `incluirIntegrantes=true` the search ignores accents and reaches the names that the row carries.
      const members = params.get('incluirIntegrantes') === 'true';
      const plain = (text: string) => (members ? text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/\s+/g, ' ') : text).toLowerCase();
      const search = plain((params.get('busqueda') ?? '').trim().slice(0, 100));
      const rows = this.families
        .filter((f) => (estado === 'TODOS' ? true : estado === 'ACTIVOS' ? f.activa : !f.activa))
        .map((f) => ({ ...f, ...(members ? this.familyMembers(f) : { tutores: [], deportistas: [] }) }))
        .filter((f) => [f.nombreReferencia, ...[...f.tutores, ...f.deportistas].map((m) => `${m.nombre} ${m.apellido} ${m.nombre}`)].some((text) => plain(text).includes(search)))
        .sort((a, b) => a.nombreReferencia.toLowerCase().localeCompare(b.nombreReferencia.toLowerCase()) || a.id.localeCompare(b.id))
        .map(({ id, nombreReferencia, activa, cantidadTutores, cantidadDeportistasActivos, tutores, deportistas }) => ({
          id, nombreReferencia, activa, cantidadTutores, cantidadDeportistasActivos, ...(members ? { tutores, deportistas } : {}),
        }));
      return { status: 200, body: this.page(rows, params) };
    }
    const accounts = this.accountsRoute(method, path);
    if (accounts) return accounts;
    const links = this.linksRoute(method, path, body);
    if (links) return links;
    const detail = /^\/admin\/familias\/([^/]+)$/.exec(path);
    if (method === 'get' && detail) {
      const family = this.families.find((f) => f.id === detail[1]);
      if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
      return { status: 200, body: this.familyDetail(family) };
    }
    const tutorDetail = /^\/admin\/tutores\/([^/]+)$/.exec(path);
    if (method === 'get' && tutorDetail) {
      const found = this.findTutor(tutorDetail[1]!);
      if (!found) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.');
      return { status: 200, body: this.tutorFull(found.tutor, found.family.id) };
    }
    if (method === 'put' && tutorDetail) return this.updateTutor(tutorDetail[1]!, body);
    const tutorStatus = /^\/admin\/tutores\/([^/]+)\/(activar|desactivar)$/.exec(path);
    if (method === 'post' && tutorStatus) return this.writeTutorStatus(tutorStatus[1]!, tutorStatus[2] as 'activar' | 'desactivar', body);
    const tutorCreate = /^\/admin\/familias\/([^/]+)\/tutores$/.exec(path);
    if (method === 'post' && tutorCreate) return this.createTutor(tutorCreate[1]!, body);
    const familyWrite = /^\/admin\/familias\/([^/]+)(?:\/(activar|desactivar))?$/.exec(path);
    if ((method === 'put' && familyWrite && !familyWrite[2]) || (method === 'post' && familyWrite?.[2])) {
      return this.writeFamily(familyWrite[1]!, familyWrite[2] as 'activar' | 'desactivar' | undefined, body);
    }
    if (method === 'post' && path === '/admin/familias') {
      // Mirrors FamiliaSolicitud: only nombreReferencia, @NotBlank, at most 150 characters, the backend strips it.
      const input = (body ?? {}) as Record<string, unknown>;
      if (Object.keys(input).some((k) => k !== 'nombreReferencia')) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      const name = typeof input.nombreReferencia === 'string' ? input.nombreReferencia.trim() : '';
      if (name === '' || name.length > 150) {
        return { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: [{ campo: 'nombreReferencia', mensaje: 'detalle del servidor' }] } };
      }
      return { status: 201, body: this.familyDetail(this.addFamily(name)) };
    }
    if (method === 'get' && path === '/admin/deportistas') return this.listAthletes(params);
    if (method === 'post' && path === '/admin/deportistas') return this.createAthlete(body);
    const athleteDetail = /^\/admin\/deportistas\/([^/]+)$/.exec(path);
    if (method === 'get' && athleteDetail) {
      const athlete = this.adminAthletes.find((a) => a.id === athleteDetail[1]);
      if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      return { status: 200, body: this.athleteDetail(athlete) };
    }
    if (method === 'get' && path === '/admin/temporadas') return { status: 200, body: this.seasonPage(params) };
    if (method === 'post' && path === '/admin/temporadas') return this.createSeason(body);
    const preparation = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/presentacion-federativa\/([A-Z]+)(\/envios(\/([^/]+)\/resolucion)?)?$/.exec(path);
    if (preparation && (method === 'get' || method === 'post')) {
      return this.preparationRoute(method, `${preparation[1]}:${preparation[2]}:${preparation[3]}`, preparation[4] ?? '', body);
    }
    const apto = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/apto-presentacion(\/transicion)?$/.exec(path);
    if (apto && (method === 'get' || method === 'post')) return this.aptoPresentationRoute(method, apto[1]!, apto[2]!, apto[3] ?? '', body);
    const transferSummary = /^\/admin\/temporadas\/([^/]+)\/transferencias-federacion$/.exec(path);
    if (transferSummary && method === 'get') {
      if (!this.seasons.some((s) => s.id === transferSummary[1])) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
      return { status: 200, body: this.transferSummary(transferSummary[1]!) };
    }
    const transferRoute = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/licencias\/([^/]+)\/transferencia-federacion(\/[^/]+\/anulacion)?$/.exec(path);
    if (transferRoute && method === 'post') return this.transferWrite(transferRoute[1]!, transferRoute[2]!, transferRoute[3]!, transferRoute[4] ?? '', body);
    const tariff = /^\/admin\/temporadas\/([^/]+)\/aranceles(?:\/([^/]+))?$/.exec(path);
    if (tariff && (method === 'get' || method === 'put')) return this.tariffRoute(method, tariff[1]!, tariff[2] ?? '', body);
    const receiptUpload = /^\/admin\/deportistas\/([^/]+)\/comprobantes-pago$/.exec(path);
    if (receiptUpload && method === 'post') return this.uploadReceipt(receiptUpload[1]!, body, idempotencyKey);
    const licenseRoute = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/licencias(\/cambio|\/[^/]+\/(?:transicion|efectivizar|cancelar|pago))?$/.exec(path);
    if (licenseRoute && (method === 'get' || method === 'post')) return this.licenseRoute(method, licenseRoute[1]!, licenseRoute[2]!, licenseRoute[3] ?? '', body);
    const enrollmentFicha = /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/empadronamiento(\/transicion)?$/.exec(path);
    if (enrollmentFicha && (method === 'get' || method === 'post')) return this.enrollmentRoute(method, enrollmentFicha[1]!, enrollmentFicha[2]!, enrollmentFicha[3] ?? '', body);
    const checklistRoute = method === 'get' ? /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/checklist-federativo$/.exec(path) : null;
    if (checklistRoute) return this.checklistRoute(checklistRoute[1]!, checklistRoute[2]!);
    const enrollmentPanel = method === 'get' ? /^\/admin\/temporadas\/([^/]+)\/empadronamientos$/.exec(path) : null;
    if (enrollmentPanel) return this.enrollmentPanel(enrollmentPanel[1]!, params);
    const seasonActivation = /^\/admin\/temporadas\/([^/]+)\/activar$/.exec(path);
    if (method === 'post' && seasonActivation) return this.activateSeason(seasonActivation[1]!, body);
    const sports = this.sportsRoute(method, path, body);
    if (sports) return sports;
    const athleteWrite = /^\/admin\/deportistas\/([^/]+)(?:\/(activar|desactivar))?$/.exec(path);
    if (method === 'put' && athleteWrite && !athleteWrite[2]) return this.updateAthlete(athleteWrite[1]!, body);
    if (method === 'post' && athleteWrite?.[2]) return this.writeAthleteStatus(athleteWrite[1]!, athleteWrite[2] as 'activar' | 'desactivar', body);
    if (method === 'get' && path === '/admin/invitaciones') {
      const wanted = params.get('estado');
      const family = params.get('familiaId');
      const rows = this.invitations
        .filter((i) => (!wanted || this.statusOf(i) === wanted) && (!family || i.familyId === family))
        .map((i) => this.view(i));
      return { status: 200, body: this.page(rows.reverse(), params) };
    }
    if (method === 'post' && path === '/admin/invitaciones') {
      const input = body as { familiaId?: string; nuevaFamilia?: { nombreReferencia: string }; emailSugerido?: string; diasVigencia?: number };
      const allowed = ['familiaId', 'tutorId', 'nuevaFamilia', 'emailSugerido', 'diasVigencia'];
      if (Object.keys(input).some((k) => !allowed.includes(k)) || !!input.familiaId === !!input.nuevaFamilia) {
        return this.error(400, 'VALIDACION', 'Indicá familiaId o nuevaFamilia, pero no ambos ni ninguno.');
      }
      if (input.diasVigencia !== undefined && (input.diasVigencia < 1 || input.diasVigencia > 30)) {
        return this.error(400, 'VALIDACION', 'La vigencia pedida supera el máximo permitido de 30 días.');
      }
      let family = this.families.find((f) => f.id === input.familiaId);
      if (input.nuevaFamilia) family = this.addFamily(input.nuevaFamilia.nombreReferencia);
      if (!family) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
      const token = this.seedInvitation({ status: 'PENDIENTE', family: family.nombreReferencia, email: input.emailSugerido ?? null });
      const invitation = this.invitations.find((i) => i.token === token)!;
      invitation.creadoEn = new Date().toISOString();
      invitation.expiraEn = new Date(Date.now() + (input.diasVigencia ?? 7) * DAY).toISOString();
      return {
        status: 201,
        body: {
          id: invitation.id,
          estado: 'PENDIENTE',
          token,
          enlaceRegistro: this.frontendBase ? `${this.frontendBase}/registro/invitacion#${token}` : null,
          expiraEn: invitation.expiraEn,
          familia: family,
          emailSugerido: invitation.emailSugerido,
        },
      };
    }
    const revoke = /^\/admin\/invitaciones\/([^/]+)\/revocar$/.exec(path);
    if (method === 'post' && revoke) {
      const invitation = this.invitations.find((i) => i.id === revoke[1]);
      if (!invitation) return this.error(404, 'INVITACION_NO_ENCONTRADA', 'La invitación no existe.');
      const status = this.statusOf(invitation);
      if (status === 'USADA') return this.error(409, 'INVITACION_NO_REVOCABLE', 'La invitación ya fue utilizada y no puede revocarse.');
      if (status !== 'REVOCADA') invitation.revocadaEn = new Date().toISOString();
      return { status: 200, body: this.view(invitation) };
    }
    return null;
  }

  // ---------- family portal (read-only) ----------

  addPortalFamily(id: string, nombreReferencia: string | null, tutores: FakeTutor[] = []): this {
    this.portalFamilies.set(id, { id, nombreReferencia, activa: true, tutores, links: new Map() });
    return this;
  }

  setPortalFamilyActive(id: string, activa: boolean): this {
    const family = this.portalFamilies.get(id);
    if (!family) throw new Error(`Unknown portal family ${id}`);
    family.activa = activa;
    return this;
  }

  addAthlete(athlete: Omit<FakeAthlete, 'id'>): FakeAthlete {
    const created = { ...athlete, id: `00000000-0000-4000-8000-${String(++this.counter).padStart(12, '0')}` }; // UUID, like the real ids
    this.athletes.set(created.id, created);
    return created;
  }

  /** Replaces the stored contact and advances the revision, like a change made by somebody else (the first call sets revision 0). */
  setAthleteContact(athleteId: string, data: Record<string, string>): this {
    const previous = this.contacts.get(athleteId);
    this.contacts.set(athleteId, { data: { ...data }, version: previous ? previous.version + 1 : 0 });
    return this;
  }

  /** Mirrors GET/PUT /api/familia/deportistas/{id}/contacto: own ACTIVE link, direct edit only for an active, exclusive athlete. */
  private contactRoute(method: string, id: string, family: { id: string; activa: boolean; links: Map<string, boolean> } | undefined, body: unknown) {
    if (method === 'put' && !this.contactEnabled) return this.error(503, 'AUTOSERVICIO_CONTACTO_DESHABILITADO');
    if (!UUID_FORMAT.test(id)) return this.error(400, 'SOLICITUD_INVALIDA');
    const athlete = family && family.activa && family.links.get(id) === true ? this.athletes.get(id) : undefined;
    if (!family || !athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
    const editable = athlete.activo && ![...this.portalFamilies.values()].some((f) => f.id !== family.id && f.links.get(id) === true);
    const stored = this.contacts.get(id) ?? { data: {}, version: 0 };
    if (method === 'put') {
      const { versionEsperada, ...data } = body as Record<string, string>;
      const allowed = ['domicilio', 'otrosDatosDomicilio', 'localidad', 'partido', 'codigoPostal', 'telefonoContacto'];
      if (Object.keys(data).some((k) => !allowed.includes(k))) return this.error(400, 'SOLICITUD_INVALIDA');
      if (!editable) return this.error(409, 'CONTACTO_REQUIERE_SOLICITUD');
      if (versionEsperada !== String(stored.version)) return this.error(409, 'EDICION_DESACTUALIZADA');
      this.setAthleteContact(id, data);
    }
    const now = this.contacts.get(id) ?? stored;
    const empty = { domicilio: null, otrosDatosDomicilio: null, localidad: null, partido: null, codigoPostal: null, telefonoContacto: null };
    return { status: 200, body: { habilitado: this.contactEnabled, editable, ...empty, ...now.data, version: String(now.version) } };
  }

  /** Sends an open correction back to the family, like the admin resolution that C5-3 will add. */
  observeCorrection(id: string, motivoCodigo: string, motivoDetalle: string): void {
    const found = this.corrections.find((c) => c.id === id);
    if (!found) throw new Error(`Unknown correction ${id}`);
    Object.assign(found, { estado: 'OBSERVADA', motivoCodigo, motivoDetalle, version: found.version + 1 });
  }

  /** The proposal of one type, or null when the body does not respect the closed contract. Blank = not proposed. */
  private correctionData(tipo: FakeCorreccion['tipo'], block: unknown): Record<string, string> | null {
    if (!block || typeof block !== 'object') return null;
    const entries = Object.entries(block as Record<string, unknown>);
    if (entries.some(([k, v]) => !CORRECTION_FIELDS[tipo].includes(k) || typeof v !== 'string')) return null;
    const data = Object.fromEntries((entries as [string, string][]).map(([k, v]): [string, string] => [k, v.trim()]).filter(([, v]) => v !== ''));
    if (data.dni) data.dni = normalizeDni(data.dni);
    return tipo !== 'CORRECCION_CONTACTO' && Object.keys(data).length === 0 ? null : data;
  }

  /** Mirrors /api/familia/solicitudes/correcciones: own family only, closed bodies, revision as a decimal string. */
  private correctionsRoute(
    method: string,
    id: string | undefined,
    params: URLSearchParams,
    current: FakeUser,
    family: { id: string; activa: boolean; links: Map<string, boolean> } | undefined,
    body: unknown,
    idempotencyKey: string | null,
  ): { status: number; body?: unknown } {
    if (!this.correctionsEnabled) return this.error(503, 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO');
    const notFound = () => this.error(404, 'SOLICITUD_NO_ENCONTRADA');
    if (!family?.activa) return notFound();
    const input = (body ?? {}) as Record<string, unknown>;
    const open = (c: FakeCorreccion) => c.estado === 'PENDIENTE' || c.estado === 'OBSERVADA';
    // C5-4: only an active VERIFICADO adult of the family; one with an account only from that account.
    const eligibleAdult = (tutorId: string) => this.adults.find((a) => a.id === tutorId && a.familyId === family.id && a.activo
      && a.estado === 'VERIFICADO' && !a.hasAccount && (a.ownerUserId === null || a.ownerUserId === current.id));
    const linked = (c: FakeCorreccion) => c.tutorId !== undefined ? !!eligibleAdult(c.tutorId) : family.links.get(c.deportistaId!) === true;
    const summary = (c: FakeCorreccion) => {
      const athlete = c.deportistaId !== undefined && linked(c) ? this.athletes.get(c.deportistaId) : undefined;
      const adult = c.tutorId !== undefined ? eligibleAdult(c.tutorId) : undefined;
      return {
        id: c.id, tipo: c.tipo, estado: c.estado, version: String(c.version), creadaEn: c.creadaEn, actualizadaEn: c.actualizadaEn,
        ...(athlete ? { deportista: { nombre: athlete.nombre, apellido: athlete.apellido } } : {}),
        ...(adult ? { adulto: { nombre: adult.nombre, apellido: adult.apellido } } : {}),
      };
    };
    const detail = (c: FakeCorreccion) => {
      const base = { ...summary(c), ...(c.motivoCodigo ? { motivoCodigo: c.motivoCodigo } : {}) };
      if (!linked(c)) return base;
      const { dni, cuil, ...identity } = c.datos;
      const empty = Object.fromEntries(CORRECTION_FIELDS.CORRECCION_CONTACTO.map((f) => [f, null]));
      return {
        ...base,
        ...(c.motivoDetalle ? { motivoDetalle: c.motivoDetalle } : {}),
        ...(c.tutorId !== undefined ? { tutorId: c.tutorId } : { deportistaId: c.deportistaId }),
        ...(c.tipo !== 'CORRECCION_CONTACTO'
          ? { identidad: { ...identity, ...(dni ? { dniEnmascarado: maskDni(dni) } : {}), ...(c.tutorId === undefined ? { cuilPropuesto: !!cuil } : {}) } }
          : { contacto: { ...empty, ...c.datos } }),
      };
    };
    const own = this.corrections.filter((c) => c.familiaId === family.id);

    if (!id && method === 'get') {
      const pagina = Number(params.get('page') ?? 0);
      const tamanio = Number(params.get('size') ?? 20);
      const contenido = [...own].reverse().slice(pagina * tamanio, (pagina + 1) * tamanio).map(summary);
      return { status: 200, body: { contenido, pagina, tamanio, totalElementos: own.length } };
    }
    if (!id && method === 'post') {
      const tipo = input.tipo as FakeCorreccion['tipo'];
      const block = tipo === 'CORRECCION_CONTACTO' ? input.contacto : input.identidad;
      const datos = tipo in CORRECTION_FIELDS ? this.correctionData(tipo, block) : null;
      if (!idempotencyKey || !UUID_FORMAT.test(idempotencyKey) || !datos || Object.keys(input).length !== 3) return this.error(400, 'SOLICITUD_INVALIDA');
      const adulto = tipo === 'CORRECCION_IDENTIDAD_ADULTO';
      const subject = String(adulto ? input.tutorId : input.deportistaId);
      const huella = JSON.stringify([subject, tipo, datos]);
      const scope = `${current.id}|${idempotencyKey}`;
      const previous = this.correctionKeys.get(scope);
      if (previous) return previous.huella === huella ? { status: previous.status, body: previous.body } : this.error(409, 'OPERACION_NO_REPETIBLE');
      if (adulto ? !eligibleAdult(subject) : family.links.get(subject) !== true) return notFound();
      const same = own.find((c) => open(c) && (c.tutorId ?? c.deportistaId) === subject && c.tipo === tipo);
      if (same && JSON.stringify([subject, tipo, same.datos]) !== huella) return this.error(409, 'SOLICITUD_ABIERTA_DUPLICADA');
      if (!same && own.filter(open).length >= 5) return this.error(409, 'TOPE_SOLICITUDES_ALCANZADO');
      const now = new Date().toISOString();
      const record = same ?? { id: crypto.randomUUID(), familiaId: family.id, ...(adulto ? { tutorId: subject } : { deportistaId: subject }), tipo, estado: 'PENDIENTE' as const, version: 0, creadaEn: now, actualizadaEn: now, datos };
      if (!same) this.corrections.push(record);
      const result = { status: same ? 200 : 201, body: { id: record.id, estado: record.estado } };
      this.correctionKeys.set(scope, { huella, ...result });
      return result;
    }

    const found = own.find((c) => c.id === id);
    if (method === 'get') return found ? { status: 200, body: detail(found) } : notFound();
    const version = method === 'delete' ? params.get('versionEsperada') : input.versionEsperada;
    let datos: Record<string, string> | null = null;
    if (method === 'put') {
      const tipo: FakeCorreccion['tipo'] = !('identidad' in input) ? 'CORRECCION_CONTACTO'
        : found?.tutorId !== undefined ? 'CORRECCION_IDENTIDAD_ADULTO' : 'CORRECCION_IDENTIDAD';
      datos = this.correctionData(tipo, input.identidad ?? input.contacto);
      if (!datos || Object.keys(input).length !== 2 || (found && found.tipo !== tipo)) return this.error(400, 'SOLICITUD_INVALIDA');
    }
    if (typeof version !== 'string' || !/^[0-9]{1,19}$/.test(version)) return this.error(400, 'SOLICITUD_INVALIDA');
    if (!found) return notFound();
    if (version !== String(found.version)) return this.error(409, 'EDICION_DESACTUALIZADA');
    if (!open(found)) return this.error(409, 'ESTADO_INCOMPATIBLE');
    if (datos && !linked(found)) return notFound();
    Object.assign(found, { version: found.version + 1, actualizadaEn: new Date().toISOString(), estado: datos ? 'PENDIENTE' : 'CANCELADA', motivoCodigo: undefined, motivoDetalle: undefined });
    if (datos) found.datos = datos;
    return datos ? { status: 200, body: detail(found) } : { status: 204 };
  }

  linkAthlete(familyId: string, athleteId: string): this {
    const family = this.portalFamilies.get(familyId);
    if (!family || !this.athletes.has(athleteId)) throw new Error('Unknown family or athlete');
    family.links.set(athleteId, true);
    return this;
  }

  revokeLink(familyId: string, athleteId: string): this {
    this.portalFamilies.get(familyId)?.links.set(athleteId, false);
    return this;
  }

  enableDocumentUpload(maxBytes = 5_000_000): this {
    this.documentUpload = { enabled: true, maxBytes };
    return this;
  }

  /** A current (vigente) document of an athlete, as the server would list it. */
  seedDocument(athleteId: string, document: Partial<FakeDocument> & { tipo: string }): FakeDocument {
    const created: FakeDocument = {
      id: `00000000-0000-4000-9000-${String(++this.counter).padStart(12, '0')}`,
      estado: 'CARGADO',
      creadoEn: '2026-03-10T14:00:00Z',
      motivoObservacion: null,
      ...document,
    };
    this.documents.set(athleteId, [...(this.documents.get(athleteId) ?? []), created]);
    return created;
  }

  /** A season the athlete has data in, as `GET /familia/deportistas/{id}/temporadas` lists it. */
  addFamilySeason(athleteId: string, season: FakeSeason): this {
    this.familySeasons.set(athleteId, [...(this.familySeasons.get(athleteId) ?? []), { temporadaId: season.id, anio: season.anio, temporadaActiva: season.activa }]);
    return this;
  }

  /** A version of the apto, seeded directly: current by default, uploaded by `uploaderFamilyId`. */
  seedApto(athleteId: string, seasonId: string, data: Partial<Omit<FakeApto, 'id' | 'athleteId' | 'seasonId'>> = {}): FakeApto {
    const created: FakeApto = {
      id: `00000000-0000-4000-a000-${String(++this.counter).padStart(12, '0')}`,
      athleteId,
      seasonId,
      estado: 'CARGADO',
      fechaEmision: '2026-03-01',
      medicoNombre: 'Medico Sintetico',
      medicoMatricula: 'MP 0001',
      motivoObservacion: null,
      cargadoEn: '2026-03-10T14:00:00Z',
      version: '0',
      vigente: true,
      uploaderFamilyId: null,
      ...data,
    };
    this.aptos.push(created);
    return created;
  }

  aptosOf(athleteId: string): FakeApto[] {
    return this.aptos.filter((a) => a.athleteId === athleteId);
  }

  /** The apto changes behind the screen's back (another device or another administrator). */
  changeAptoBehindTheScenes(id: string, change: Partial<Pick<FakeApto, 'estado' | 'fechaEmision' | 'medicoNombre' | 'medicoMatricula' | 'motivoObservacion' | 'vigente'>>): void {
    const apto = this.aptos.find((a) => a.id === id);
    if (apto) {
      Object.assign(apto, change);
      apto.version = String(BigInt(apto.version) + 1n);
    }
  }

  /** Rows of the pending-documents inbox: the mock cannot derive them, so a test states exactly what the backend would return. */
  seedPendingInbox(rows: FakePendingDocument[]): this {
    this.pendingInbox = [...rows];
    return this;
  }

  documentsOf(athleteId: string): FakeDocument[] {
    return this.documents.get(athleteId) ?? [];
  }

  /**
   * The bytes the server will send for a document (GET /admin/deportistas/{id}/documentos/{documentId}/archivo), with the
   * Content-Type of the Blob and, by default, a neutral `attachment` name. A document without bytes gets a tiny PNG.
   */
  attachDocumentFile(documentId: string, file: Blob, disposition: string | null = defaultDisposition(file.type)): this {
    this.documentFiles.set(documentId, { file, disposition });
    return this;
  }

  /** Mirrors the list of current documents (GET /familia/... and GET /admin/deportistas/{id}/documentos): motivo only for OBSERVADO. */
  private currentDocumentsPage(athleteId: string, params: URLSearchParams, admin = false, familyId: string | null = null) {
    const apto = this.aptos
      .filter((a) => a.athleteId === athleteId && a.vigente)
      .map((a) => ({
        id: a.id,
        tipo: 'APTO_FISICO',
        estado: a.estado,
        creadoEn: a.cargadoEn,
        ...(admin ? { version: a.version } : {}),
        temporadaId: a.seasonId,
        vigente: true,
        fechaVencimiento: null,
        // The review reason of an apto only goes to ADMIN and to the family that uploaded this version (U21).
        motivoObservacion: a.estado === 'OBSERVADO' && (admin || (familyId !== null && a.uploaderFamilyId === familyId)) ? a.motivoObservacion : null,
      }));
    const contenido = [...this.documentsOf(athleteId).map(({ version, ...d }) => ({
      ...d,
      ...(admin ? { version: version ?? '0' } : {}),
      temporadaId: null,
      vigente: true,
      fechaVencimiento: d.fechaVencimiento ?? null,
      motivoObservacion: d.estado === 'OBSERVADO' ? d.motivoObservacion : null,
    })), ...apto];
    return { status: 200, body: { contenido, pagina: 0, tamanio: Number(params.get('size') ?? 20), totalElementos: contenido.length } };
  }

  /** Mirrors the PARTIAL checklist of the athlete's DNI (U20): the same four states, computed from the current documents. */
  private documentChecklist(athleteId: string) {
    const requisitos = ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO'].map((tipo) => {
      const doc = this.documentsOf(athleteId).find((d) => d.tipo === tipo);
      if (!doc) return { tipo, estado: 'FALTA', motivoObservacion: null };
      if (doc.estado === 'APROBADO') return { tipo, estado: 'CUMPLIDO', motivoObservacion: null };
      if (doc.estado === 'CARGADO') return { tipo, estado: 'EN_REVISION', motivoObservacion: null };
      if (doc.estado === 'OBSERVADO') return { tipo, estado: 'OBSERVADO', motivoObservacion: doc.motivoObservacion };
      return { tipo, estado: 'FALTA', motivoObservacion: null };
    });
    return { deportistaId: athleteId, parcial: true, alcance: 'DNI_DEPORTISTA', requisitos };
  }

  private adminOwnerExists(id: string, tutor: boolean): boolean {
    return tutor ? this.families.some((f) => f.tutores.some((t) => t.id === id)) : this.adminAthletes.some((a) => a.id === id);
  }

  /** Mirrors GET /api/admin/documentos/pendientes: ADMIN only, optional `titular`, oldest first (id breaks ties), page and size clamped. */
  private pendingInboxRoute(params: URLSearchParams, current: FakeUser | undefined): { status: number; body?: unknown } {
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
    const titular = params.get('titular');
    if (titular !== null && titular !== 'DEPORTISTA' && titular !== 'TUTOR') return this.error(400, 'SOLICITUD_INVALIDA', 'Solicitud inválida.');
    const page = Math.max(Number(params.get('page') ?? 0) || 0, 0);
    const size = Math.min(Math.max(Number(params.get('size') ?? 20) || 20, 1), 100);
    const rows = this.pendingInbox
      .filter((row) => titular === null || row.titularTipo === titular)
      .sort((a, b) => a.creadoEn.localeCompare(b.creadoEn) || a.id.localeCompare(b.id));
    return { status: 200, body: { contenido: rows.slice(page * size, page * size + size), pagina: page, tamanio: size, totalElementos: rows.length } };
  }

  /**
   * Mirrors the ADMIN document routes (U16): the list of current documents and the file of one of them. The file route requires the
   * CSRF header even though it is a GET (D2), then the session and the role; one 404 DOCUMENTO_NO_ENCONTRADO for an unknown athlete or a
   * document that is not a current one of THAT athlete. It is a MOCK: integrity and audit failures are simulated with `override`.
   */
  private adminDocumentsRoute(
    method: string,
    path: string,
    params: URLSearchParams,
    current: FakeUser | undefined,
    csrfHeader: string | null,
    body: unknown,
  ): { status: number; body?: unknown; headers?: Record<string, string> } | null {
    if (method === 'get' && path === '/admin/documentos/pendientes') return this.pendingInboxRoute(params, current);
    // Mirrors GET /admin/inicio (F9-2) with every module off and no season.
    if (method === 'get' && path === '/admin/inicio') {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
      const off = { temporada: null, documentosPorRevisar: null, aptosPendientes: null, empadronamientosSinTerminar: null, competencias: null };
      const escuela = this.identity(current, false).escuelaId;
      const solicitudesFamiliaresPendientes = !this.solicitudesFamiliaDisponibles ? null : [...this.solicitudesFamilia.values()]
        .filter((fila) => fila.detalle.estado === 'PENDIENTE' && this.solicitudDeEscuela(fila.detalle.id, escuela)).length;
      return { status: 200, body: { deportistasActivos: 0, ...off, solicitudesFamiliaresPendientes } };
    }
    // Mirrors GET /admin/deportistas/{id}/resumen (F9-1) with every module off and no season; tests that need blocks override it.
    const summary = method === 'get' ? /^\/admin\/deportistas\/([^/]+)\/resumen$/.exec(path) : null;
    if (summary) {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
      if (!this.adminOwnerExists(summary[1]!, false)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      const empty = { temporadas: [], temporadaId: null, familiasActivas: 0, deportivo: null, documentacion: null, apto: null, empadronamiento: null, participaciones: null };
      return { status: 200, body: { deportistaId: summary[1], ...empty } };
    }
    const checklist = method === 'get' ? /^\/admin\/deportistas\/([^/]+)\/checklist-documental$/.exec(path) : null;
    if (checklist) {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
      if (!this.adminOwnerExists(checklist[1]!, false)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      return { status: 200, body: this.documentChecklist(checklist[1]!) };
    }
    // The same routes for an athlete and, since U19, for a tutor (`tutores`): the owner kind decides the scope and the types.
    const adminApto = method === 'get' ? /^\/admin\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/apto-fisico$/.exec(path) : null;
    if (adminApto) {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
      if (!this.adminOwnerExists(adminApto[1]!, false)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      return this.aptoView(adminApto[1]!, adminApto[2]!, { admin: true });
    }
    const correction = method === 'put' ? /^\/admin\/deportistas\/([^/]+)\/documentos\/([^/]+)\/datos-apto$/.exec(path) : null;
    if (correction) {
      if (!csrfHeader || csrfHeader !== this.csrfToken) return this.error(403, 'CSRF_INVALIDO', 'Token CSRF ausente o inválido.');
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
      const target = this.aptos.find((a) => a.id === correction[2] && a.athleteId === correction[1]);
      return target ? this.correctApto(target, body) : this.error(404, 'DOCUMENTO_NO_ENCONTRADO');
    }
    const list = /^\/admin\/(deportistas|tutores)\/([^/]+)\/documentos$/.exec(path);
    const file = /^\/admin\/(deportistas|tutores)\/([^/]+)\/documentos\/([^/]+)\/archivo$/.exec(path);
    const review = /^\/admin\/(deportistas|tutores)\/([^/]+)\/documentos\/([^/]+)\/revision$/.exec(path);
    if (!(method === 'get' && (list || file)) && !(method === 'post' && review)) return null;
    if ((file || review) && (!csrfHeader || csrfHeader !== this.csrfToken)) return this.error(403, 'CSRF_INVALIDO', 'Token CSRF ausente o inválido.');
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
    if (list) {
      const tutor = list[1] === 'tutores';
      if (!this.adminOwnerExists(list[2]!, tutor)) {
        return tutor ? this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.') : this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      }
      return this.currentDocumentsPage(list[2]!, params, true, null);
    }
    const reviewedApto = review ? this.aptos.find((a) => a.id === review[3] && a.athleteId === review[2] && review[1] === 'deportistas') : undefined;
    if (review && reviewedApto) {
      const decision = body as { estado?: FakeDocumentStatus; versionEsperada?: string; motivoObservacion?: string };
      if (!reviewedApto.vigente) return this.error(409, 'DOCUMENTO_NO_VIGENTE');
      if (decision.versionEsperada !== reviewedApto.version) return this.error(409, 'EDICION_DESACTUALIZADA');
      if (decision.estado !== 'APROBADO' && decision.estado !== 'OBSERVADO') return this.error(400, 'SOLICITUD_INVALIDA');
      if (reviewedApto.estado !== 'CARGADO' && !(reviewedApto.estado === 'APROBADO' && decision.estado === 'OBSERVADO')) return this.error(409, 'TRANSICION_DOCUMENTO_NO_PERMITIDA');
      reviewedApto.estado = decision.estado;
      reviewedApto.version = String(BigInt(reviewedApto.version) + 1n);
      reviewedApto.motivoObservacion = decision.motivoObservacion ?? null;
      return { status: 200, body: { id: reviewedApto.id, tipo: 'APTO_FISICO', estado: reviewedApto.estado, creadoEn: reviewedApto.cargadoEn, vigente: true, version: reviewedApto.version, motivoObservacion: reviewedApto.motivoObservacion } };
    }
    if (review) {
      const sides = review[1] === 'tutores' ? ['DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO'] : ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', ...FEDERATION_TYPES];
      const doc = this.documentsOf(review[2]!).find((item) => item.id === review[3]);
      if (!doc || !sides.includes(doc.tipo)) {
        return this.error(404, 'DOCUMENTO_NO_ENCONTRADO');
      }
      const decision = body as { estado?: FakeDocumentStatus; versionEsperada?: string; motivoObservacion?: string; fechaEmision?: string; fechaVencimiento?: string };
      const version = doc.version ?? '0';
      if (decision.versionEsperada !== version) return this.error(409, 'EDICION_DESACTUALIZADA');
      if (decision.estado !== 'APROBADO' && decision.estado !== 'OBSERVADO') return this.error(400, 'SOLICITUD_INVALIDA');
      if (doc.estado !== 'CARGADO' && !(doc.estado === 'APROBADO' && decision.estado === 'OBSERVADO')) {
        return this.error(409, 'TRANSICION_DOCUMENTO_NO_PERMITIDA');
      }
      // The WADA dates (U22-2): both when approving a certificate, none in any other review.
      const { fechaEmision, fechaVencimiento } = decision;
      const dated = doc.tipo === 'CERTIFICADO_WADA' && decision.estado === 'APROBADO';
      if (dated ? !fechaEmision || !fechaVencimiento || fechaVencimiento <= fechaEmision : fechaEmision !== undefined || fechaVencimiento !== undefined) return this.error(400, 'SOLICITUD_INVALIDA');
      if (dated) doc.fechaVencimiento = fechaVencimiento!;
      doc.estado = decision.estado;
      doc.version = String(BigInt(version) + 1n);
      doc.motivoObservacion = decision.motivoObservacion ?? null;
      return { status: 200, body: { ...doc, vigente: true } };
    }
    const [, kind, athleteId, documentId] = file!;
    const known = this.adminOwnerExists(athleteId!, kind === 'tutores') && (this.documentsOf(athleteId!).some((d) => d.id === documentId) || this.aptos.some((a) => a.id === documentId && a.athleteId === athleteId && a.vigente));
    this.documentDownloads.push({ athleteId: athleteId!, documentId: documentId!, status: known ? 200 : 404 });
    if (!known) return this.error(404, 'DOCUMENTO_NO_ENCONTRADO', 'El documento no existe.');
    const stored = this.documentFiles.get(documentId!) ?? { file: new Blob([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], { type: 'image/png' }), disposition: defaultDisposition('image/png') };
    const headers: Record<string, string> = { 'content-type': stored.file.type, 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' };
    if (stored.disposition !== null) headers['content-disposition'] = stored.disposition;
    return { status: 200, body: stored.file, headers };
  }

  private seasonYear(seasonId: string): number | null {
    return this.seasons.find((x) => x.id === seasonId)?.anio ?? [...this.familySeasons.values()].flat().find((x) => x.temporadaId === seasonId)?.anio ?? null;
  }

  /** Mirrors GET …/temporadas/{temporadaId}/apto-fisico: the derived state, the vigencia of the season and what the audience may see. */
  private aptoView(athleteId: string, seasonId: string, audience: { admin: true } | { admin: false; familyId: string | null }) {
    const anio = this.seasonYear(seasonId);
    if (anio === null) return this.error(404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada no existe.');
    const doc = this.aptos.find((a) => a.athleteId === athleteId && a.seasonId === seasonId && a.vigente);
    const confirmada = anio === 2026 || anio === 2027;
    const hasta = `${anio}-12-31`;
    const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Argentina/Buenos_Aires' }).format(new Date());
    const estado = !doc ? 'FALTA' : doc.estado === 'OBSERVADO' ? 'OBSERVADO' : doc.estado === 'CARGADO' ? 'EN_REVISION' : doc.estado === 'VENCIDO' || (doc.estado === 'APROBADO' && today > hasta) ? 'VENCIDO' : doc.estado === 'APROBADO' ? 'CUMPLIDO' : 'FALTA';
    const own = !!doc && (audience.admin || (audience.familyId !== null && doc.uploaderFamilyId === audience.familyId));
    const avisos: string[] = [];
    if (!confirmada) avisos.push('REQUISITOS_DE_LA_TEMPORADA_PENDIENTES_DE_CONFIRMACION');
    if (doc && !own && estado === 'OBSERVADO') avisos.push('APTO_OBSERVADO_REQUIERE_REEMPLAZO');
    return {
      status: 200,
      body: {
        deportistaId: athleteId,
        temporadaId: seasonId,
        anio,
        estado,
        bloqueante: false,
        vigencia: { desde: `${anio}-01-01`, hasta, confirmada, fuente: confirmada ? 'Reglamento Nacional 2026' : 'Provisional' },
        avisos,
        documento: doc
          ? {
              id: doc.id,
              estado: doc.estado,
              fechaEmision: own ? doc.fechaEmision : null,
              medicoNombre: own ? doc.medicoNombre : null,
              medicoMatricula: own ? doc.medicoMatricula : null,
              datosVisibles: own,
              motivoObservacion: own && doc.estado === 'OBSERVADO' ? doc.motivoObservacion : null,
              cargadoEn: doc.cargadoEn,
              revision: audience.admin ? Number(doc.version) : null,
            }
          : null,
      },
    };
  }

  private static readonly APTO_FIELDS = ['fechaEmision', 'medicoNombre', 'medicoMatricula'] as const;

  /** The backend's validation of the three data (trimmed; 400 VALIDACION that names fields only, never values). */
  private aptoDataOf(form: FormData | Record<string, unknown>): { ok: true; data: { fechaEmision: string; medicoNombre: string; medicoMatricula: string } } | { ok: false } {
    const read = (name: string) => {
      const value = form instanceof FormData ? form.get(name) : form[name];
      return typeof value === 'string' ? value.trim() : '';
    };
    const data = { fechaEmision: read('fechaEmision'), medicoNombre: read('medicoNombre'), medicoMatricula: read('medicoMatricula') };
    const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Argentina/Buenos_Aires' }).format(new Date());
    const valid =
      /^\d{4}-\d{2}-\d{2}$/.test(data.fechaEmision) && data.fechaEmision >= '2000-01-01' && data.fechaEmision <= today &&
      data.medicoNombre.length >= 1 && data.medicoNombre.length <= 150 &&
      /^[\p{L}\p{N}][\p{L}\p{N} ./-]{0,49}$/u.test(data.medicoMatricula);
    return valid ? { ok: true, data } : { ok: false };
  }

  private aptoValidation() {
    return { status: 400, body: { codigo: 'VALIDACION', mensaje: 'Hay datos inválidos en la solicitud.', detalles: FakeBackend.APTO_FIELDS.map((campo) => ({ campo, mensaje: 'inválido' })) } };
  }

  /** Mirrors the APTO_FISICO upload (first load of a season): the three data, the season and the key form the identity of the operation. */
  private uploadApto(athleteId: string, body: FormData, key: string, family: PortalFamily | undefined): { status: number; body?: unknown } {
    this.aptoUploadParts.push([...new Set([...body.keys()])]);
    const archivo = body.get('archivo');
    const seasonId = body.get('temporadaId');
    if (!(archivo instanceof Blob) || typeof seasonId !== 'string') return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    if (this.seasonYear(seasonId) === null || !(this.familySeasons.get(athleteId) ?? []).some((x) => x.temporadaId === seasonId)) {
      return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    }
    const parsed = this.aptoDataOf(body);
    if (!parsed.ok) return this.aptoValidation();
    const signature = JSON.stringify([parsed.data.fechaEmision, parsed.data.medicoNombre, parsed.data.medicoMatricula]);
    const record = (status: number) => this.documentUploads.push({ athleteId, tipo: 'APTO_FISICO', idempotencyKey: key, fileName: archivo instanceof File ? archivo.name : '', type: archivo.type, size: archivo.size, blob: archivo, status });
    if (archivo.size > this.documentUpload.maxBytes) {
      record(413);
      return this.error(413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera el límite permitido.');
    }
    const previous = this.aptoKeys.get(key);
    if (previous) {
      const same = previous.athleteId === athleteId && previous.scope === `season:${seasonId}` && previous.signature === signature && previous.size === archivo.size && previous.type === archivo.type;
      const stored = this.aptos.find((a) => a.id === previous.docId);
      record(same && stored ? 200 : 409);
      return same && stored ? { status: 200, body: this.aptoAsUploadResult(stored) } : this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    if (this.aptos.some((a) => a.athleteId === athleteId && a.seasonId === seasonId && a.vigente)) {
      record(409);
      return this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    const created = this.seedApto(athleteId, seasonId, { ...parsed.data, estado: 'CARGADO', cargadoEn: new Date().toISOString(), uploaderFamilyId: family?.id ?? null });
    this.attachDocumentFile(created.id, archivo);
    this.aptoKeys.set(key, { athleteId, scope: `season:${seasonId}`, signature, size: archivo.size, type: archivo.type, docId: created.id });
    record(201);
    return { status: 201, body: this.aptoAsUploadResult(created) };
  }

  /** The upload answers with the document metadata only: never the data, as the backend does. */
  private aptoAsUploadResult(a: FakeApto) {
    return { id: a.id, tipo: 'APTO_FISICO', estado: a.estado, creadoEn: a.cargadoEn, motivoObservacion: null, temporadaId: a.seasonId, vigente: a.vigente, fechaVencimiento: null };
  }

  /** Mirrors the replacement of an OBSERVED apto: it brings its own data; a predecessor that is not observed is a 409. */
  private replaceApto(athleteId: string, predecessor: FakeApto, body: FormData, key: string, family: PortalFamily | undefined): { status: number; body?: unknown } {
    this.aptoUploadParts.push([...new Set([...body.keys()])]);
    const archivo = body.get('archivo');
    if (!(archivo instanceof Blob) || [...body.keys()].some((name) => name !== 'archivo' && !(FakeBackend.APTO_FIELDS as readonly string[]).includes(name))) {
      return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    }
    const parsed = this.aptoDataOf(body);
    if (!parsed.ok) return this.aptoValidation();
    const signature = JSON.stringify([parsed.data.fechaEmision, parsed.data.medicoNombre, parsed.data.medicoMatricula]);
    const record = (status: number) => this.documentUploads.push({ athleteId, tipo: 'APTO_FISICO', idempotencyKey: key, fileName: archivo instanceof File ? archivo.name : '', type: archivo.type, size: archivo.size, blob: archivo, status, replaces: predecessor.id });
    const previous = this.aptoKeys.get(key);
    if (previous) {
      const same = previous.athleteId === athleteId && previous.scope === `replaces:${predecessor.id}` && previous.signature === signature && previous.size === archivo.size && previous.type === archivo.type;
      const stored = this.aptos.find((a) => a.id === previous.docId);
      record(same && stored ? 200 : 409);
      return same && stored ? { status: 200, body: this.aptoAsUploadResult(stored) } : this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    if (predecessor.estado !== 'OBSERVADO' || !predecessor.vigente) {
      record(409);
      return this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    predecessor.vigente = false;
    const created = this.seedApto(athleteId, predecessor.seasonId, { ...parsed.data, estado: 'CARGADO', cargadoEn: new Date().toISOString(), uploaderFamilyId: family?.id ?? null });
    this.attachDocumentFile(created.id, archivo);
    this.aptoKeys.set(key, { athleteId, scope: `replaces:${predecessor.id}`, signature, size: archivo.size, type: archivo.type, docId: created.id });
    record(201);
    return { status: 201, body: this.aptoAsUploadResult(created) };
  }

  /** Mirrors PUT …/documentos/{id}/datos-apto: ADMIN, optimistic version, only CARGADO or APROBADO; a change withdraws the approval. */
  private correctApto(apto: FakeApto, body: unknown): { status: number; body?: unknown } {
    const input = (body ?? {}) as Record<string, unknown>;
    if (!apto.vigente) return this.error(409, 'DOCUMENTO_NO_VIGENTE');
    if (input.versionEsperada !== apto.version) return this.error(409, 'EDICION_DESACTUALIZADA');
    if (apto.estado !== 'CARGADO' && apto.estado !== 'APROBADO') return this.error(409, 'APTO_NO_CORREGIBLE');
    const parsed = this.aptoDataOf(input);
    if (!parsed.ok) return this.aptoValidation();
    const changed = parsed.data.fechaEmision !== apto.fechaEmision || parsed.data.medicoNombre !== apto.medicoNombre || parsed.data.medicoMatricula !== apto.medicoMatricula;
    if (changed) {
      Object.assign(apto, parsed.data, { estado: 'CARGADO' as const });
      apto.version = String(BigInt(apto.version) + 1n);
    }
    return { status: 200, body: { id: apto.id, estado: apto.estado, fechaEmision: apto.fechaEmision, medicoNombre: apto.medicoNombre, medicoMatricula: apto.medicoMatricula, datosVisibles: true, motivoObservacion: null, cargadoEn: apto.cargadoEn, revision: Number(apto.version) } };
  }

  /** The athlete is linked and active, or the tutor belongs to the family (U19). */
  private ownerInFamily(family: PortalFamily | undefined, id: string, tutor: boolean): boolean {
    if (!family) return false;
    return tutor ? family.tutores.some((t) => t.id === id) : family.links.get(id) === true;
  }

  private ownerNotFound(tutor: boolean) {
    return tutor ? this.error(404, 'TUTOR_NO_ENCONTRADO', 'El tutor no existe.') : this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
  }

  /**
   * Mirrors POST /api/familia/deportistas/{id}/documentos for the DNI types: CSRF and session are checked by `route`.
   * The same Idempotency-Key with the same athlete, type, size and MIME returns the SAME document (200) and stores nothing
   * new; with anything else it is a 409, like a second DNI of a type that already has a current one. It is a MOCK: the real
   * server compares the SHA-256 of the bytes.
   */
  private uploadDocument(athleteId: string, body: unknown, key: string | null, family: PortalFamily | undefined, tutor = false): { status: number; body?: unknown } {
    if (!this.documentUpload.enabled) return this.error(503, 'CARGA_NO_DISPONIBLE', 'La carga documental no está disponible.');
    if (!key || !UUID_FORMAT.test(key) || !(body instanceof FormData)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (!UUID_FORMAT.test(athleteId) || !this.ownerInFamily(family, athleteId, tutor)) return this.ownerNotFound(tutor);
    const tipo = body.get('tipo');
    const archivo = body.get('archivo');
    if (typeof tipo !== 'string' || !(archivo instanceof Blob) || body.getAll('archivo').length !== 1) {
      return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    }
    // A tutor only takes the two tutor DNI sides (U19); the type of the athlete route is not validated by this mock.
    if (tutor && tipo !== 'DNI_TUTOR_FRENTE' && tipo !== 'DNI_TUTOR_DORSO') return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    const record = (status: number) =>
      this.documentUploads.push({
        athleteId, tipo, idempotencyKey: key, fileName: archivo instanceof File ? archivo.name : '', type: archivo.type, size: archivo.size, blob: archivo, status,
      });
    if (archivo.size > this.documentUpload.maxBytes) {
      record(413);
      return this.error(413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera el límite permitido.');
    }
    if (!['image/jpeg', 'image/png', 'application/pdf'].includes(archivo.type)) {
      record(422);
      return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    }
    const previous = this.uploadKeys.get(key);
    if (previous) {
      const same = previous.athleteId === athleteId && previous.tipo === tipo && previous.size === archivo.size && previous.type === archivo.type;
      const stored = this.documentsOf(athleteId).find((d) => d.id === previous.documentId);
      record(same && stored ? 200 : 409);
      return same && stored ? { status: 200, body: stored } : this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    // Only one current DNI per side; the license form and the WADA certificate admit another upload (each one is its own series, V5).
    if (!FEDERATION_TYPES.includes(tipo) && this.documentsOf(athleteId).some((d) => d.tipo === tipo)) {
      record(409);
      return this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    const created = this.seedDocument(athleteId, { tipo, estado: 'CARGADO', creadoEn: new Date().toISOString() });
    this.attachDocumentFile(created.id, archivo);
    this.uploadKeys.set(key, { athleteId, tipo, size: archivo.size, type: archivo.type, documentId: created.id });
    record(201);
    return { status: 201, body: created };
  }

  /**
   * Mirrors POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo (U18): only `archivo`; the type comes from
   * the OBSERVED document it replaces. The same key with the same document, size and type returns the SAME successor (200)
   * even though the predecessor is no longer current; any other reuse of the key is a 409. A predecessor that is not an
   * OBSERVED DNI of this athlete is a 404 (not found) or a 409 (not OBSERVADO). On success the predecessor stops being current.
   */
  private replaceDocument(athleteId: string, documentId: string, body: unknown, key: string | null, family: PortalFamily | undefined, tutor = false): { status: number; body?: unknown } {
    if (!this.documentUpload.enabled) return this.error(503, 'CARGA_NO_DISPONIBLE', 'La carga documental no está disponible.');
    if (!key || !UUID_FORMAT.test(key) || !(body instanceof FormData)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (!UUID_FORMAT.test(athleteId) || !UUID_FORMAT.test(documentId)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
    if (!this.ownerInFamily(family, athleteId, tutor)) return this.ownerNotFound(tutor);
    const archivo = body.get('archivo');
    if (!(archivo instanceof Blob) || body.getAll('archivo').length !== 1 || [...body.keys()].some((name) => name !== 'archivo')) {
      return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    }
    const record = (status: number, tipo: string) =>
      this.documentUploads.push({
        athleteId, tipo, idempotencyKey: key, fileName: archivo instanceof File ? archivo.name : '', type: archivo.type, size: archivo.size, blob: archivo, status, replaces: documentId,
      });
    if (archivo.size > this.documentUpload.maxBytes) {
      record(413, '');
      return this.error(413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera el límite permitido.');
    }
    if (!['image/jpeg', 'image/png', 'application/pdf'].includes(archivo.type)) {
      record(422, '');
      return this.error(422, 'ARCHIVO_INVALIDO', 'El archivo no es válido o no está permitido.');
    }
    const previous = this.uploadKeys.get(key);
    if (previous) {
      const same = previous.athleteId === athleteId && previous.replaces === documentId && previous.size === archivo.size && previous.type === archivo.type;
      const stored = this.documentsOf(athleteId).find((d) => d.id === previous.documentId);
      record(same && stored ? 200 : 409, previous.tipo);
      return same && stored ? { status: 200, body: stored } : this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    const sides = tutor ? ['DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO'] : ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO'];
    const predecessor = this.documentsOf(athleteId).find((d) => d.id === documentId && sides.includes(d.tipo));
    if (!predecessor) {
      record(404, '');
      return this.error(404, 'DOCUMENTO_NO_ENCONTRADO', 'Documento no encontrado.');
    }
    if (predecessor.estado !== 'OBSERVADO') {
      record(409, predecessor.tipo);
      return this.error(409, 'OPERACION_NO_REPETIBLE', 'La operación no coincide con la solicitud.');
    }
    this.documents.set(athleteId, this.documentsOf(athleteId).filter((d) => d.id !== predecessor.id));
    const created = this.seedDocument(athleteId, { tipo: predecessor.tipo, estado: 'CARGADO', creadoEn: new Date().toISOString() });
    this.attachDocumentFile(created.id, archivo);
    this.uploadKeys.set(key, { athleteId, tipo: predecessor.tipo, size: archivo.size, type: archivo.type, documentId: created.id, replaces: documentId });
    record(201, predecessor.tipo);
    return { status: 201, body: created };
  }

  private portalRoute(
    method: string,
    path: string,
    params: URLSearchParams,
    current: FakeUser | undefined,
    body?: unknown,
    idempotencyKey: string | null = null,
  ): { status: number; body?: unknown } | null {
    if (!path.startsWith('/familia/')) return null;
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'FAMILIA') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');

    // Like the real backend: the family comes from the session, never from the request (a `familiaId` parameter is ignored).
    const { familiaId: familyId, escuelaId } = this.identity(current, false);
    const family = familyId ? this.portalFamilies.get(familyId) : undefined;

    const contact = /^\/familia\/deportistas\/([^/]+)\/contacto$/.exec(path);
    if (contact) return this.contactRoute(method, contact[1]!, family, body);

    const correction = /^\/familia\/solicitudes\/correcciones(?:\/([^/]+))?$/.exec(path);
    if (correction) return this.correctionsRoute(method, correction[1], params, current, family, body, idempotencyKey);

    const solicitud = /^\/familia\/solicitudes\/deportistas(?:\/([^/]+))?$/.exec(path);
    if (solicitud && !solicitud[1] && method === 'post') {
      if (!familyId) return this.error(403, 'ACCESO_DENEGADO');
      if (!this.solicitudesFamiliaDisponibles) return this.error(503, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO');
      if (!family?.activa) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
      return this.crearSolicitudFamilia(familyId, current.id, idempotencyKey, body);
    }
    if (solicitud?.[1] && (method === 'put' || method === 'delete')) {
      if (!UUID_FORMAT.test(solicitud[1])) return this.error(400, 'SOLICITUD_INVALIDA');
      if (!familyId) return this.error(403, 'ACCESO_DENEGADO');
      if (!this.solicitudesFamiliaDisponibles) return this.error(503, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO');
      if (!family?.activa) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
      return this.cambiarSolicitudFamilia(familyId, escuelaId, solicitud[1], method, body, params);
    }
    if (solicitud && method === 'get') {
      const id = solicitud[1];
      if (id && !UUID_FORMAT.test(id)) return this.error(400, 'SOLICITUD_INVALIDA');
      if (!familyId) return this.error(403, 'ACCESO_DENEGADO');
      if (!this.solicitudesFamiliaDisponibles) return this.error(503, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO');
      if (id) {
        const registrada = this.solicitudesFamilia.get(id);
        if (!registrada || registrada.familiaId !== familyId || !this.solicitudDeEscuela(id, escuelaId)) return this.error(404, 'SOLICITUD_NO_ENCONTRADA');
        return { status: 200, body: registrada.detalle };
      }
      const propias = [...this.solicitudesFamilia.values()].filter((r) => r.familiaId === familyId && this.solicitudDeEscuela(r.detalle.id, escuelaId))
        .map(({ detalle: { id, estado, version, creadaEn, actualizadaEn, nombre, apellido } }) => ({ id, estado, version, creadaEn, actualizadaEn, nombre, apellido }))
        .sort((a, b) => Date.parse(b.creadaEn) - Date.parse(a.creadaEn) || a.id.localeCompare(b.id));
      return { status: 200, body: propias };
    }

    // The same document routes for an athlete and, since U19, for a tutor of the family (`tutores`).
    const documents = /^\/familia\/(deportistas|tutores)\/([^/]+)\/documentos$/.exec(path);
    if (documents && method === 'post' && documents[1] === 'deportistas' && body instanceof FormData && body.get('tipo') === 'APTO_FISICO') {
      if (!this.documentUpload.enabled) return this.error(503, 'CARGA_NO_DISPONIBLE', 'La carga documental no está disponible.');
      if (!idempotencyKey || !UUID_FORMAT.test(idempotencyKey)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!UUID_FORMAT.test(documents[2]!) || !this.ownerInFamily(family, documents[2]!, false)) return this.ownerNotFound(false);
      return this.uploadApto(documents[2]!, body, idempotencyKey, family);
    }
    if (documents && method === 'post') return this.uploadDocument(documents[2]!, body, idempotencyKey, family, documents[1] === 'tutores');
    const replacement = /^\/familia\/(deportistas|tutores)\/([^/]+)\/documentos\/([^/]+)\/reemplazo$/.exec(path);
    if (replacement && method === 'post' && replacement[1] === 'deportistas' && body instanceof FormData) {
      const apto = this.aptos.find((a) => a.id === replacement[3] && a.athleteId === replacement[2]);
      if (apto) {
        if (!this.documentUpload.enabled) return this.error(503, 'CARGA_NO_DISPONIBLE', 'La carga documental no está disponible.');
        if (!idempotencyKey || !UUID_FORMAT.test(idempotencyKey)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
        if (!this.ownerInFamily(family, replacement[2]!, false)) return this.ownerNotFound(false);
        return this.replaceApto(replacement[2]!, apto, body, idempotencyKey, family);
      }
    }
    if (replacement && method === 'post') return this.replaceDocument(replacement[2]!, replacement[3]!, body, idempotencyKey, family, replacement[1] === 'tutores');
    // U21-BIS C1: the profile is the portal's writable exception, like the document upload.
    if (path === '/familia/mi-perfil' || path === '/familia/mi-perfil/reclamar-tutor') return this.profileRoute(method, path, current, family?.id ?? null, body);

    // U21-BIS C2: the other adults of the family are the portal's second writable exception.
    if (path === '/familia/tutores' || /^\/familia\/tutores\/[^/]+$/.test(path)) return this.adultsFamilyRoute(method, path, current, family?.id ?? null, body, idempotencyKey);

    if (method !== 'get') return this.error(405, 'METODO_NO_PERMITIDO', 'Método no permitido.');

    const familySeasons = /^\/familia\/deportistas\/([^/]+)\/temporadas$/.exec(path);
    if (familySeasons) {
      // Mirrors GET /api/familia/deportistas/{id}/temporadas: ONE 404 for every cause; the rows also carry sports data the screens must drop.
      if (!UUID_FORMAT.test(familySeasons[1]!)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!this.ownerInFamily(family, familySeasons[1]!, false)) return this.ownerNotFound(false);
      return { status: 200, body: (this.familySeasons.get(familySeasons[1]!) ?? []).map((x) => ({ ...x, categoria: 'Sub-11', rama: 'Femenina', divisional: 'A', numeroCorredor: '12', estadoDeportivo: 'ACTIVO' })) };
    }
    const familyApto = /^\/familia\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/apto-fisico$/.exec(path);
    if (familyApto) {
      if (!UUID_FORMAT.test(familyApto[1]!) || familyApto[2]!.length === 0) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!this.ownerInFamily(family, familyApto[1]!, false)) return this.ownerNotFound(false);
      return this.aptoView(familyApto[1]!, familyApto[2]!, { admin: false, familyId: family?.id ?? null });
    }
    const familyEnrollment = /^\/familia\/deportistas\/([^/]+)\/temporadas\/([^/]+)\/empadronamiento$/.exec(path);
    if (familyEnrollment) {
      // Mirrors GET /api/familia/deportistas/{id}/temporadas/{id}/empadronamiento: a CLOSED projection, ONE 404 for every cause,
      // and `habilitado: false` with nothing else while the module is off. No internal observation, id, receipt or history is ever sent.
      const [, athleteId, seasonId] = familyEnrollment as unknown as [string, string, string];
      if (!UUID_FORMAT.test(athleteId)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      const visible = this.familySeasons.get(athleteId)?.some((x) => x.temporadaId === seasonId) === true;
      if (!this.ownerInFamily(family, athleteId, false) || !visible) {
        return this.error(404, 'DEPORTISTA_TEMPORADA_NO_ENCONTRADA', 'El deportista no tiene datos cargados en esa temporada.');
      }
      if (!this.familyEnrollmentEnabled) {
        return { status: 200, body: { habilitado: false, anio: null, estado: null, fechaPresentacion: null, fechaConfirmacion: null, requisitos: [], licencias: [] } };
      }
      this.setChecklistIfMissing(athleteId, seasonId);
      const procedure = this.enrollmentOf(athleteId, seasonId);
      return {
        status: 200,
        body: {
          habilitado: true,
          anio: this.familySeasons.get(athleteId)!.find((x) => x.temporadaId === seasonId)!.anio,
          estado: procedure?.estado ?? 'SIN_INICIAR',
          fechaPresentacion: procedure?.fechaPresentacion ?? null,
          fechaConfirmacion: procedure?.fechaConfirmacion ?? null,
          requisitos: this.currentChecklist(athleteId, seasonId).requisitos.map((r) => ({ codigo: r.codigo, estado: r.estado })),
          licencias: this.licenses
            .filter((l) => l.deportistaId === athleteId && l.temporadaId === seasonId)
            .map((l) => ({ tipo: l.tipo, estado: l.estado, situacion: l.situacion, importe: l.importe, pagada: l.pagoFecha !== null, fechaPago: l.pagoFecha })),
        },
      };
    }
    const checklist = /^\/familia\/deportistas\/([^/]+)\/checklist-documental$/.exec(path);
    if (checklist) {
      // Mirrors GET /api/familia/deportistas/{id}/checklist-documental: the athlete must be an ACTIVE link of the family, ONE 404 otherwise.
      if (!UUID_FORMAT.test(checklist[1]!)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!this.ownerInFamily(family, checklist[1]!, false)) return this.ownerNotFound(false);
      return { status: 200, body: this.documentChecklist(checklist[1]!) };
    }
    // Mirrors GET /familia/pendientes (F9-3) with every source module off.
    if (path === '/familia/pendientes') return { status: 200, body: { habilitado: false, deportistas: [] } };
    if (path === '/familia/documentos/disponibilidad') {
      return { status: 200, body: { habilitada: this.documentUpload.enabled, maxBytes: this.documentUpload.enabled ? this.documentUpload.maxBytes : null } };
    }
    if (documents) {
      // Mirrors GET /api/familia/{deportistas|tutores}/{id}/documentos: only current documents, ONE 404 for every cause.
      const id = documents[2]!;
      const tutor = documents[1] === 'tutores';
      if (!UUID_FORMAT.test(id)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!this.ownerInFamily(family, id, tutor)) return this.ownerNotFound(tutor);
      return this.currentDocumentsPage(id, params, false, family?.id ?? null);
    }

    if (path === '/familia/mi-familia') {
      if (!family || !family.activa) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
      return { status: 200, body: { id: family.id, nombreReferencia: family.nombreReferencia, tutores: family.tutores } };
    }
    const sheet = /^\/familia\/deportistas\/([^/]+)\/ficha$/.exec(path);
    if (sheet) {
      // Mirrors GET /api/familia/deportistas/{id}/ficha: a closed list of fields, and ONE 404 for every cause.
      const id = sheet[1]!;
      if (!UUID_FORMAT.test(id)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      const athlete = family && family.links.get(id) === true ? this.athletes.get(id) : undefined;
      if (!athlete) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      return {
        status: 200,
        body: { nombre: athlete.nombre, apellido: athlete.apellido, edad: athlete.edad ?? null, activo: athlete.activo, temporadaVigente: athlete.vigente ?? null, ...athlete.extra },
      };
    }
    const responsablesOfSheet = /^\/familia\/deportistas\/([^/]+)\/responsables$/.exec(path);
    if (responsablesOfSheet) {
      // Mirrors GET /api/familia/deportistas/{id}/responsables: ONE 404 for every cause, only OPEN responsibilities of the caller's OWN family, four fields.
      const id = responsablesOfSheet[1]!;
      if (!UUID_FORMAT.test(id)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!family || !family.activa || family.links.get(id) !== true || !this.athletes.has(id)) return this.error(404, 'DEPORTISTA_NO_ENCONTRADO', 'El deportista no existe.');
      const own = this.responsables
        .filter((r) => r.athleteId === id && r.familyId === family.id && r.cerradoEn === null)
        .sort((a, b) => a.apellido.localeCompare(b.apellido, 'es', { sensitivity: 'base' }) || a.nombre.localeCompare(b.nombre, 'es', { sensitivity: 'base' }) || a.tutorId.localeCompare(b.tutorId))
        .map((r) => ({ tutorId: r.tutorId, nombre: r.nombre, apellido: r.apellido, tipo: r.tipo }));
      return { status: 200, body: { responsables: own } };
    }
    if (path === '/familia/deportistas') {
      const visible = family ? [...family.links].filter(([, active]) => active).map(([id]) => this.athletes.get(id)!) : [];
      visible.sort(
        (a, b) =>
          a.apellido.localeCompare(b.apellido, 'es', { sensitivity: 'base' }) ||
          a.nombre.localeCompare(b.nombre, 'es', { sensitivity: 'base' }) ||
          a.id.localeCompare(b.id),
      );
      // Like the real API: out-of-range values are clamped (size 1..100, page >= 0), never a 400.
      const rawSize = Number(params.get('size') ?? 20);
      const size = Number.isFinite(rawSize) ? Math.min(Math.max(Math.trunc(rawSize), 1), 100) : 20;
      const rawPage = Number(params.get('page') ?? 0);
      const page = Number.isFinite(rawPage) ? Math.max(Math.trunc(rawPage), 0) : 0;
      const contenido = visible.slice(page * size, page * size + size).map((a) => ({
        id: a.id,
        nombre: a.nombre,
        apellido: a.apellido,
        edad: a.edad ?? null, // the birth date is NOT sent in the list anymore (backend U4)
        activo: a.activo,
        ...a.extra,
      }));
      return { status: 200, body: { contenido, pagina: page, tamanio: size, totalElementos: visible.length } };
    }
    return this.error(404, 'RECURSO_NO_ENCONTRADO');
  }

  expireSession(): void {
    this.session = null;
  }

  /** Forces the next (or every) matching request to fail with a status or a network error. */
  override(method: 'get' | 'post' | 'put' | 'delete', url: string, value: Override, options: { once?: boolean } = {}): this {
    this.overrides.push({ method, url, value, once: options.once ?? true });
    return this;
  }

  private outage: { filter: (url: string) => boolean; code: 'ERR_NETWORK' | 'ECONNABORTED' } | null = null;

  /** Every request the filter accepts gets no answer at all, until `up()`. */
  down(filter: (url: string) => boolean = () => true, how: 'unreachable' | 'timeout' = 'unreachable'): this {
    this.outage = { filter, code: how === 'timeout' ? 'ECONNABORTED' : 'ERR_NETWORK' };
    return this;
  }

  up(): this {
    this.outage = null;
    return this;
  }

  clearOverrides(): void {
    this.overrides = [];
    this.holds = [];
  }

  /**
   * Holds the NEXT matching request: the server answers as of now, but the client only receives the response when
   * `release()` is called. Used to reproduce late responses that arrive after the identity changed.
   */
  hold(method: 'get' | 'post' | 'put' | 'delete', url: string): { release: () => void } {
    const entry: { method: string; url: string; deliver?: () => void } = { method, url };
    this.holds.push(entry);
    return { release: () => entry.deliver?.() };
  }

  writes(): LoggedRequest[] {
    return this.requests.filter((r) => r.method === 'post');
  }

  install(): void {
    document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/';
    http.defaults.adapter = this.adapter;
  }

  private setCsrfCookie(token: string | null): void {
    this.csrfToken = token;
    document.cookie = token ? `XSRF-TOKEN=${token}; path=/` : 'XSRF-TOKEN=; Max-Age=0; path=/';
  }

  private adapter: AxiosAdapter = (config) => {
    const method = (config.method ?? 'get').toLowerCase();
    const url = config.url ?? '';
    const body: unknown = typeof config.data === 'string' ? JSON.parse(config.data) : config.data;
    const csrfHeader = (config.headers.get('X-XSRF-TOKEN') as string | null | undefined) ?? null;
    const idempotencyKey = (config.headers.get('Idempotency-Key') as string | null | undefined) ?? null;
    this.requests.push({ method, url, csrfHeader, idempotencyKey, body });

    if (this.outage?.filter(url)) return Promise.reject(new AxiosError('No answer', this.outage.code, config));

    let forced: { status: number; body?: unknown } | undefined;
    const index = this.overrides.findIndex((o) => o.method === method && o.url === url);
    if (index >= 0) {
      const override = this.overrides[index]!;
      if (override.once) this.overrides.splice(index, 1);
      if (override.value === 'network') return Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config));
      if (override.value === 'timeout') return Promise.reject(new AxiosError('timeout of 15000ms exceeded', 'ECONNABORTED', config));
      if (override.value === 'lost') {
        this.route(method, url, body, csrfHeader, idempotencyKey);
        return Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config));
      }
      if (!override.value.held) return this.respond(config, override.value.status, override.value.body);
      forced = override.value;
    }

    // The answer is computed NOW (with the identity and data of this moment); a held request only delays its delivery.
    const result: { status: number; body?: unknown; headers?: Record<string, string> } = forced ?? this.route(method, url, body, csrfHeader, idempotencyKey);
    const holdIndex = this.holds.findIndex((h) => h.method === method && h.url === url);
    if (holdIndex >= 0) {
      const [hold] = this.holds.splice(holdIndex, 1);
      return new Promise((resolve, reject) => {
        hold!.deliver = () => {
          void this.respond(config, result.status, result.body, result.headers).then(resolve, reject);
        };
      });
    }
    return this.respond(config, result.status, result.body, result.headers);
  };

  /**
   * Like a browser adapter: a request with `responseType: 'blob'` receives every body, an error JSON included, as a Blob; and the
   * request's own `validateStatus` decides what is an error (the default one rejects everything outside 2xx).
   */
  private respond(config: InternalAxiosRequestConfig, status: number, data: unknown, headers: Record<string, string> = {}) {
    const body = config.responseType === 'blob' && !(data instanceof Blob) && data !== undefined ? toBlob(data) : data;
    const response = { data: body, status, statusText: String(status), headers, config, request: {} };
    if (config.validateStatus ? !config.validateStatus(status) : status >= 400) {
      return Promise.reject(new AxiosError(`Request failed with status code ${status}`, 'ERR_BAD_RESPONSE', config, {}, response));
    }
    return Promise.resolve(response);
  }

  /**
   * Mirrors PerfilPropioController (U21-BIS C1): the account's own tutor profile and «soy esta persona». Declaring never changes who
   * sees what. A claim of a person that is not free (other family, claimed, stale revision) is ONE neutral 409.
   */
  private profileRoute(method: string, path: string, current: FakeUser, familyId: string | null, body: unknown) {
    if (!familyId) return this.error(404, 'PERFIL_NO_ENCONTRADO', 'Todavía no cargaste tus datos.');
    const own = this.profiles.get(current.id);
    const view = (profile: FakeProfile | undefined) => ({
      habilitado: this.profileSelfService.enabled,
      perfil: profile
        ? {
            tutorId: profile.tutorId,
            nombre: profile.nombre,
            apellido: profile.apellido,
            dniEnmascarado: profile.dni ? `••••${profile.dni.slice(-3)}` : null,
            telefono: profile.telefono,
            email: profile.email,
            parentesco: profile.parentesco,
            estado: profile.estado,
            motivoObservacion: profile.estado === 'OBSERVADO' ? (profile.motivoObservacion ?? null) : null,
            cuentaConfirmada: false,
            identidadEditable: profile.estado !== 'VERIFICADO' && !profile.dniAprobado,
            version: String(profile.version),
          }
        : null,
      personasSinCuenta: profile
        ? []
        : this.peopleWithoutAccount
            .filter((p) => p.familyId === familyId && p.claimedBy === null)
            .map((p) => ({ tutorId: p.tutorId, nombre: p.nombre, apellido: p.apellido, parentesco: p.parentesco, version: String(p.version) })),
    });
    if (method === 'get' && path === '/familia/mi-perfil') return { status: 200, body: view(own) };
    if (!this.profileSelfService.enabled) return this.error(503, 'AUTOSERVICIO_PERFIL_DESHABILITADO', 'Completar tus datos desde acá todavía no está habilitado.');
    const input = (body ?? {}) as Record<string, unknown>;
    const text = (key: string) => (typeof input[key] === 'string' && (input[key]).trim() !== '' ? (input[key]).trim() : null);
    if (path.endsWith('/reclamar-tutor')) {
      const person = this.peopleWithoutAccount.find((p) => p.tutorId === input.tutorId);
      if (own || !person || person.familyId !== familyId || person.claimedBy !== null || String(person.version) !== String(input.versionEsperada)) {
        return this.error(409, 'PERSONA_NO_DISPONIBLE', 'No pudimos asociar a esa persona con tu cuenta.');
      }
      person.claimedBy = current.id;
      const claimed: FakeProfile = { tutorId: person.tutorId, familyId, nombre: person.nombre, apellido: person.apellido, dni: null, telefono: null, email: null, parentesco: person.parentesco, estado: 'VERIFICADO', version: person.version + 1 };
      this.profiles.set(current.id, claimed);
      return { status: 200, body: view(claimed) };
    }
    if (method === 'post') {
      if (own) return this.error(409, 'PERFIL_YA_EXISTE', 'Ya tenés tus datos cargados.');
      if (!text('nombre') || !text('apellido')) return this.error(400, 'VALIDACION', 'Revisá los datos.');
      const created: FakeProfile = { tutorId: `per-${++this.counter}`, familyId, nombre: text('nombre')!, apellido: text('apellido')!, dni: text('dni')?.replace(/[.\s]/g, '') ?? null, telefono: text('telefono'), email: text('email')?.toLowerCase() ?? null, parentesco: text('parentesco'), estado: 'DECLARADO', version: 0 };
      this.profiles.set(current.id, created);
      return { status: 200, body: view(created) };
    }
    if (method === 'put') {
      if (!own) return this.error(404, 'PERFIL_NO_ENCONTRADO', 'Todavía no cargaste tus datos.');
      if (String(input.versionEsperada) !== String(own.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'Tus datos cambiaron.');
      const dni = text('dni') === null ? own.dni : text('dni')!.replace(/[.\s]/g, '');
      const identityChanged = text('nombre') !== own.nombre || text('apellido') !== own.apellido || dni !== own.dni;
      if (identityChanged && own.estado === 'VERIFICADO') return this.error(409, 'IDENTIDAD_VERIFICADA', 'Tu nombre y tu DNI ya fueron verificados.');
      if (identityChanged && own.dniAprobado) return this.error(409, 'IDENTIDAD_CON_DNI_APROBADO', 'El club ya aprobó un DNI de esta persona.');
      Object.assign(own, { nombre: text('nombre'), apellido: text('apellido'), dni, telefono: text('telefono'), email: text('email')?.toLowerCase() ?? null, parentesco: text('parentesco'), version: own.version + 1 });
      // A correction by the family sends an observed profile back to the club.
      if (own.estado === 'OBSERVADO') Object.assign(own, { estado: 'DECLARADO', motivoObservacion: null });
      return { status: 200, body: view(own) };
    }
    return this.error(405, 'METODO_NO_PERMITIDO', 'Método no permitido.');
  }


  private adultView(adult: FakeAdult, viewerId: string) {
    const mine = adult.ownerUserId === viewerId;
    const ownAccount = adult.ownerUserId !== null || adult.hasAccount;
    const dniApproved = adult.dniFrente === 'APROBADO' || adult.dniDorso === 'APROBADO';
    return {
      id: adult.id,
      nombre: adult.nombre,
      apellido: adult.apellido,
      dniEnmascarado: adult.dni ? `••••${adult.dni.slice(-3)}` : null,
      telefono: adult.telefono,
      email: adult.email,
      parentesco: adult.parentesco,
      estado: adult.estado,
      motivoObservacion: adult.estado === 'OBSERVADO' ? adult.motivoObservacion : null,
      cargadoPorElClub: adult.origen === 'ADMIN',
      esMiPerfil: mine,
      tieneCuentaPropia: ownAccount,
      // Only adults WITHOUT an account are edited here: the own profile goes through «Mis datos» (PERFIL_PROPIO).
      editable: !ownAccount && !mine,
      identidadEditable: adult.estado !== 'VERIFICADO' && !dniApproved,
      version: String(adult.version),
    };
  }

  /** Same DNI, or the same name when either side has no DNI (name and surname compared without case or extra spaces). The e-mail never counts. */
  private adultDuplicate(familyId: string, excludeId: string | null, nombre: string, apellido: string, dni: string | null): boolean {
    const norm = (value: string) => value.trim().replace(/\s+/g, ' ').toLowerCase();
    return this.adults.some(
      (a) =>
        a.familyId === familyId &&
        a.activo &&
        a.id !== excludeId &&
        ((dni !== null && a.dni === dni) || ((dni === null || a.dni === null) && norm(a.nombre) === norm(nombre) && norm(a.apellido) === norm(apellido))),
    );
  }

  /**
   * Mirrors AdultosFamiliaController (U21-BIS C2): only ACTIVE adults of the session's family (ONE 404 TUTOR_NO_ENCONTRADO for every other
   * id), the DNI only masked, writes 503 while the flag is off, POST repeatable with the same Idempotency-Key, PUT with the observed revision.
   */
  private adultsFamilyRoute(method: string, path: string, current: FakeUser, familyId: string | null, body: unknown, idempotencyKey: string | null) {
    if (!familyId) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
    const mine = () => this.adults.filter((a) => a.familyId === familyId && a.activo);
    if (method === 'get' && path === '/familia/tutores') {
      return {
        status: 200,
        body: {
          habilitado: this.adultsSelfService.enabled,
          tope: this.adultsSelfService.cap,
          cargadosPorLaFamilia: mine().filter((a) => a.origen === 'FAMILIA').length,
          adultos: mine().map((a) => this.adultView(a, current.id)),
        },
      };
    }
    if (method !== 'post' && method !== 'put') return this.error(405, 'METODO_NO_PERMITIDO', 'Método no permitido.');
    if (!this.adultsSelfService.enabled) return this.error(503, 'AUTOSERVICIO_TUTORES_DESHABILITADO', 'Cargar adultos desde acá todavía no está habilitado.');
    const input = (body ?? {}) as Record<string, unknown>;
    const text = (key: string) => (typeof input[key] === 'string' && (input[key]).trim() !== '' ? (input[key]).trim() : null);
    const nombre = text('nombre');
    const apellido = text('apellido');
    if (method === 'post' && path === '/familia/tutores') {
      if (!idempotencyKey || !UUID_FORMAT.test(idempotencyKey)) return this.error(400, 'SOLICITUD_INVALIDA', 'La solicitud no es válida.');
      if (!nombre || !apellido) return this.error(400, 'VALIDACION', 'Revisá los datos.');
      const dni = text('dni')?.replace(/[.\s]/g, '') ?? null;
      const signature = JSON.stringify([current.id, nombre, apellido, dni, text('telefono'), text('email')?.toLowerCase() ?? null, text('parentesco')]);
      const scope = `${current.id}|${idempotencyKey}`;
      const previous = this.adultKeys.get(scope);
      if (previous) {
        const original = this.adultById(previous.id);
        return previous.signature === signature && original
          ? { status: 201, body: this.adultView(original, current.id) }
          : this.error(409, 'IDEMPOTENCY_KEY_REUTILIZADA', 'La clave ya se usó con otros datos.');
      }
      if (mine().filter((a) => a.origen === 'FAMILIA').length >= this.adultsSelfService.cap) return this.error(409, 'TOPE_TUTORES_ALCANZADO', 'Tu familia ya tiene el máximo de adultos.');
      if (this.adultDuplicate(familyId, null, nombre, apellido, dni)) return this.error(409, 'TUTOR_DUPLICADO', 'Ya existe un adulto con esos datos.');
      const created = this.addAdult(familyId, { nombre, apellido, dni, telefono: text('telefono'), email: text('email')?.toLowerCase() ?? null, parentesco: text('parentesco') });
      this.adultKeys.set(scope, { signature, id: created.id });
      return { status: 201, body: this.adultView(created, current.id) };
    }
    const id = path.split('/').pop()!;
    const adult = method === 'put' ? mine().find((a) => a.id === id) : undefined;
    if (method !== 'put' || !adult) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'La persona no existe.');
    if (!nombre || !apellido) return this.error(400, 'VALIDACION', 'Revisá los datos.');
    if (String(input.versionEsperada) !== String(adult.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'Los datos cambiaron.');
    const view = this.adultView(adult, current.id);
    if (view.esMiPerfil) return this.error(409, 'PERFIL_PROPIO', 'Tus propios datos se cambian desde Mis datos.');
    if (!view.editable) return this.error(409, 'TUTOR_CON_CUENTA', 'Esa persona actualiza sus datos ella misma.');
    const dni = text('dni') === null ? adult.dni : text('dni')!.replace(/[.\s]/g, '');
    if (nombre !== adult.nombre || apellido !== adult.apellido || dni !== adult.dni) {
      if (adult.estado === 'VERIFICADO') return this.error(409, 'IDENTIDAD_VERIFICADA', 'La identidad ya fue verificada.');
      if (!view.identidadEditable) return this.error(409, 'IDENTIDAD_CON_DNI_APROBADO', 'El club ya aprobó un DNI de esta persona.');
      if (this.adultDuplicate(familyId, adult.id, nombre, apellido, dni)) return this.error(409, 'TUTOR_DUPLICADO', 'Ya existe un adulto con esos datos.');
    }
    Object.assign(adult, { nombre, apellido, dni, telefono: text('telefono'), email: text('email')?.toLowerCase() ?? null, parentesco: text('parentesco'), version: adult.version + 1 });
    // A correction by the family sends an observed adult back to the club's inbox.
    if (adult.estado === 'OBSERVADO') Object.assign(adult, { estado: 'DECLARADO', motivoObservacion: null });
    return { status: 200, body: this.adultView(adult, current.id) };
  }

  /**
   * Mirrors VerificacionTutoresController (U21-BIS C2): GET /admin/tutores/por-verificar (DECLARADO by default, oldest first, with the full
   * DNI and the matches in OTHER families), POST /admin/tutores/{id}/verificacion and POST /admin/tutores/verificacion-lote (VERIFICAR only,
   * up to 50, each tutor with its own revision and its own outcome).
   */
  private adultsAdminRoute(method: string, path: string, params: URLSearchParams, current: FakeUser | undefined, body: unknown) {
    const single = method === 'post' ? /^\/admin\/tutores\/([^/]+)\/verificacion$/.exec(path) : null;
    const inbox = method === 'get' && path === '/admin/tutores/por-verificar';
    const batch = method === 'post' && path === '/admin/tutores/verificacion-lote';
    if (!inbox && !single && !batch) return null;
    if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
    if (this.session.pending || current.rol !== 'ADMIN') return this.error(403, 'ACCESO_DENEGADO', 'No tenés permiso para realizar esta acción.');
    const familyName = (familyId: string) => this.portalFamilies.get(familyId)?.nombreReferencia ?? this.families.find((f) => f.id === familyId)?.nombreReferencia ?? null;
    const familyActive = (familyId: string) => (this.portalFamilies.get(familyId)?.activa ?? this.families.find((f) => f.id === familyId)?.activa) !== false;
    const resultOf = (a: FakeAdult) => ({ tutorId: a.id, estado: a.estado, motivoObservacion: a.motivoObservacion, version: String(a.version) });

    if (inbox) {
      const estado = params.get('estado') ?? 'DECLARADO';
      if (estado !== 'DECLARADO' && estado !== 'OBSERVADO') return this.error(400, 'VALIDACION', 'Estado inválido.');
      const page = Number(params.get('page') ?? '0');
      const size = Number(params.get('size') ?? '20');
      const rows = this.adults.filter((a) => a.activo && a.estado === estado).sort((x, y) => x.order - y.order);
      return {
        status: 200,
        body: {
          contenido: rows.slice(page * size, page * size + size).map((a) => ({
            tutorId: a.id,
            familiaId: a.familyId,
            familiaNombre: familyName(a.familyId),
            nombre: a.nombre,
            apellido: a.apellido,
            dni: a.dni,
            telefono: a.telefono,
            email: a.email,
            parentesco: a.parentesco,
            estado: a.estado,
            motivoObservacion: a.motivoObservacion,
            origen: a.origen,
            tieneCuenta: a.hasAccount || a.ownerUserId !== null,
            cuentaConfirmada: false,
            dniFrente: a.dniFrente,
            dniDorso: a.dniDorso,
            coincidenciasEnOtrasFamilias: a.dni ? this.adults.filter((o) => o.activo && o.familyId !== a.familyId && o.dni === a.dni).length : 0,
            declaradoEn: a.declaradoEn,
            version: String(a.version),
          })),
          pagina: page,
          tamanio: size,
          totalElementos: rows.length,
        },
      };
    }

    if (single) {
      const input = (body ?? {}) as Record<string, unknown>;
      const motivo = typeof input.motivo === 'string' && input.motivo.trim() !== '' ? input.motivo.trim() : null;
      if (input.decision !== 'VERIFICAR' && input.decision !== 'OBSERVAR') return this.error(400, 'VALIDACION', 'Decisión inválida.');
      if (input.decision === 'OBSERVAR' && (!motivo || motivo.length > 500)) return this.error(400, 'VALIDACION', 'Para observar hay que indicar qué debe corregir la familia.');
      if (input.decision === 'VERIFICAR' && motivo) return this.error(400, 'VALIDACION', 'Verificar no lleva motivo.');
      const adult = this.adultById(single[1]!);
      if (!adult) return this.error(404, 'TUTOR_NO_ENCONTRADO', 'La persona no existe.');
      if (!familyActive(adult.familyId)) return this.error(409, 'FAMILIA_INACTIVA', 'La familia está inactiva.');
      if (!adult.activo) return this.error(409, 'ESTADO_INCOMPATIBLE', 'No se puede resolver en este estado.');
      const already = input.decision === 'VERIFICAR' ? adult.estado === 'VERIFICADO' : adult.estado === 'OBSERVADO' && adult.motivoObservacion === motivo;
      if (already) return { status: 200, body: resultOf(adult) };
      if (String(input.versionEsperada) !== String(adult.version)) return this.error(409, 'EDICION_DESACTUALIZADA', 'Los datos cambiaron.');
      if (input.decision === 'VERIFICAR') Object.assign(adult, { estado: 'VERIFICADO', motivoObservacion: null });
      else Object.assign(adult, { estado: 'OBSERVADO', motivoObservacion: motivo });
      adult.version += 1;
      return { status: 200, body: resultOf(adult) };
    }

    const items = ((body ?? {}) as { tutores?: { tutorId?: unknown; versionEsperada?: unknown }[] }).tutores;
    if (!Array.isArray(items) || items.length === 0 || items.length > 50) return this.error(400, 'VALIDACION', 'El lote debe tener entre 1 y 50 tutores.');
    if (new Set(items.map((i) => i.tutorId)).size !== items.length) return this.error(400, 'VALIDACION', 'Un tutor aparece más de una vez en el lote.');
    const resultados = items.map((item) => {
      const tutorId = String(item.tutorId);
      const outcome = (resultado: string, version: string | null = null) => ({ tutorId, resultado, version });
      const adult = this.adultById(tutorId);
      if (this.busyAdults.has(tutorId)) {
        this.busyAdults.delete(tutorId);
        return outcome('OCUPADO');
      }
      if (!adult) return outcome('TUTOR_NO_ENCONTRADO');
      if (!familyActive(adult.familyId)) return outcome('FAMILIA_INACTIVA');
      if (!adult.activo) return outcome('ESTADO_INCOMPATIBLE');
      if (adult.estado === 'VERIFICADO') return outcome('YA_VERIFICADO', String(adult.version));
      if (adult.estado !== 'DECLARADO') return outcome('ESTADO_INCOMPATIBLE');
      if (String(item.versionEsperada) !== String(adult.version)) return outcome('EDICION_DESACTUALIZADA');
      Object.assign(adult, { estado: 'VERIFICADO', motivoObservacion: null });
      adult.version += 1;
      return outcome('VERIFICADO', String(adult.version));
    });
    return { status: 200, body: { resultados } };
  }

  /**
   * Mirrors CuentasFamiliaAdminController (U21-BIS C0): GET /admin/familias/{id}/cuentas lists the FAMILIA accounts of the family;
   * POST …/cuentas/{cuentaId}/desactivar|reactivar is idempotent (503 GESTION_CUENTAS_DESHABILITADA while off; 404 FAMILIA_NO_ENCONTRADA /
   * CUENTA_NO_ENCONTRADA). A deactivated account loses its session on the next request, like the real revalidation.
   */
  private accountsRoute(method: string, path: string) {
    const list = /^\/admin\/familias\/([^/]+)\/cuentas$/.exec(path);
    const write = /^\/admin\/familias\/([^/]+)\/cuentas\/([^/]+)\/(desactivar|reactivar)$/.exec(path);
    if (!(method === 'get' && list) && !(method === 'post' && write)) return null;
    const familyId = (list ?? write)![1]!;
    if (!this.families.some((f) => f.id === familyId)) return this.error(404, 'FAMILIA_NO_ENCONTRADA', 'La familia no existe.');
    const members = [...this.users.values()].filter((u) => u.rol === 'FAMILIA' && (u.familiaId === undefined ? 'familia-1' : u.familiaId) === familyId);
    const view = (u: FakeUser) => ({ id: u.id, nombre: u.nombre, apellido: u.apellido, email: u.email, activa: u.activo !== false, ultimoAccesoEn: u.ultimoAccesoEn ?? null, creadaEn: null });
    if (list) return { status: 200, body: { gestionHabilitada: this.accountsManagement.enabled, cuentas: members.map(view) } };
    if (!this.accountsManagement.enabled) return this.error(503, 'GESTION_CUENTAS_DESHABILITADA', 'La gestión de cuentas no está habilitada.');
    const account = members.find((u) => u.id === write![2]);
    if (!account) return this.error(404, 'CUENTA_NO_ENCONTRADA', 'La cuenta no existe.');
    account.activo = write![3] === 'reactivar';
    return { status: 200, body: view(account) };
  }

  private error(status: number, codigo: string, mensaje = 'error') {
    return { status, body: { codigo, mensaje, detalles: [] } };
  }

  private identity(user: FakeUser, pending: boolean) {
    return {
      id: user.id,
      nombre: user.nombre,
      apellido: user.apellido,
      email: user.email,
      rol: user.rol,
      escuelaId: 'escuela-1',
      familiaId: user.rol === 'FAMILIA' ? (user.familiaId === undefined ? 'familia-1' : user.familiaId) : null,
      mfaPendiente: pending,
      mfaEnrolado: user.rol === 'ADMIN' && !!user.mfaEnrolado,
    };
  }

  private modulesFor(role: string): Partial<Record<ModuleKey, ModuleState>> {
    const on = (flag: boolean, otherwise: ModuleState | 'AUSENTE' = 'AUSENTE') => (flag ? ('ACTIVO' as const) : otherwise);
    const requests = on(this.solicitudesFamiliaDisponibles);
    const derived: Partial<Record<ModuleKey, ModuleState | 'AUSENTE'>> = role === 'ADMIN'
      ? {
          competencias: 'ACTIVO', confirmacionLista: 'ACTIVO', solicitudes: requests, responsabilidades: requests, correcciones: on(this.correctionsEnabled),
          empadronamiento: 'ACTIVO', altaResponsables: on(this.altaEnabled, 'CONSULTA'),
          gestionCuentas: on(this.accountsManagement.enabled, 'CONSULTA'), plantillas: 'ACTIVO', cargaPlantillas: 'ACTIVO', accesoPlantillas: 'ACTIVO', cargaDocumentos: on(this.documentUpload.enabled),
        }
      : {
          solicitudes: requests, correcciones: on(this.correctionsEnabled), empadronamiento: on(this.familyEnrollmentEnabled),
          perfil: on(this.profileSelfService.enabled, 'CONSULTA'), adultos: on(this.adultsSelfService.enabled, 'CONSULTA'),
          contacto: on(this.contactEnabled, 'CONSULTA'), cargaDocumentos: on(this.documentUpload.enabled),
        };
    // Like the server: with the templates switched off there is nothing to do in their section, unless a test forces it.
    if (this.modules.plantillas === 'AUSENTE') delete derived.accesoPlantillas;
    return Object.fromEntries(Object.entries({ ...derived, ...this.modules }).filter(([, state]) => state !== 'AUSENTE'));
  }

  private route(
    method: string,
    url: string,
    body: unknown,
    csrfHeader: string | null,
    idempotencyKey: string | null = null,
  ): { status: number; body?: unknown; headers?: Record<string, string> } {
    // No stored templates unless a test overrides it.
    if (method === 'get' && url === '/admin/lista-buena-fe/plantillas/disponibles') return { status: 200, body: [] };

    if (method === 'get' && url === '/auth/csrf') {
      if (!this.csrfToken) this.setCsrfCookie(`csrf-${this.requests.length}`);
      return { status: 200, body: { headerName: 'X-XSRF-TOKEN', token: `masked-${this.csrfToken}` } };
    }

    if (method !== 'get' && (!csrfHeader || csrfHeader !== this.csrfToken)) {
      return this.error(403, 'CSRF_INVALIDO', 'Token CSRF ausente o inválido.');
    }

    const sessionUserId = this.session?.userId;
    // A deactivated account (U21-BIS C0) loses its session on the next request, like the real per-request revalidation.
    const current = sessionUserId ? [...this.users.values()].find((u) => u.id === sessionUserId && u.activo !== false) : undefined;

    if (method === 'get' && url === '/auth/me') {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      return { status: 200, body: this.identity(current, this.session.pending) };
    }

    if (method === 'post' && (url === '/auth/login' || url === '/auth/admin/login')) {
      const wanted = url === '/auth/login' ? 'FAMILIA' : 'ADMIN';
      const { email, password } = body as { email: string; password: string };
      const user = this.users.get(email);
      if (!user || user.password !== password || user.rol !== wanted) return this.error(401, 'CREDENCIALES_INVALIDAS');
      this.session = { userId: user.id, pending: user.rol === 'ADMIN' };
      this.setCsrfCookie(null); // the backend discards the previous CSRF cookie on every session change
      return { status: 200, body: this.identity(user, user.rol === 'ADMIN') };
    }

    if (method === 'post' && url === '/auth/logout') {
      if (!this.session) return this.error(401, 'NO_AUTENTICADO');
      this.session = null;
      this.setCsrfCookie(null);
      return { status: 204 };
    }

    if (method === 'post' && url.startsWith('/auth/admin/mfa/')) {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (!this.session.pending) return this.error(403, 'ACCESO_DENEGADO');
      if (url.endsWith('/enrolar')) {
        this.enrolledInFlight.add(current.id);
        return { status: 200, body: { otpauthUri: `otpauth://totp/Banfield:${current.email}?secret=${FAKE_SECRET}`, secretoBase32: FAKE_SECRET } };
      }
      const wasEnrolled = !!current.mfaEnrolado;
      if (url.endsWith('/verificar') && !wasEnrolled) return this.error(409, 'MFA_ESTADO_INVALIDO');
      if (url.endsWith('/confirmar') && (wasEnrolled || !this.enrolledInFlight.has(current.id))) return this.error(409, 'MFA_ESTADO_INVALIDO');
      if ((body as { codigo: string }).codigo !== VALID_TOTP) return this.error(401, 'CODIGO_MFA_INVALIDO');
      current.mfaEnrolado = true;
      this.session = { userId: current.id, pending: false };
      this.setCsrfCookie(null);
      return { status: 200, body: this.identity(current, false) };
    }

    if (method === 'get' && url === '/modulos') {
      if (!this.session || !current) return this.error(401, 'NO_AUTENTICADO');
      if (this.session.pending) return this.error(403, 'ACCESO_DENEGADO');
      return { status: 200, body: { modulos: this.modulesFor(current.rol) } };
    }

    const parsed = new URL(url, 'http://fake.local');
    // Competitions default to switched off; their tests override this answer.
    if (method === 'get' && parsed.pathname === '/familia/competencias') {
      return { status: 200, body: { habilitado: false, contenido: [], pagina: 0, tamanio: 10, totalElementos: 0 } };
    }
    const responsables = this.responsablesAdminRoute(method, parsed.pathname, parsed.searchParams, current, body, idempotencyKey);
    if (responsables) return responsables;
    const adultsAdmin = this.adultsAdminRoute(method, parsed.pathname, parsed.searchParams, current, body);
    if (adultsAdmin) return adultsAdmin;
    const solicitudesAdmin = this.solicitudesAdminRoute(method, parsed.pathname, parsed.searchParams, current, body);
    if (solicitudesAdmin) return solicitudesAdmin;
    const adminDocuments = this.adminDocumentsRoute(method, parsed.pathname, parsed.searchParams, current, csrfHeader, body);
    if (adminDocuments) return adminDocuments;
    const handled = this.invitationsRoute(method, parsed.pathname, parsed.searchParams, body, current, idempotencyKey);
    if (handled) return handled;
    const portal = this.portalRoute(method, parsed.pathname, parsed.searchParams, current, body, idempotencyKey);
    if (portal) return portal;

    return this.error(404, 'RECURSO_NO_ENCONTRADO');
  }
}

/** The neutral name the mock sends for a stored file: never the name the family chose. */
function defaultDisposition(type: string): string {
  const extension = type === 'application/pdf' ? 'pdf' : type === 'image/jpeg' ? 'jpg' : 'png';
  return `attachment; filename="documento.${extension}"`;
}

function toBlob(data: unknown): Blob {
  return typeof data === 'string' ? new Blob([data], { type: 'text/html' }) : new Blob([JSON.stringify(data)], { type: 'application/json' });
}
