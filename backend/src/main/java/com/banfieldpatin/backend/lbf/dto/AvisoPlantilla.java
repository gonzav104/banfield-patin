package com.banfieldpatin.backend.lbf.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import io.swagger.v3.oas.annotations.media.Schema;

/** Algo que el sistema no puede decidir y ADMIN tiene que mirar. Nunca cita lo que contiene el archivo. */
public record AvisoPlantilla(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Grupo del aviso, los mismos que en un rechazo") String motivo,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Qué pasa y qué hay que comprobar") String mensaje,
		@Schema(nullable = true, description = "Hoja y celdas donde mirar") String detalle) {

	@JsonCreator
	public AvisoPlantilla {
	}

	/** Las primeras revisiones guardaban un solo texto, con las celdas adentro. No se pueden modificar: se leen así. */
	@JsonCreator(mode = JsonCreator.Mode.DELEGATING)
	static AvisoPlantilla anterior(String texto) {
		return new AvisoPlantilla("ESTRUCTURA", "Hay algo para comprobar en el Excel antes de activarla.", texto);
	}
}
