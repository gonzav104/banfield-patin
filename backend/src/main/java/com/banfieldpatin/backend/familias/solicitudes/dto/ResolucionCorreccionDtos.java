package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Motivo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resumen;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/** ADMIN review of family corrections (U21-BIS C5-3 and C5-4). Personal data is never printed. */
public final class ResolucionCorreccionDtos {

	private ResolucionCorreccionDtos() { }

	public enum AccionC5 { APROBAR, OBSERVAR, RECHAZAR }

	/** Published contract only: the shared adapter of the route reads the body. */
	@Schema(name = "SolicitudAdminResolucionCorreccion", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record ResolucionC5(@NotNull AccionC5 accion,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$") @NotNull Long versionEsperada,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$", description = "Solo y siempre al aprobar.")
			Long versionDeportistaEsperada,
			@Schema(description = "Debe ser true al aprobar o rechazar; no se admite al observar.") Boolean confirmado,
			Motivo motivoCodigo, String motivoDetalle) { }

	/** Published contract only, for the correction of an adult. */
	@Schema(name = "SolicitudAdminResolucionCorreccionAdulto", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record ResolucionAdulto(@NotNull AccionC5 accion,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$") @NotNull Long versionEsperada,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$", description = "Solo y siempre al aprobar.")
			Long versionTutorEsperada,
			@Schema(description = "Debe ser true al aprobar o rechazar; no se admite al observar.") Boolean confirmado,
			Motivo motivoCodigo, String motivoDetalle) { }

	/** Revision of the corrected record. Presence matters: other request types reject the property, even as null. */
	public record VersionPresente(Long valor) {
		public static class Decodificador extends ValueDeserializer<VersionPresente> {
			@Override
			public VersionPresente deserialize(JsonParser parser, DeserializationContext contexto) {
				return new VersionPresente(new VersionFamiliaDecimal().deserialize(parser, contexto));
			}

			@Override
			public VersionPresente getNullValue(DeserializationContext contexto) {
				return new VersionPresente(null);
			}

			@Override
			public VersionPresente getAbsentValue(DeserializationContext contexto) {
				return null;
			}
		}
	}

	/** Only a JSON boolean confirms; presence matters as in {@link VersionPresente}. */
	public record Confirmacion(Boolean valor) {
		public static class Decodificador extends ValueDeserializer<Confirmacion> {
			@Override
			public Confirmacion deserialize(JsonParser parser, DeserializationContext contexto) {
				if (parser.currentToken() == JsonToken.VALUE_TRUE || parser.currentToken() == JsonToken.VALUE_FALSE) {
					return new Confirmacion(parser.currentToken() == JsonToken.VALUE_TRUE);
				}
				return (Confirmacion) contexto.handleUnexpectedToken(Confirmacion.class, parser);
			}

			@Override
			public Confirmacion getNullValue(DeserializationContext contexto) {
				return new Confirmacion(null);
			}

			@Override
			public Confirmacion getAbsentValue(DeserializationContext contexto) {
				return null;
			}
		}
	}

	@Schema(name = "SolicitudAdminIdentidad")
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record IdentidadComparada(String nombre, String apellido, String dni, String cuil, LocalDate fechaNacimiento) {
		@Override
		public String toString() {
			return "IdentidadComparada[***]";
		}
	}

	/** Only the proposed fields appear in {@code propuesta}. */
	@Schema(name = "SolicitudAdminComparacionIdentidad")
	public record ComparacionIdentidad(IdentidadComparada propuesta, IdentidadComparada actual) { }

	/** {@code propuesto} replaces the six fields: a null one proposes no data. */
	@Schema(name = "SolicitudAdminComparacionContacto")
	public record ComparacionContacto(SolicitudCorreccionDtos.Contacto propuesto, SolicitudCorreccionDtos.Contacto actual) { }

	/** Another athlete of the school that holds a proposed DNI or CUIL. ADMIN only. */
	@Schema(name = "SolicitudAdminCoincidenciaCorreccion")
	public record Coincidencia(@Schema(allowableValues = {"dni", "cuil"}) String campo, UUID deportistaId, String nombre,
			String apellido, boolean activo) {
		@Override
		public String toString() {
			return "Coincidencia[***]";
		}
	}

	@Schema(name = "SolicitudAdminDetalleCorreccion")
	public record Detalle(Resumen solicitud, UUID solicitanteId, UUID deportistaId, String nombreDeportista,
			String apellidoDeportista, boolean deportistaActivo,
			String versionDeportista, boolean vinculoActivo, String motivoCodigo, String motivoDetalle,
			@JsonInclude(JsonInclude.Include.NON_NULL) ComparacionIdentidad identidad,
			@JsonInclude(JsonInclude.Include.NON_NULL) ComparacionContacto contacto, List<Coincidencia> coincidencias) {
		public Detalle conCoincidencias(List<Coincidencia> nuevas) {
			return new Detalle(solicitud, solicitanteId, deportistaId, nombreDeportista, apellidoDeportista, deportistaActivo, versionDeportista, vinculoActivo,
					motivoCodigo, motivoDetalle, identidad, contacto, List.copyOf(nuevas));
		}

		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}

	/** Athlete data appears only after approving; {@code camposAplicados} holds names, never values. */
	@Schema(name = "SolicitudAdminResultadoCorreccion")
	public record Resultado(UUID id, Estado estado, String version,
			@JsonInclude(JsonInclude.Include.NON_NULL) UUID deportistaId,
			@JsonInclude(JsonInclude.Include.NON_NULL) String versionDeportista,
			@JsonInclude(JsonInclude.Include.NON_NULL) List<String> camposAplicados, int documentosEnRevision) { }

	@Schema(name = "SolicitudAdminIdentidadAdulto")
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record IdentidadAdulto(String nombre, String apellido, String dni) {
		@Override
		public String toString() {
			return "IdentidadAdulto[***]";
		}
	}

	/** Only the proposed fields appear in {@code propuesta}. */
	@Schema(name = "SolicitudAdminComparacionIdentidadAdulto")
	public record ComparacionAdulto(IdentidadAdulto propuesta, IdentidadAdulto actual) { }

	public enum Alcance { FAMILIA, OTRA_FAMILIA }

	/** Another active adult that may be the same person. Only a {@code FAMILIA} match blocks the approval. ADMIN only. */
	@Schema(name = "SolicitudAdminCoincidenciaAdulto")
	public record CoincidenciaAdulto(Alcance alcance, UUID tutorId, UUID familiaId, String familiaNombre, String nombre,
			String apellido) {
		@Override
		public String toString() {
			return "CoincidenciaAdulto[***]";
		}
	}

	/** {@code solicitanteHabilitado}: the adult has no account or it is the requester's. */
	@Schema(name = "SolicitudAdminDetalleCorreccionAdulto")
	public record DetalleAdulto(Resumen solicitud, UUID solicitanteId, UUID tutorId, String nombreAdulto,
			String apellidoAdulto, String versionTutor, boolean adultoActivo,
			@Schema(allowableValues = {"DECLARADO", "VERIFICADO", "OBSERVADO"}) String verificacion, boolean familiaActiva,
			boolean solicitanteHabilitado, String motivoCodigo, String motivoDetalle, ComparacionAdulto identidad,
			List<CoincidenciaAdulto> coincidencias) {
		public DetalleAdulto conCoincidencias(List<CoincidenciaAdulto> nuevas) {
			return new DetalleAdulto(solicitud, solicitanteId, tutorId, nombreAdulto, apellidoAdulto, versionTutor, adultoActivo,
					verificacion, familiaActiva, solicitanteHabilitado, motivoCodigo, motivoDetalle, identidad,
					List.copyOf(nuevas));
		}

		@Override
		public String toString() {
			return "DetalleAdulto[***]";
		}
	}

	/** Adult data appears only after approving; {@code camposAplicados} holds names, never values. */
	@Schema(name = "SolicitudAdminResultadoCorreccionAdulto")
	public record ResultadoAdulto(UUID id, Estado estado, String version,
			@JsonInclude(JsonInclude.Include.NON_NULL) UUID tutorId,
			@JsonInclude(JsonInclude.Include.NON_NULL) String versionTutor,
			@JsonInclude(JsonInclude.Include.NON_NULL) List<String> camposAplicados, int documentosEnRevision) { }
}
