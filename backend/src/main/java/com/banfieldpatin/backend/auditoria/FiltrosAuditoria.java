package com.banfieldpatin.backend.auditoria;

import java.util.List;
import java.util.UUID;

/** The values the audit filters can take in this school. */
public record FiltrosAuditoria(List<String> acciones, List<String> recursos, List<UsuarioAuditable> usuarios) {

	public record UsuarioAuditable(UUID id, String nombre) {
	}
}
