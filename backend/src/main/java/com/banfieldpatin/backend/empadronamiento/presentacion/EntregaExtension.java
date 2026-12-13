package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.util.List;
import java.util.UUID;

/**
 * Lo que la extensión necesita para completar un formulario (U22-8 T8-4): su contrato por páginas y los valores ya
 * revisados. Contiene datos personales: solo con un envío habilitado, sin caché y auditado. No se persiste.
 */
public record EntregaExtension(UUID envioId, String huella, TramiteFederativo tramite, String deportista,
		Formulario formulario, List<Pagina> paginas) {

	/** {@code titulo} es el nombre del formulario; una copia de prueba lo lleva dentro del suyo y se marca como tal. */
	public record Formulario(String id, String titulo, String enlace, boolean copiaDePrueba) {
	}

	public record Pagina(String titulo, List<Pregunta> preguntas) {
	}

	/** {@code documentoId} solo en las preguntas de archivo con documento aprobado. */
	public record Pregunta(String titulo, String tipo, String valor, boolean obligatoria, UUID documentoId) {
	}

	@Override
	public String toString() {
		return "EntregaExtension[" + tramite + ", privado]";
	}
}
