package com.banfieldpatin.backend.familias.portal.contacto;

import com.banfieldpatin.backend.deportistas.Deportista;

/**
 * Contact and address of an own athlete, with the revision a write must send back. Neither identity nor the federation
 * email is part of it. {@code editable} says whether a direct edit is possible, never why it is not.
 */
public record ContactoDeportista(boolean habilitado, boolean editable, String domicilio, String otrosDatosDomicilio,
		String localidad, String partido, String codigoPostal, String telefonoContacto, String version) {

	static ContactoDeportista de(Deportista d, boolean habilitado, boolean editable) {
		return new ContactoDeportista(habilitado, editable, d.getDomicilio(), d.getOtrosDatosDomicilio(), d.getLocalidad(),
				d.getPartido(), d.getCodigoPostal(), d.getTelefonoContacto(), Long.toString(d.getVersion()));
	}

	/** Personal data is never printed (logs, exceptions). */
	@Override
	public String toString() {
		return "ContactoDeportista[***]";
	}
}
