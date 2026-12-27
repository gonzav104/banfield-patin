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
		/** Es la plantilla del otro tipo de lista: alcanza con elegirlo. */
		OTRO_TIPO,
		DATOS_PERSONALES,
		CONTENIDO_OCULTO,
		/** El sistema no sabría completarla sin equivocarse. */
		ESTRUCTURA
	}

	/**
	 * @param mensaje de un rechazo, con el lugar incluido; de un aviso, solo la explicación
	 * @param detalle en un aviso, hoja y celdas donde mirar; nulo si no hay un lugar que nombrar
	 */
	record Hallazgo(Motivo motivo, String mensaje, String detalle) {

		Hallazgo(Motivo motivo, String mensaje) {
			this(motivo, mensaje, null);
		}
	}

	boolean admitida() {
		return rechazos.isEmpty();
	}
}
