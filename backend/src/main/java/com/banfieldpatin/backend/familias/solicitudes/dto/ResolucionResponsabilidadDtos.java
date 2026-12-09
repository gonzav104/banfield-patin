package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.util.UUID;

import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Motivo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resolucion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resumen;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class ResolucionResponsabilidadDtos {
	private ResolucionResponsabilidadDtos() { }

	public enum Accion { CREAR_Y_VINCULAR, VINCULAR_EXISTENTE, CONFIRMAR, APROBAR, OBSERVAR, RECHAZAR }

	public enum AccionC4 { CONFIRMAR, OBSERVAR, RECHAZAR }

	@Schema(name = "SolicitudAdminResolucionC4", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
	public record ResolucionC4(@NotNull AccionC4 accion,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$") @NotNull Long versionEsperada,
			Motivo motivoCodigo,
			@Schema(description = "Solo al observar: de 1 a 500 caracteres después de recortar los espacios externos.")
			String motivoDetalle) { }

	/** Adaptador HTTP del sobre compartido. El servicio C3 conserva su DTO de entrada y de salida. */
	public record Entrada(@NotNull Accion accion,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$")
			@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada,
			@JsonProperty("deportistaId") @JsonDeserialize(using = ReferenciaDeportista.Decodificador.class)
			ReferenciaDeportista referenciaDeportista, Motivo motivoCodigo,
			@Size(max = 500) @Pattern(regexp = "[^\\x00]*") String motivoDetalle,
			@JsonDeserialize(using = ResolucionCorreccionDtos.VersionPresente.Decodificador.class)
			ResolucionCorreccionDtos.VersionPresente versionDeportistaEsperada,
			@JsonDeserialize(using = ResolucionCorreccionDtos.Confirmacion.Decodificador.class)
			ResolucionCorreccionDtos.Confirmacion confirmado,
			@JsonDeserialize(using = ResolucionCorreccionDtos.VersionPresente.Decodificador.class)
			ResolucionCorreccionDtos.VersionPresente versionTutorEsperada) {
		public Entrada(Accion accion, Long versionEsperada, ReferenciaDeportista referenciaDeportista, Motivo motivoCodigo,
				String motivoDetalle) {
			this(accion, versionEsperada, referenciaDeportista, motivoCodigo, motivoDetalle, null, null, null);
		}

		/** Propiedades y acción que solo admiten las correcciones (C5-3 y C5-4). */
		@JsonIgnore
		@Schema(hidden = true)
		public boolean isPropiaDeCorreccion() {
			return accion == Accion.APROBAR || versionDeportistaEsperada != null || versionTutorEsperada != null
					|| confirmado != null;
		}

		@AssertTrue(message = "Los datos no corresponden a la acción de resolución.")
		@JsonIgnore
		@Schema(hidden = true)
		public boolean isAccionCoherente() {
			return accion == null || (accion == Accion.CONFIRMAR || accion == Accion.APROBAR
					? deportistaId() == null && motivoCodigo == null && motivoDetalle == null
					: comoC3().isAccionCoherente());
		}

		public Entrada conMotivoDetalleRecortado() {
			return motivoDetalle == null ? this
					: new Entrada(accion, versionEsperada, referenciaDeportista, motivoCodigo, motivoDetalle.strip(),
							versionDeportistaEsperada, confirmado, versionTutorEsperada);
		}

		public Resolucion comoC3() {
			return new Resolucion(SolicitudAdminDtos.Accion.valueOf(accion.name()), versionEsperada,
					deportistaId(), motivoCodigo, motivoDetalle);
		}

		private UUID deportistaId() {
			return referenciaDeportista == null ? null : referenciaDeportista.id();
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Entrada[***]";
		}
	}

	/** Distingue un campo ausente de un null explícito sin cambiar la interpretación de C3. */
	public record ReferenciaDeportista(UUID id) {
		public static class Decodificador extends ValueDeserializer<ReferenciaDeportista> {
			@Override
			public ReferenciaDeportista deserialize(JsonParser parser, DeserializationContext contexto) {
				return new ReferenciaDeportista(contexto.readValue(parser, UUID.class));
			}

			@Override
			public ReferenciaDeportista getNullValue(DeserializationContext contexto) {
				return new ReferenciaDeportista(null);
			}

			@Override
			public ReferenciaDeportista getAbsentValue(DeserializationContext contexto) {
				return null;
			}
		}
	}

	@Schema(name = "SolicitudAdminDetalleC4")
	public record Detalle(Resumen solicitud, UUID solicitanteId, UUID tutorId, UUID deportistaId,
			TipoVinculoTutor tipoDeclarado, boolean elegible, String motivoCodigo, String motivoDetalle,
			UUID resultadoVigenciaId, @JsonInclude(JsonInclude.Include.NON_NULL) ReferenciasResponsabilidad referencias) {
		public Detalle conReferencias(ReferenciasResponsabilidad nuevas) {
			return new Detalle(solicitud, solicitanteId, tutorId, deportistaId, tipoDeclarado, elegible, motivoCodigo,
					motivoDetalle, resultadoVigenciaId, nuevas);
		}

		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}

	@Schema(name = "SolicitudAdminResultadoC4")
	public record Resultado(UUID id, Estado estado, String version, UUID resultadoVigenciaId) { }
}
