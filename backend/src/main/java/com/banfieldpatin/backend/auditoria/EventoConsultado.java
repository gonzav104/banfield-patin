package com.banfieldpatin.backend.auditoria;

import java.time.Instant;
import java.util.UUID;

/** One audit event as ADMIN sees it: who, what, on which resource and when. No IP, user agent or free-form detail. */
public record EventoConsultado(long id, Instant fecha, String accion, String recursoTipo, UUID recursoId,
		UUID usuarioId, String usuario) {
}
