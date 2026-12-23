package com.banfieldpatin.backend.competencias;

/**
 * En qué está una competencia para una familia. Cada competencia visible cae en una sola, mirando a todos sus deportistas
 * convocados: alcanza con que falte una respuesta posible para que siga pendiente.
 */
public enum SituacionFamilia {
	/** Falta al menos una respuesta que la familia todavía puede dar. */
	PENDIENTES("v.fecha_limite_confirmacion, v.fecha, lower(v.nombre), v.id"),
	/** No falta ninguna y todavía puede cambiarlas. */
	RESPONDIDAS("v.fecha, lower(v.nombre), v.id"),
	/** Ya no admite respuestas y no se corrió: plazo vencido, cerrada, cancelada o sin convocados vigentes. */
	CERRADAS("v.fecha, lower(v.nombre), v.id"),
	/** Finalizada o con la fecha pasada. */
	HISTORIAL(SituacionFamilia.MAS_RECIENTE);

	static final String MAS_RECIENTE = "v.fecha DESC, lower(v.nombre), v.id";

	private final String orden;

	SituacionFamilia(String orden) {
		this.orden = orden;
	}

	/** Texto fijo, nunca del pedido. Sin situación, el orden de siempre. */
	static String orden(SituacionFamilia situacion) {
		return situacion == null ? MAS_RECIENTE : situacion.orden;
	}
}
