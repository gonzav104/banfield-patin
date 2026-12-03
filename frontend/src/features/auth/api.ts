import { z } from 'zod';
import { ApiError, isApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';

export const authUserSchema = z.object({
  id: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  email: z.string(),
  rol: z.enum(['ADMIN', 'FAMILIA']),
  escuelaId: z.string().nullable().optional(),
  familiaId: z.string().nullable().optional(),
  mfaPendiente: z.boolean(),
  mfaEnrolado: z.boolean(),
});

export type AuthUser = z.infer<typeof authUserSchema>;

const mfaEnrollmentSchema = z.object({ otpauthUri: z.string(), secretoBase32: z.string() });
export type MfaEnrollment = z.infer<typeof mfaEnrollmentSchema>;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) {
    throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  }
  return result.data;
}

export interface Credentials {
  email: string;
  password: string;
}

/** Restores the session from the HttpOnly cookie. `null` means there is no valid session (401). */
export async function fetchSession(): Promise<AuthUser | null> {
  try {
    return parse(authUserSchema, await apiGet('/auth/me'));
  } catch (error) {
    if (isApiError(error, 'unauthenticated')) return null;
    throw error;
  }
}

/** A /api/auth/me answer that proves nothing: the identity stays unverified, neither confirmed nor closed. */
export class SesionSinVerificar extends ApiError {
  constructor() {
    super('unauthenticated', 'No pudimos confirmar la sesión.', { status: 401 });
  }
}

/**
 * Re-check of a session that is already known. Unlike `fetchSession`, only a 401 that carries a code closes it: the
 * backend always sends one, so a bare 401 comes from something in between and throws `SesionSinVerificar`.
 */
export async function verificarSesion(): Promise<AuthUser | null> {
  try {
    return parse(authUserSchema, await apiGet('/auth/me'));
  } catch (error) {
    if (!isApiError(error, 'unauthenticated')) throw error;
    if (error.code === null) throw new SesionSinVerificar();
    return null;
  }
}

export async function loginFamily(credentials: Credentials): Promise<AuthUser> {
  return parse(authUserSchema, await apiWrite('post', '/auth/login', credentials));
}

export async function loginAdmin(credentials: Credentials): Promise<AuthUser> {
  return parse(authUserSchema, await apiWrite('post', '/auth/admin/login', credentials));
}

export async function logout(): Promise<void> {
  try {
    await apiWrite('post', '/auth/logout');
  } catch (error) {
    // Only the server saying there is no session confirms it is closed. A local refusal, a transport failure or a 401
    // without a code proves nothing about the session.
    if (!(isApiError(error, 'unauthenticated') && error.status === 401 && error.code === 'NO_AUTENTICADO')) throw error;
  }
}

/** `beforeWrite` throws when the account that asked for the second-factor step is no longer the signed-in one. */
export async function enrollMfa(beforeWrite?: () => void): Promise<MfaEnrollment> {
  return parse(mfaEnrollmentSchema, await apiWrite('post', '/auth/admin/mfa/enrolar', undefined, beforeWrite));
}

export async function confirmMfa(code: string, beforeWrite?: () => void): Promise<AuthUser> {
  return parse(authUserSchema, await apiWrite('post', '/auth/admin/mfa/confirmar', { codigo: code }, beforeWrite));
}

export async function verifyMfa(code: string, beforeWrite?: () => void): Promise<AuthUser> {
  return parse(authUserSchema, await apiWrite('post', '/auth/admin/mfa/verificar', { codigo: code }, beforeWrite));
}
