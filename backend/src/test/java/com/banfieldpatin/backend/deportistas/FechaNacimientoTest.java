package com.banfieldpatin.backend.deportistas;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.deportistas.dto.DeportistaActualizacion;
import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.IdentidadSolicitada;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

/** El alta, la edición y el pedido de corrección de la familia admiten las mismas fechas de nacimiento. */
class FechaNacimientoTest {

	private static final Validator VALIDADOR = Validation.buildDefaultValidatorFactory().getValidator();

	@ParameterizedTest
	@CsvSource({ ",true", "2013-05-01,true", "1900-01-01,true", "1899-12-31,false", "0213-05-01,false", "2999-01-01,false" })
	void admiteDesde1900YAntesDeHoy(LocalDate fecha, boolean valida) {
		for (Object pedido : new Object[] {
				new DeportistaSolicitud("40000001", "Ana", "Prueba", null, fecha, null, null, null, null, null, null, null, null),
				new DeportistaActualizacion("40000001", "Ana", "Prueba", null, fecha, null, null, null, null, null, null, null, null, 0L),
				new IdentidadSolicitada("Ana", null, null, null, fecha) }) {
			assertThat(VALIDADOR.validateProperty(pedido, "fechaNacimiento").isEmpty()).as("%s", pedido.getClass().getSimpleName()).isEqualTo(valida);
		}
	}
}
