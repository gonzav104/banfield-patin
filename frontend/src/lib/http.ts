import axios, { AxiosError, AxiosHeaders, isAxiosError } from 'axios';
import { ApiError } from './api-error';
import { reportAnswer, reportSilence } from './connection';

/**
 * Single HTTP client for the whole app.
 *
 * - The session lives in an HttpOnly cookie set by the backend; the browser sends it (`withCredentials`).
 *   JavaScript never sees or stores the JWT.
 * - Writes need a CSRF header: the backend exposes the token in the readable XSRF-TOKEN cookie after
 *   `GET /api/auth/csrf`. The cookie is only readable when the SPA and the API share an origin
 *   (Vite proxy in development, reverse proxy in production).
 */
export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  withCredentials: true,
  timeout: 15_000,
  headers: { Accept: 'application/json' },
});

/**
 * Session events raised by the client:
 * - `lost`: the backend said the session is gone (401 NO_AUTENTICADO).
 * - `suspect`: an authenticated request got a 401 WITHOUT a code (for example from a proxy). The session is re-checked
 *   through /api/auth/me instead of being dropped: a 503 or a network failure there never closes it.
 */
export type SessionEvent = 'lost' | 'suspect';
type SessionEventListener = (event: SessionEvent) => void;
let sessionEventListener: SessionEventListener | null = null;

/** Registers the single callback for session events (wired by the app providers). */
export function setSessionEventListener(listener: SessionEventListener | null): void {
  sessionEventListener = listener;
}

// Public endpoints and the session check itself: a 401 from them says nothing new about an existing session.
const NO_SESSION_CHECK = new Set(['/auth/me', '/auth/csrf', '/auth/login', '/auth/admin/login', '/auth/invitaciones/validar', '/auth/registro/invitacion']);

function requestPath(error: unknown): string {
  const url = isAxiosError(error) ? (error.config?.url ?? '') : '';
  return url.split('?')[0] ?? '';
}

// Every code the backend answers when a switched-off module is asked for something: what was offered is out of date.
const MODULE_OFF_CODE = /_DESHABILITAD[OA]S?$/;
let moduleOffListener: (() => void) | null = null;

export function setModuleOffListener(listener: (() => void) | null): void {
  moduleOffListener = listener;
}

/** Normalises a failed request into an ApiError and raises the session events it implies. */
function rejectAsApiError(error: unknown): Promise<never> {
  const apiError = ApiError.from(error);
  if (apiError.kind === 'unauthenticated') {
    if (apiError.code === 'NO_AUTENTICADO') {
      sessionEventListener?.('lost');
    } else if (apiError.code === null && !NO_SESSION_CHECK.has(requestPath(error))) {
      sessionEventListener?.('suspect');
    }
  }
  if (apiError.code !== null && MODULE_OFF_CODE.test(apiError.code)) moduleOffListener?.();
  reportReachability(error, apiError);
  return Promise.reject(apiError);
}

/**
 * No answer, or a proxy that could not reach the server. Only a successful answer ends the silence: a failure that arrives is not
 * the server being back. A request the app itself cancelled says nothing.
 */
function reportReachability(error: unknown, apiError: ApiError): void {
  if (isAxiosError(error) && error.code === AxiosError.ERR_CANCELED) return;
  if (apiError.kind === 'network' || (apiError.kind === 'unavailable' && apiError.code === null)) reportSilence();
}

http.interceptors.response.use((response) => {
  if (response.status < 400) reportAnswer(); // binary reads accept every status here and reject it later
  return response;
}, rejectAsApiError);

let writeBarrier: (() => void) | null = null;

/** Registers the last check before any write leaves the client; it throws to stop the dispatch. */
export function setWriteBarrier(barrier: (() => void) | null): void {
  writeBarrier = barrier;
}

let sessionEpoch = 0;

/** Marks that the session ended or changed hands: what was requested on its behalf is no longer dispatched or applied. */
export function endSessionEpoch(): void {
  sessionEpoch += 1;
}

/** Captures the current session; the returned check throws once it has ended or belongs to someone else. */
function sameSession(): () => void {
  const epoch = sessionEpoch;
  return () => {
    if (epoch !== sessionEpoch) throw new ApiError('unauthenticated', 'La sesión cambió.', { code: 'SESION_FINALIZADA' });
  };
}

const CSRF_COOKIE = 'XSRF-TOKEN';
const DEFAULT_CSRF_HEADER = 'X-XSRF-TOKEN';

function readCookie(name: string): string | null {
  for (const part of document.cookie.split(';')) {
    const [key, ...rest] = part.trim().split('=');
    if (key === name) return decodeURIComponent(rest.join('='));
  }
  return null;
}

interface CsrfPayload {
  headerName?: unknown;
}

/**
 * Asks the backend for a CSRF token right before every write. Nothing is cached: login, logout and MFA
 * steps discard the previous token on the server, so a cached value would be stale after any session change.
 */
async function fetchCsrf(): Promise<{ headerName: string; token: string }> {
  const { data } = await http.get<CsrfPayload>('/auth/csrf');
  const token = readCookie(CSRF_COOKIE);
  if (!token) {
    throw new ApiError('csrf', 'No pudimos obtener el token de seguridad. Recargá la página e intentá de nuevo.');
  }
  const headerName = typeof data?.headerName === 'string' ? data.headerName : DEFAULT_CSRF_HEADER;
  return { headerName, token };
}

/**
 * Optional settings of one write. `headers` are sent as well (for example `Idempotency-Key`), but they can never replace
 * the CSRF header. `timeout` overrides the default 15 s (a file upload on a slow phone takes longer). `onUploadProgress`
 * receives the fraction sent, from 0 to 1, when the browser reports it.
 */
export interface WriteOptions {
  headers?: Record<string, string>;
  timeout?: number;
  signal?: AbortSignal;
  /** Recheck a private form's identity after capturing CSRF and before dispatch. */
  verifyBeforeDispatch?: () => Promise<void>;
  onUploadProgress?: (fraction: number) => void;
}

/** Extra headers plus the CSRF header, which an extra header with the same name (in any case) can never replace. */
function withCsrfHeader(headers: Record<string, string> | undefined, headerName: string, token: string): Record<string, string> {
  const extra = Object.fromEntries(Object.entries(headers ?? {}).filter(([name]) => name.toLowerCase() !== headerName.toLowerCase()));
  return { ...extra, [headerName]: token };
}

/** Signing in or out and the second-factor steps: repeating them duplicates nothing, so a missing answer leaves no doubt to solve. */
const SAFE_TO_REPEAT = /^\/auth\/(login$|admin\/login$|logout$|mfa\/)/;

/** No answer, or a server failure that the backend did not explain with a code: the change may have been applied. */
function markUnconfirmed(url: string, error: unknown): never {
  if (error instanceof ApiError && !SAFE_TO_REPEAT.test(url)) {
    error.unconfirmed = error.kind === 'network' || (error.status !== null && error.status >= 500 && error.code === null);
  }
  throw error;
}

/** State-changing request with a fresh CSRF header. Never retried automatically: a failed write is ambiguous. */
async function sendWrite<T = void>(
  method: 'post' | 'put' | 'patch' | 'delete',
  url: string,
  data?: unknown,
  beforeWrite?: () => void,
  options: WriteOptions = {},
): Promise<T> {
  // Signing out is the one write allowed while the identity is unverified or already gone: it only takes access away.
  const signingOut = method === 'post' && url === '/auth/logout';
  const stillCurrent = signingOut ? () => undefined : sameSession();
  const { headerName, token } = await fetchCsrf();
  if (options.verifyBeforeDispatch) await options.verifyBeforeDispatch();
  beforeWrite?.();
  stillCurrent();
  if (!signingOut) writeBarrier?.();
  const progress = options.onUploadProgress;
  const response = await http.request<T>({
    method,
    url,
    data,
    ...(options.signal ? { signal: options.signal } : {}),
    headers: withCsrfHeader(options.headers, headerName, token),
    // After the identity check, do not let the adapter replace the captured token with a newer cookie.
    ...(options.verifyBeforeDispatch ? { withXSRFToken: false } : {}),
    ...(options.timeout === undefined ? {} : { timeout: options.timeout }),
    ...(progress ? { onUploadProgress: (event) => event.total && progress(Math.min(event.loaded / event.total, 1)) } : {}),
  }).catch((error: unknown) => markUnconfirmed(url, error));
  stillCurrent(); // a late answer never restores anything of a session that is gone
  return response.data;
}

/** Writes on their way, so that a double click (which arrives before the button is disabled) does not send a second one. */
const inFlight = new Map<string, { sameSession: () => void; answer: Promise<unknown> }>();

/**
 * Two identical writes at the same moment are one: both callers get the single answer. Files and writes with per-call hooks are
 * always sent, and so is a repeat once the first has been answered.
 */
export function apiWrite<T = void>(
  method: 'post' | 'put' | 'patch' | 'delete',
  url: string,
  data?: unknown,
  beforeWrite?: () => void,
  options: WriteOptions = {},
): Promise<T> {
  const alone = beforeWrite !== undefined || Object.keys(options).length > 0 || data instanceof FormData || data instanceof Blob;
  if (alone) return sendWrite<T>(method, url, data, beforeWrite, options);
  const key = JSON.stringify([method, url, data ?? null]);
  const pending = inFlight.get(key);
  if (pending) {
    try {
      pending.sameSession();
      return pending.answer as Promise<T>;
    } catch {
      // Sent by a session that is gone: this is a new write.
    }
  }
  const entry = { sameSession: sameSession(), answer: sendWrite<T>(method, url, data, beforeWrite, options) };
  inFlight.set(key, entry);
  const settle = () => {
    if (inFlight.get(key) === entry) inFlight.delete(key);
  };
  void entry.answer.then(settle, settle);
  return entry.answer;
}

export async function apiGet<T>(url: string): Promise<T> {
  const response = await http.get<T>(url);
  return response.data;
}

/** Optional settings of a binary read. `headers` can never replace the CSRF header; `timeout` overrides the 60 s default. */
export interface BlobOptions {
  headers?: Record<string, string>;
  timeout?: number;
}

/** A binary answer, kept in memory only. `contentType` is the media type without parameters, lower-cased (null when absent). */
export interface BlobResponse {
  blob: Blob;
  contentType: string | null;
  /** The raw Content-Disposition header (null when absent or unreadable). The caller decides what name, if any, to trust. */
  contentDisposition: string | null;
}

/** Downloads of private files are larger than JSON answers: a slow connection needs more than the 15 s default. */
export const BLOB_TIMEOUT_MS = 60_000;
/** An error body bigger than this is not a JSON error of the API: it is never read. */
const MAX_ERROR_BODY_BYTES = 64 * 1024;

/** FileReader instead of `Blob.text()`, which some runtimes (jsdom among them) do not implement. */
function readBlobText(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(typeof reader.result === 'string' ? reader.result : '');
    reader.onerror = () => reject(reader.error ?? new Error('unreadable'));
    reader.readAsText(blob);
  });
}

async function readJsonError(data: unknown): Promise<unknown> {
  if (!(data instanceof Blob) || data.size === 0 || data.size > MAX_ERROR_BODY_BYTES) return {};
  try {
    const parsed: unknown = JSON.parse(await readBlobText(data));
    return parsed !== null && typeof parsed === 'object' ? parsed : {};
  } catch {
    return {}; // not JSON (for example a proxy page): the error keeps its status and no code
  }
}

/**
 * GET of a private binary file with a fresh CSRF header (some file routes require it on reads, to keep a third-party page from
 * triggering an audited access). Never retried automatically: every successful read may be an audited access. Every status is
 * accepted at the transport level so that an error body, which arrives as a Blob, is read as JSON BEFORE it is normalised: the
 * caller gets the same `ApiError` (code included) and the same session events as with any other request. The server text is never
 * surfaced by this function; only `codigo` drives the UI.
 */
export function apiGetBlob(url: string, options: BlobOptions = {}): Promise<BlobResponse> {
  return requestBlob('get', url, options);
}

/** Same guarantees for a private file that the backend builds on request (a POST, so it is never prefetched). */
export function apiPostBlob(url: string, options: BlobOptions = {}): Promise<BlobResponse> {
  return requestBlob('post', url, options);
}

async function requestBlob(method: 'get' | 'post', url: string, options: BlobOptions): Promise<BlobResponse> {
  const stillCurrent = sameSession();
  const { headerName, token } = await fetchCsrf();
  stillCurrent();
  // Same order as apiWrite: the last check runs after the CSRF round trip, right before dispatch.
  if (method === 'post') writeBarrier?.();
  const response = await http.request<unknown>({
    method,
    url,
    responseType: 'blob',
    // The app asks for JSON by default, which a route that only produces a file rejects.
    headers: withCsrfHeader({ Accept: '*/*', ...options.headers }, headerName, token),
    timeout: options.timeout ?? BLOB_TIMEOUT_MS,
    validateStatus: () => true,
  });
  stillCurrent(); // a private file of a session that is gone is never handed over
  if (response.status < 200 || response.status >= 300) {
    const data = await readJsonError(response.data);
    const failed = new AxiosError(`Request failed with status code ${response.status}`, AxiosError.ERR_BAD_RESPONSE, response.config, response.request, {
      ...response,
      data,
    });
    return rejectAsApiError(failed);
  }
  if (!(response.data instanceof Blob)) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  const headers = AxiosHeaders.from(response.headers as Record<string, string>);
  const rawType = headers.get('content-type');
  const contentType = typeof rawType === 'string' ? (rawType.split(';')[0]?.trim().toLowerCase() ?? '') || null : null;
  const rawDisposition = headers.get('content-disposition');
  return { blob: response.data, contentType, contentDisposition: typeof rawDisposition === 'string' ? rawDisposition : null };
}
