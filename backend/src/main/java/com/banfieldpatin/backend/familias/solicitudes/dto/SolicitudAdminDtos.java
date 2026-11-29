package com.banfieldpatin.backend.familias.solicitudes.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;

public final class SolicitudAdminDtos {

	private SolicitudAdminDtos() { }

	public enum Tipo { ALTA_DEPORTISTA }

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
			String relacionDeclarada, String motivoCodigo, UUID resultadoDeportistaId,
			Coincidencia coincidencia, List<SolicitudAfin> otrasSolicitudesAbiertas) {
		@Override
		public String toString() {
			return "Detalle[***]";
		}
	}
}
