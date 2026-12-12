package com.banfieldpatin.backend.empadronamiento.presentacion;

/** Trámite que se presenta en un formulario federativo (U22-8). */
public enum TramiteFederativo {
	EMPADRONAMIENTO("empadronamiento"), APTO("apto");

	private final String perfil;

	TramiteFederativo(String perfil) {
		this.perfil = perfil;
	}

	/** Nombre del perfil y de los archivos que se descargan; sin datos personales. */
	public String perfil() {
		return perfil;
	}
}
