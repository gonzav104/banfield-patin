package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.dto.DatosDeportista;
import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class SolicitudFamiliaDtos {

	private SolicitudFamiliaDtos() { }

	public enum Estado {
		PENDIENTE, OBSERVADA, APROBADA, RECHAZADA, CANCELADA;

		public boolean abierta() {
			return this == PENDIENTE || this == OBSERVADA;
		}
	}

	@Schema(name = "SolicitudDeportistaAlta")
	public record Alta(@NotNull @Valid DeportistaSolicitud datos,
			@NotBlank @Size(max = 100) String relacionDeclarada) {
		public Alta {
			relacionDeclarada = DatosDeportista.recortar(relacionDeclarada);
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Alta[***]";
		}
	}

	@Schema(name = "SolicitudDeportistaCorreccion")
	public record Correccion(@NotNull @Valid DeportistaSolicitud datos,
			@NotBlank @Size(max = 100) String relacionDeclarada,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$")
			@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {
		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Correccion[***]";
		}
	}

	@Schema(name = "SolicitudDeportistaResultadoAlta")
	public record ResultadoAlta(UUID id, Estado estado) { }

	@Schema(name = "SolicitudDeportistaResumen")
	public record Resumen(UUID id, Estado estado, String version, OffsetDateTime creadaEn, OffsetDateTime actualizadaEn,
			@Schema(nullable = true, description = "Nombre declarado; nulo cuando la solicitud ya se resolvió y sus datos se retiraron")
			String nombre,
			@Schema(nullable = true, description = "Apellido declarado; nulo en los mismos casos que el nombre")
			String apellido) {
		@Override
		public String toString() {
			return "Resumen[id=" + id + ", estado=" + estado + "]";
		}
	}

	@Schema(name = "SolicitudDeportistaDetalle")
	public record SolicitudDetalle(UUID id, Estado estado, String version, OffsetDateTime creadaEn,
			OffsetDateTime actualizadaEn, String motivoCodigo, String motivoDetalle,
			String dniEnmascarado, String nombre, String apellido, LocalDate fechaNacimiento,
			String nacionalidad, String domicilio, String otrosDatosDomicilio, String localidad, String partido,
			String codigoPostal, String telefonoContacto, String emailFederativo, String relacionDeclarada) {
		@Override
		public String toString() {
			return "SolicitudDetalle[***]";
		}
	}
}
