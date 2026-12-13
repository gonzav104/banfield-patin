package com.banfieldpatin.backend.empadronamiento.presentacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** U22-8 T8-4: un reemplazo por una copia de prueba vale solo para su trámite y siempre queda señalado. */
class FormulariosFederativosPropiedadesTest {

	private static final String COPIA = "1FAIpQLSeCOPIA_de_prueba_0000000000";

	@Test
	void elReemplazoValeSoloParaSuTramite() {
		var propiedades = new FormulariosFederativosPropiedades(" " + COPIA + " ", null);

		assertThat(propiedades.reemplazado(TramiteFederativo.EMPADRONAMIENTO)).isTrue();
		assertThat(propiedades.id(TramiteFederativo.EMPADRONAMIENTO, "oficial")).isEqualTo(COPIA);
		assertThat(propiedades.reemplazado(TramiteFederativo.APTO)).isFalse();
		assertThat(propiedades.id(TramiteFederativo.APTO, "oficial")).isEqualTo("oficial");
		assertThat(FormulariosFederativosPropiedades.enlace(COPIA))
				.isEqualTo("https://docs.google.com/forms/d/e/" + COPIA + "/viewform");
	}

	@Test
	void unIdentificadorMalFormadoImpideArrancar() {
		assertThatThrownBy(() -> new FormulariosFederativosPropiedades("https://forms.gle/x", ""))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new FormulariosFederativosPropiedades("", "corto"))
				.isInstanceOf(IllegalStateException.class);
	}
}
