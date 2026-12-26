package com.banfieldpatin.backend.lbf;

import java.util.List;

/**
 * Resultado de revisar un archivo antes de guardarlo. Con un solo rechazo no se admite; los avisos son lo que el sistema no puede decidir
 * y ADMIN tiene que mirar. Los mensajes nombran hojas, celdas y cantidades, nunca lo que contienen.
 *
 * @param mapa nulo si no se pudo ubicar cada dato
 */
record RevisionPlantilla(MapaPlantilla mapa, List<Hallazgo> rechazos, List<Hallazgo> avisos) {

	enum Motivo {
		/** Dañado, demasiado grande o de otro tipo. */
		ARCHIVO,
		/** Macros, vínculos, objetos y todo lo que no está en la lista cerrada de contenidos. */
		CONTENIDO_NO_ADMITIDO,
		DATOS_PERSONALES,
		CONTENIDO_OCULTO,
		/** El sistema no sabría completarla sin equivocarse. */
		ESTRUCTURA
	}

	record Hallazgo(Motivo motivo, String mensaje) {
	}

	boolean admitida() {
		return rechazos.isEmpty();
	}
}
