package com.banfieldpatin.backend.empadronamiento.checklist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CorreoFederativoPropiedadesTest {

	@Test
	void vacioEsNoConfiguradoYUnValorInvalidoImpideArrancar() {
		assertThat(new CorreoFederativoPropiedades(null).configurado()).isFalse();
		assertThat(new CorreoFederativoPropiedades("  ").configurado()).isFalse();
		assertThat(new CorreoFederativoPropiedades(" club@example.invalid ").correoInstitucional()).isEqualTo("club@example.invalid");
		for (String invalido : new String[] {"sin-arroba", "a@b", "a b@c.d", "a@@b.c", "x".repeat(250) + "@b.co"}) {
			assertThatThrownBy(() -> new CorreoFederativoPropiedades(invalido)).isInstanceOf(IllegalStateException.class)
					.hasMessageNotContaining(invalido);
		}
	}

	@Test
	void laRepresentacionDeTextoNuncaIncluyeElCorreo() {
		assertThat(new CorreoFederativoPropiedades("club@example.invalid").toString()).doesNotContain("club@example.invalid")
				.contains("configurado=true");
	}
}
