package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.Cuil;
import com.banfieldpatin.backend.deportistas.Dni;
import com.banfieldpatin.backend.deportistas.dto.DatosDeportista;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.portal.contacto.ContactoActualizacion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Family requests to correct an athlete (U21-BIS C5-2). Closed bodies; proposed values are validated and normalized like the
 * athlete's own data and never compared with anything stored. Personal data is never printed.
 */
public final class SolicitudCorreccionDtos {

	private SolicitudCorreccionDtos() { }

	public enum Tipo { CORRECCION_IDENTIDAD, CORRECCION_CONTACTO }

	/** Only the fields to correct: a blank or omitted one is not proposed. */
	@Schema(name = "SolicitudCorreccionIdentidad", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record IdentidadSolicitada(
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String nombre,
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String apellido,
			@Size(max = 20) @Dni String dni,
			@Size(max = 20) @Cuil String cuil,
			@Past LocalDate fechaNacimiento) {
		public IdentidadSolicitada {
			nombre = DatosDeportista.opcional(nombre);
			apellido = DatosDeportista.opcional(apellido);
			dni = DatosDeportista.opcional(dni);
			cuil = DatosDeportista.opcional(cuil);
		}

		@JsonIgnore
		@Schema(hidden = true)
		@AssertTrue(message = "Indicá al menos un dato a corregir")
		public boolean isConAlgunDato() {
			return nombre != null || apellido != null || dni != null || cuil != null || fechaNacimiento != null;
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "IdentidadSolicitada[***]";
		}
	}

	/** Proposed full replacement of the six contact fields: a blank or omitted one proposes no data. */
	@Schema(name = "SolicitudCorreccionContacto", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record Contacto(
			@Size(max = 180) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String domicilio,
			@Size(max = 250) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String otrosDatosDomicilio,
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String localidad,
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String partido,
			@Size(max = 15) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String codigoPostal,
			@Size(max = 40) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String telefonoContacto) {
		public Contacto {
			domicilio = DatosDeportista.opcional(domicilio);
			otrosDatosDomicilio = DatosDeportista.opcional(otrosDatosDomicilio);
			localidad = DatosDeportista.opcional(localidad);
			partido = DatosDeportista.opcional(partido);
			codigoPostal = DatosDeportista.opcional(codigoPostal);
			telefonoContacto = DatosDeportista.opcional(telefonoContacto);
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Contacto[***]";
		}
	}

	@Schema(name = "SolicitudCorreccionAlta", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record Alta(@NotNull UUID deportistaId, @NotNull Tipo tipo, @Valid IdentidadSolicitada identidad, @Valid Contacto contacto) {
		@JsonIgnore
		@Schema(hidden = true)
		@AssertTrue(message = "Enviá solo los datos que corresponden al tipo de corrección")
		public boolean isDatosDelTipo() {
			return tipo == null || (tipo == Tipo.CORRECCION_IDENTIDAD
					? identidad != null && contacto == null : contacto != null && identidad == null);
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

	/** Replaces what an open request proposes; the athlete and the type never change. */
	@Schema(name = "SolicitudCorreccionCambio", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record Cambio(@Valid IdentidadSolicitada identidad, @Valid Contacto contacto,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$")
			@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {
		@JsonIgnore
		@Schema(hidden = true)
		@AssertTrue(message = "Enviá los datos de identidad o los de contacto")
		public boolean isUnSoloBloque() {
			return (identidad == null) != (contacto == null);
		}

		public Tipo tipo() {
			return identidad != null ? Tipo.CORRECCION_IDENTIDAD : Tipo.CORRECCION_CONTACTO;
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Cambio[***]";
		}
	}

	@Schema(name = "SolicitudCorreccionResultadoAlta")
	public record ResultadoAlta(UUID id, Estado estado) { }

	/** Name on the athlete's record, only while the family keeps an ACTIVE link. */
	@Schema(name = "SolicitudCorreccionDeportista")
	public record Deportista(String nombre, String apellido) {
		@Override
		public String toString() {
			return "Deportista[***]";
		}
	}

	@Schema(name = "SolicitudCorreccionResumen")
	public record Resumen(UUID id, Tipo tipo, Estado estado, String version, OffsetDateTime creadaEn,
			OffsetDateTime actualizadaEn, @JsonInclude(JsonInclude.Include.NON_NULL) Deportista deportista) { }

	/** The own proposal: the DNI masked and the CUIL never returned, only whether it was proposed. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	@Schema(name = "SolicitudCorreccionIdentidadPropuesta")
	public record IdentidadPropuesta(String nombre, String apellido, String dniEnmascarado, boolean cuilPropuesto,
			LocalDate fechaNacimiento) {
		@Override
		public String toString() {
			return "IdentidadPropuesta[***]";
		}
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	@Schema(name = "SolicitudCorreccionDetalle")
	public record Detalle(UUID id, Tipo tipo, Estado estado, String version, OffsetDateTime creadaEn,
			OffsetDateTime actualizadaEn, String motivoCodigo, String motivoDetalle, UUID deportistaId, Deportista deportista,
			IdentidadPropuesta identidad, Contacto contacto) {
		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}
}
