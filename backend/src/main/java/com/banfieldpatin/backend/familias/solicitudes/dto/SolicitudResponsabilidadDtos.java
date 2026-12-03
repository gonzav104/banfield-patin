package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class SolicitudResponsabilidadDtos {

	private SolicitudResponsabilidadDtos() { }

	@Schema(name = "SolicitudResponsabilidadAlta", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record Alta(@NotNull UUID tutorId, @NotNull UUID deportistaId, @NotNull TipoVinculoTutor tipoDeclarado) {
		@JsonAnySetter
		void rechazarCampoDesconocido(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}
	}

	@Schema(name = "SolicitudResponsabilidadCorreccion", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record Correccion(@NotNull TipoVinculoTutor tipoDeclarado,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$")
			@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {
		@JsonAnySetter
		void rechazarCampoDesconocido(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}
	}

	@Schema(name = "SolicitudResponsabilidadResultadoAlta")
	public record ResultadoAlta(UUID id, Estado estado) { }

	@Schema(name = "SolicitudResponsabilidadResumen")
	public record Resumen(UUID id, Estado estado, String version, OffsetDateTime creadaEn, OffsetDateTime actualizadaEn,
			@JsonInclude(JsonInclude.Include.NON_NULL) ReferenciasResponsabilidad referencias) { }

	@JsonInclude(JsonInclude.Include.NON_NULL)
	@Schema(name = "SolicitudResponsabilidadDetalle")
	public record Detalle(UUID id, Estado estado, String version, OffsetDateTime creadaEn, OffsetDateTime actualizadaEn,
			String motivoCodigo, String motivoDetalle, UUID tutorId, UUID deportistaId, TipoVinculoTutor tipoDeclarado,
			ReferenciasResponsabilidad referencias) { }
}
