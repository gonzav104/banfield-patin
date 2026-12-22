package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class SolicitudAdminDtos {

	private SolicitudAdminDtos() { }

	public enum Tipo {
		ALTA_DEPORTISTA, RESPONSABILIDAD, CORRECCION_IDENTIDAD, CORRECCION_CONTACTO, CORRECCION_IDENTIDAD_ADULTO;

		public boolean esCorreccion() {
			return this == CORRECCION_IDENTIDAD || this == CORRECCION_CONTACTO || this == CORRECCION_IDENTIDAD_ADULTO;
		}
	}

	/** What the inbox can be asked for: one persisted {@link Tipo}, or all the enabled ones at once. Never stored. */
	public enum FiltroTipo {
		ALTA_DEPORTISTA, RESPONSABILIDAD, CORRECCION_IDENTIDAD, CORRECCION_CONTACTO, CORRECCION_IDENTIDAD_ADULTO, TODAS;

		/** The single type asked for; not meaningful for {@link #TODAS}. */
		public Tipo tipo() {
			return Tipo.valueOf(name());
		}
	}

	public enum Accion { CREAR_Y_VINCULAR, VINCULAR_EXISTENTE, OBSERVAR, RECHAZAR }

	public enum Motivo { DATOS_INCOMPLETOS, NO_PUDIMOS_VERIFICAR, CONTACTE_AL_CLUB }

	@Schema(name = "SolicitudAdminResolucion")
	public record Resolucion(@NotNull Accion accion,
			@Schema(type = "string", pattern = "^[0-9]{1,19}$")
			@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada,
			UUID deportistaId, Motivo motivoCodigo, @Size(max = 500) String motivoDetalle) {
		@AssertTrue(message = "Los datos no corresponden a la acción de resolución.")
		@com.fasterxml.jackson.annotation.JsonIgnore
		@Schema(hidden = true)
		public boolean isAccionCoherente() {
			if (accion == null) {
				return true; // Se valida por separado.
			}
			return switch (accion) {
				case CREAR_Y_VINCULAR -> deportistaId == null && motivoCodigo == null && motivoDetalle == null;
				case VINCULAR_EXISTENTE -> deportistaId != null && motivoCodigo == null && motivoDetalle == null;
				case OBSERVAR -> deportistaId == null && motivoCodigo != null && motivoDetalle != null && !motivoDetalle.isBlank();
				case RECHAZAR -> deportistaId == null && motivoCodigo != null && motivoDetalle == null;
			};
		}

		@JsonAnySetter
		void rechazarPropiedadDesconocida(String nombre, Object valor) {
			throw new IllegalArgumentException("Propiedad no admitida");
		}

		@Override
		public String toString() {
			return "Resolucion[***]";
		}
	}

	public record Resultado(UUID id, Estado estado, String version, UUID deportistaId, UUID vinculoId) { }

	public record Resumen(UUID id, UUID familiaId, String familiaNombre, Tipo tipo, Estado estado,
			String version, OffsetDateTime creadaEn, OffsetDateTime actualizadaEn) {
		@Override
		public String toString() {
			return "Resumen[***]";
		}
	}

	public record Bandeja(List<Resumen> contenido, int pagina, int tamanio, long totalElementos, long pendientes) {
		public Bandeja {
			contenido = List.copyOf(contenido);
		}
	}

	public record SolicitudAfin(UUID id, UUID familiaId, Estado estado) { }

	public record Coincidencia(UUID deportistaId, boolean activo, DeportistaSolicitud datos,
			String estadoVinculoPropio, List<UUID> otrasFamiliasVinculadas) {
		@Override
		public String toString() {
			return "Coincidencia[***]";
		}
	}

	public record Detalle(Resumen solicitud, UUID solicitanteId, DeportistaSolicitud datosDeclarados,
			String relacionDeclarada, String motivoCodigo, UUID resultadoDeportistaId, UUID resultadoVinculoId,
			Coincidencia coincidencia, List<SolicitudAfin> otrasSolicitudesAbiertas) {
		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}
}
