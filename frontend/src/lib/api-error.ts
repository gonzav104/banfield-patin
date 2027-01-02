import { isAxiosError } from 'axios';

export type ApiErrorKind =
  | 'network'
  | 'unauthenticated'
  | 'forbidden'
  | 'csrf'
  | 'unavailable'
  | 'validation'
  | 'conflict'
  | 'server'
  | 'unknown';

export interface ApiFieldDetail {
  campo?: string | null;
  mensaje?: string | null;
}

interface BackendErrorBody {
  codigo?: unknown;
  mensaje?: unknown;
  detalles?: unknown;
}

/** Normalised error for every failed backend interaction. Never carries credentials or tokens. */
export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number | null;
  readonly code: string | null;
  readonly details: ApiFieldDetail[];
  /** The wait ran out. */
  readonly timedOut: boolean;
  /** A change was sent and no definite answer came back: it may have been saved or not. */
  unconfirmed = false;

  constructor(
    kind: ApiErrorKind,
    message: string,
    options: { status?: number | null; code?: string | null; details?: ApiFieldDetail[]; timedOut?: boolean } = {},
  ) {
    super(message);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = options.status ?? null;
    this.code = options.code ?? null;
    this.details = options.details ?? [];
    this.timedOut = options.timedOut ?? false;
  }

  static from(error: unknown): ApiError {
    if (error instanceof ApiError) return error;
    if (!isAxiosError(error)) {
      return new ApiError('unknown', 'Ocurrió un error inesperado.');
    }
    const response = error.response;
    if (!response) {
      const timedOut = error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT';
      return new ApiError('network', 'No pudimos conectar con el servidor.', { timedOut });
    }
    const body = (response.data ?? {}) as BackendErrorBody;
    const code = typeof body.codigo === 'string' ? body.codigo : null;
    const message = typeof body.mensaje === 'string' ? body.mensaje : 'La solicitud no pudo completarse.';
    const details = Array.isArray(body.detalles) ? (body.detalles as ApiFieldDetail[]) : [];
    const options = { status: response.status, code, details };
    const status = response.status;

    if (status === 401) return new ApiError('unauthenticated', message, options);
    if (status === 403) return new ApiError(code === 'CSRF_INVALIDO' ? 'csrf' : 'forbidden', message, options);
    if (status === 400) return new ApiError('validation', message, options);
    if (status === 409) return new ApiError('conflict', message, options);
    if (status === 503 || status === 502 || status === 504) return new ApiError('unavailable', message, options);
    if (status >= 500) return new ApiError('server', message, options);
    return new ApiError('unknown', message, options);
  }
}

export function isApiError(error: unknown, kind?: ApiErrorKind): error is ApiError {
  return error instanceof ApiError && (kind === undefined || error.kind === kind);
}

const REFUSED_CODES = new Set(['VALIDACION', 'CONFLICTO_CONCURRENCIA', 'EMPADRONAMIENTO_DESHABILITADO']);

/**
 * The server certainly did not save, and what is on screen is still current: the dialog can stay open with what was typed. Any other
 * failure (a stale revision, an uncertain answer) has to show first what the server has.
 */
export const isPlainRefusal = (error: ApiError): boolean => error.status === 429 || (error.code !== null && REFUSED_CODES.has(error.code));

/** Data already read must not stay on screen when the server no longer lets this session read it. */
export const isAccessDenied = (error: ApiError): boolean => error.kind === 'forbidden' || error.kind === 'unauthenticated';

/** The server could not be reached, which says nothing about the data: what was read before is still the best there is. */
const isOutage = (error: unknown): boolean => {
  const problem = ApiError.from(error);
  return problem.kind === 'network' || (problem.kind === 'unavailable' && problem.code === null);
};

/**
 * Nothing of a failed read may stay on screen: nothing was read, or the server answered something else than an outage (no permission,
 * gone, refused). During an outage the screen keeps what it had, and with it what the person is typing.
 */
export const readLost = (query: { isError: boolean; data: unknown; error: unknown }): boolean =>
  query.isError && (query.data === undefined || !isOutage(query.error));

/** For a read whose «there is none yet» arrives as an error with its own code: that answer is data (`null`), like any other. */
export const noneWhen =
  (code: string) =>
  (error: unknown): null => {
    if (ApiError.from(error).code === code) return null;
    throw error;
  };
