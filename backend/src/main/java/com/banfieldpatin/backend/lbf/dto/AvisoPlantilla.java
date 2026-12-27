package com.banfieldpatin.backend.lbf.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Algo que el sistema no puede decidir y ADMIN tiene que mirar. Nunca cita lo que contiene el archivo. */
public record AvisoPlantilla(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Grupo del aviso, los mismos que en un rechazo") String motivo,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Qué pasa y qué hay que comprobar") String mensaje,
		@Schema(nullable = true, description = "Hoja y celdas donde mirar") String detalle) {
}
