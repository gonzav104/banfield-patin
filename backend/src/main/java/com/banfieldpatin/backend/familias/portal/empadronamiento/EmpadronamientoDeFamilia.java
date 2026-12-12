package com.banfieldpatin.backend.familias.portal.empadronamiento;

import java.time.LocalDate;
import java.util.List;

/**
 * El empadronamiento de un deportista propio en una temporada, SOLO LECTURA, para su FAMILIA: lista CERRADA de campos.
 * {@code habilitado} es la bandera del módulo: apagada, no hay más datos (ni siquiera el año) y la pantalla no muestra la
 * sección. NO incluye las observaciones ni el historial de ADMIN, ids internos, comprobantes ni información económica
 * general del club.
 */
public record EmpadronamientoDeFamilia(boolean habilitado, Short anio, EstadoTramiteDeFamilia estado,
		LocalDate fechaPresentacion, LocalDate fechaConfirmacion, List<RequisitoDeFamilia> requisitos,
		List<LicenciaDeFamilia> licencias) {

	public EmpadronamientoDeFamilia {
		requisitos = List.copyOf(requisitos);
		licencias = List.copyOf(licencias);
	}

	static EmpadronamientoDeFamilia deshabilitado() {
		return new EmpadronamientoDeFamilia(false, null, null, null, null, List.of(), List.of());
	}
}
