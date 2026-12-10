package com.banfieldpatin.backend.empadronamiento.checklist;

import java.util.List;

/**
 * Un requisito federativo evaluado. {@code detalle} da códigos estables sin datos personales (por ejemplo, los campos que faltan
 * o {@code COMPROBANTE_INVALIDO}).
 */
public record RequisitoFederativo(CodigoRequisitoFederativo codigo, EstadoRequisitoFederativo estado, List<String> detalle) {

	public RequisitoFederativo {
		detalle = List.copyOf(detalle);
	}

	boolean incumplido() {
		return estado != EstadoRequisitoFederativo.CUMPLIDO && estado != EstadoRequisitoFederativo.NO_APLICA;
	}
}
