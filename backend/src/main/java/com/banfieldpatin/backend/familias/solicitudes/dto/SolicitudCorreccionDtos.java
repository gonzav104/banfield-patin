package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.Cuil;
import com.banfieldpatin.backend.deportistas.Dni;
import com.banfieldpatin.backend.deportistas.FechaNacimiento;
import com.banfieldpatin.backend.deportistas.dto.DatosDeportista;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.portal.contacto.ContactoActualizacion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Family requests to correct an athlete (U21-BIS C5-2) or the identity of a verified adult (C5-4). Closed bodies; proposed
 * values are validated and normalized like the person's own data and never compared with anything stored. Personal data is
 * never printed.
 */
public final class SolicitudCorreccionDtos {

	private SolicitudCorreccionDtos() { }

	public enum Tipo { CORRECCION_IDENTIDAD, CORRECCION_CONTACTO, CORRECCION_IDENTIDAD_ADULTO }

	/** Only the fields to correct: a blank or omitted one is not proposed. An adult only has name, surname and DNI. */
	@Schema(name = "SolicitudCorreccionIdentidad", additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
			description = "cuil y fechaNacimiento solo corresponden a deportistas")
	public record IdentidadSolicitada(
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String nombre,
			@Size(max = 100) @Pattern(regexp = ContactoActualizacion.SIN_CONTROL) String apellido,
			@Size(max = 20) @Dni String dni,
			@Size(max = 20) @Cuil String cuil,
			@Past @FechaNacimiento LocalDate fechaNacimiento) {
		public IdentidadSolicitada {
			nombre = DatosDeportista.opcional(nombre);
			apellido = DatosDeportista.opcional(apellido);
			dni = DatosDeportista.opcional(dni);
			cuil = DatosDeportista.opcional(cuil);
		}

		/** Whether it only proposes data that an adult has. */
		@JsonIgnore
		@Schema(hidden = true)
		public boolean isDeAdulto() {
			return cuil == null && fechaNacimiento == null;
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
	@ConDestino
	public record Alta(UUID deportistaId, UUID tutorId, @NotNull Tipo tipo, @Valid IdentidadSolicitada identidad,
			@Valid Contacto contacto) {
		@JsonIgnore
		@Schema(hidden = true)
		@AssertTrue(message = "Enviá solo los datos que corresponden al tipo de corrección")
		public boolean isDatosDelTipo() {
			if (tipo == null) {
				return true;
			}
			return switch (tipo) {
				case CORRECCION_IDENTIDAD -> tutorId == null && identidad != null && contacto == null;
				case CORRECCION_CONTACTO -> tutorId == null && contacto != null && identidad == null;
				case CORRECCION_IDENTIDAD_ADULTO -> deportistaId == null && contacto == null && identidad != null
						&& identidad.isDeAdulto();
			};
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

	/** The target the type needs, reported on its own field: the adult's id or the athlete's. */
	@Documented
	@Constraint(validatedBy = DestinoValidador.class)
	@Target(ElementType.TYPE)
	@Retention(RetentionPolicy.RUNTIME)
	@interface ConDestino {
		String message() default "{jakarta.validation.constraints.NotNull.message}";

		Class<?>[] groups() default {};

		Class<? extends Payload>[] payload() default {};
	}

	public static final class DestinoValidador implements ConstraintValidator<ConDestino, Alta> {
		@Override
		public boolean isValid(Alta alta, ConstraintValidatorContext contexto) {
			boolean adulto = alta.tipo() == Tipo.CORRECCION_IDENTIDAD_ADULTO;
			if ((adulto ? alta.tutorId() : alta.deportistaId()) != null) {
				return true;
			}
			contexto.disableDefaultConstraintViolation();
			contexto.buildConstraintViolationWithTemplate(contexto.getDefaultConstraintMessageTemplate())
					.addPropertyNode(adulto ? "tutorId" : "deportistaId").addConstraintViolation();
			return false;
		}
	}

	/** Replaces what an open request proposes; the person and the type never change. */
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

	/** Name on the adult's record, only while this account may still ask to correct that adult. */
	@Schema(name = "SolicitudCorreccionAdulto")
	public record Adulto(String nombre, String apellido) {
		@Override
		public String toString() {
			return "Adulto[***]";
		}
	}

	@Schema(name = "SolicitudCorreccionResumen")
	public record Resumen(UUID id, Tipo tipo, Estado estado, String version, OffsetDateTime creadaEn,
			OffsetDateTime actualizadaEn, @JsonInclude(JsonInclude.Include.NON_NULL) Deportista deportista,
			@JsonInclude(JsonInclude.Include.NON_NULL) Adulto adulto) { }

	/** The own proposal: the DNI masked and the CUIL never returned, only whether it was proposed (athletes only). */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	@Schema(name = "SolicitudCorreccionIdentidadPropuesta")
	public record IdentidadPropuesta(String nombre, String apellido, String dniEnmascarado, Boolean cuilPropuesto,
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
			UUID tutorId, Adulto adulto, IdentidadPropuesta identidad, Contacto contacto) {
		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}
}
