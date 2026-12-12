package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.util.List;
import java.util.UUID;

/**
 * Lo que ADMIN revisa antes de transmitir un trámite a la federación (U22-8). Contiene datos personales: solo se entrega a
 * ADMIN, sin caché, y su consulta queda auditada. No se persiste.
 *
 * @param huella cambia si cambia un valor, un documento o su versión
 * @param envio el último envío de este trámite, o nulo
 * @param listo si se puede iniciar el envío (con observación cuando hay casos a resolver)
 */
public record PaqueteFederativo(TramiteFederativo tramite, int anio, String formulario, String url, String estadoTramite,
		List<Seccion> secciones, List<String> requisitosIncumplidos, List<String> camposFaltantes, List<String> casos,
		List<Responsable> responsables, List<String> avisos, String huella, boolean listo, EnvioFederativo envio) {

	public record Seccion(String titulo, List<Campo> campos) {
	}

	/** {@code valor} es nulo en los campos de archivo y cuando falta el dato. */
	public record Campo(String codigo, String rotulo, String valor, boolean obligatorio, Archivo archivo) {
	}

	/** Documento vigente y aprobado; se descarga por la ruta auditada de su titular. */
	public record Archivo(UUID documentoId, UUID deportistaId, UUID tutorId, String version) {
	}

	/** Vínculo real y abierto de un menor, tal como está registrado. */
	public record Responsable(UUID tutorId, String tipo, String nombreCompleto, String dni, String verificacion) {
	}

	@Override
	public String toString() {
		return "PaqueteFederativo[" + tramite + " " + anio + ", privado]";
	}
}
