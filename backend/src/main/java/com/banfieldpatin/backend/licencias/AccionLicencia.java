package com.banfieldpatin.backend.licencias;

import static com.banfieldpatin.backend.licencias.EstadoLicencia.APROBADA;
import static com.banfieldpatin.backend.licencias.EstadoLicencia.OBSERVADA;
import static com.banfieldpatin.backend.licencias.EstadoLicencia.PENDIENTE;
import static com.banfieldpatin.backend.licencias.EstadoLicencia.SOLICITADA;

/**
 * Transiciones de estado que ADMIN registra sobre una licencia (diseño U22 §3.2). Cada acción tiene un único origen y
 * destino; V32 repite la tabla en la base. {@link #OBSERVAR} exige observación. Una licencia reemplazada no admite ninguna.
 */
public enum AccionLicencia {
	SOLICITAR(PENDIENTE, SOLICITADA),
	APROBAR(SOLICITADA, APROBADA),
	OBSERVAR(SOLICITADA, OBSERVADA),
	REENVIAR_SOLICITUD(OBSERVADA, SOLICITADA);

	private final EstadoLicencia origen;
	private final EstadoLicencia destino;

	AccionLicencia(EstadoLicencia origen, EstadoLicencia destino) {
		this.origen = origen;
		this.destino = destino;
	}

	public EstadoLicencia origen() {
		return origen;
	}

	public EstadoLicencia destino() {
		return destino;
	}

	public boolean exigeObservacion() {
		return destino == OBSERVADA;
	}

	public boolean aplicaA(EstadoLicencia actual) {
		return origen == actual;
	}
}
