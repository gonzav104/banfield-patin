package com.banfieldpatin.backend.empadronamiento.apto;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;

/**
 * El trigger de V38 repite la ventana de vigencia del apto (año calendario de la temporada, hasta el 31/12, hora de Buenos
 * Aires) que el servicio toma de {@link ReglaVigenciaApto}. Si una cambia, esta prueba obliga a cambiar la otra con una
 * migración nueva.
 */
class VigenciaAptoAlineadaConV38Test {

	@Test
	void laReglaJavaYElTriggerUsanLaMismaVentanaYZona() throws Exception {
		for (int anio = 2020; anio <= 2040; anio++) {
			var vigencia = ReglaVigenciaApto.paraTemporada(anio);
			assertThat(vigencia.hasta()).as("hasta %s", anio).isEqualTo(LocalDate.of(anio, 12, 31));
			assertThat(ReglaVigenciaApto.vencida(vigencia, LocalDate.of(anio, 12, 31))).isFalse();
			assertThat(ReglaVigenciaApto.vencida(vigencia, LocalDate.of(anio + 1, 1, 1))).isTrue();
		}
		String v38 = Files.readString(Path.of("src/main/resources/db/migration/V38__presentacion_apto_fisico.sql"));
		assertThat(v38).contains("(now() AT TIME ZONE '" + ReglaVigenciaApto.ZONA.getId() + "')::date <= make_date(t.anio, 12, 31)");
	}
}
