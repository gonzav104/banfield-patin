package com.banfieldpatin.backend.familias.solicitudes.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Names of the two people of a C4 request, for identification only: never identifiers, documents or contact data, and
 * never a source of authorization. Each read omits the whole object when its caller may no longer see either person.
 */
@Schema(name = "ReferenciasResponsabilidad", requiredProperties = { "adulto", "deportista" })
public record ReferenciasResponsabilidad(NombreReferenciaResponsabilidad adulto,
		NombreReferenciaResponsabilidad deportista) {

	@Override
	public String toString() {
		return "ReferenciasResponsabilidad[***]";
	}

	@Schema(name = "NombreReferenciaResponsabilidad", requiredProperties = { "nombre", "apellido" })
	public record NombreReferenciaResponsabilidad(String nombre, String apellido) {

		@Override
		public String toString() {
			return "NombreReferenciaResponsabilidad[***]";
		}
	}
}
