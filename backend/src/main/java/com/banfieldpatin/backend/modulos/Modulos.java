package com.banfieldpatin.backend.modulos;

import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/** Response of GET /api/modulos. A key that is absent is not offered to this session. */
public record Modulos(@Schema(description = "Estado por módulo del rol de la sesión. Una clave ausente significa que no se ofrece.")
		Map<String, EstadoModulo> modulos) {
}
