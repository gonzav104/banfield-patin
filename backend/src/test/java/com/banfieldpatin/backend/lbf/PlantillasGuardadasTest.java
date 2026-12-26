package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.competencias.TipoCompetencia;

@ExtendWith(OutputCaptureExtension.class)
class PlantillasGuardadasTest {

	/** Sin el registro, nadie sabría qué archivo hay que revisar. */
	@Test
	void unaPlantillaDaniadaDejaRegistroDeCualEs(CapturedOutput salida) {
		var archivos = mock(ArchivosPrivados.class);
		when(archivos.leer(anyString(), any(), anyLong(), anyString(), anyLong(), any())).thenAnswer(i -> {
			throw i.<Supplier<ExcepcionNegocio>>getArgument(5).get();
		});
		var id = UUID.randomUUID();
		var registro = new PlantillasGuardadas.Registro(id, UUID.randomUUID(), TipoCompetencia.NACIONAL, 1, "privado", UUID.randomUUID(), 10, "0", null);
		assertThatThrownBy(() -> PlantillasGuardadas.leer(archivos, registro)).isInstanceOf(ExcepcionNegocio.class);
		assertThat(salida).contains(id.toString()).doesNotContain(registro.objeto().toString());
	}
}
