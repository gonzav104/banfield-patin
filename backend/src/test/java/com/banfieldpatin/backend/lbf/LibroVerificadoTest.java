package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/** El libro que se entrega se abre, se recalcula y conserva la plantilla; un archivo que no lo es se detecta. */
class LibroVerificadoTest {

	@ParameterizedTest
	@CsvSource({ "APM,1", "APM,4", "APM,5", "APM,30", "NACIONAL,1", "NACIONAL,8", "NACIONAL,9", "NACIONAL,30" })
	void elLibroGeneradoEsValidoYFielALaPlantilla(TipoCompetencia tipo, int deportistas) throws Exception {
		LibroVerificado.comprobar(ListaExcel.escribir(ListasDePrueba.lista(tipo, deportistas), ListasDePrueba.EMISION), tipo,
				deportistas);
	}

	@ParameterizedTest
	@CsvSource({ "APM", "NACIONAL" })
	void losCaracteresEspecialesNoRompenElLibro(TipoCompetencia tipo) throws Exception {
		var base = ListasDePrueba.lista(tipo, 1);
		var p = base.participantes().getFirst();
		var raro = new ParticipanteLista(p.convocatoriaId(), "O'Higgins & <Ñandú>", "«Zoë» \"José\" 𝒜\u0001 _x0041_", p.dni(),
				p.fechaNacimiento(), p.rama(), p.divisional(), "007", p.categoriaCalculada(), null, p.categoria(), "0", List.of());
		LibroVerificado.comprobar(ListaExcel.escribir(new VistaPreviaLista(base.competenciaId(), base.formato(), 2026,
				"Club & Cía. <San Pedro>", "Copa «Ñ» & Co.", base.fechaEvento(), base.organizador(), null, base.responsables(),
				List.of(raro), List.of(), true, "r"), ListasDePrueba.EMISION), tipo, 1);
	}

	@Test
	void unArchivoQueNoEsUnLibroNoPasa() throws Exception {
		byte[] sano = ListaExcel.escribir(ListasDePrueba.lista(TipoCompetencia.APM, 1), ListasDePrueba.EMISION);
		byte[] textoPlano = "Archivo de demostración".getBytes(StandardCharsets.UTF_8);
		byte[] truncado = Arrays.copyOf(sano, sano.length / 2);
		byte[] comoTexto = new String(sano, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8);
		for (byte[] roto : List.of(textoPlano, truncado, comoTexto)) {
			assertThatThrownBy(() -> LibroVerificado.comprobar(roto, TipoCompetencia.APM, 1)).isInstanceOf(Throwable.class);
		}
		// Un libro sano del otro formato tampoco es el pedido.
		assertThatThrownBy(() -> LibroVerificado.comprobar(sano, TipoCompetencia.NACIONAL, 1)).isInstanceOf(AssertionError.class);
	}
}
