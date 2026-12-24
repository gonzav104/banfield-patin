package com.banfieldpatin.backend.lbf;

/** El libro no se puede completar con seguridad. El mensaje nombra partes y celdas, nunca su contenido. */
class PlantillaNoCompatibleException extends RuntimeException {

	PlantillaNoCompatibleException(String mensaje) {
		super(mensaje);
	}

	PlantillaNoCompatibleException(String mensaje, Throwable causa) {
		super(mensaje, causa);
	}
}
