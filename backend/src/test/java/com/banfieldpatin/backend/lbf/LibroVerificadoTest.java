package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/** El libro que se entrega se abre, se recalcula y conserva la plantilla; un archivo que no lo es se detecta. */
class LibroVerificadoTest {

	@ParameterizedTest
	@CsvSource({ "APM,1", "APM,3", "APM,25", "APM,26", "APM,30", "NACIONAL,1", "NACIONAL,3", "NACIONAL,8", "NACIONAL,9", "NACIONAL,12", "NACIONAL,30" })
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

	private static int inicioDelDirectorio(byte[] zip) {
		return ByteBuffer.wrap(zip).order(ByteOrder.LITTLE_ENDIAN).getInt(zip.length - 6);
	}

	/** Daños dentro de un ZIP sano: Excel los rechaza o muestra datos que no son. */
	@ParameterizedTest
	@CsvSource({ "formula", "orden", "texto" })
	void unLibroAlteradoNoPasa(String dano) throws Exception {
		byte[] sano = ListaExcel.escribir(ListasDePrueba.lista(TipoCompetencia.NACIONAL, 9), ListasDePrueba.EMISION);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(sano)); var salida = new ByteArrayOutputStream()) {
			var hoja = libro.getSheet("LBF_Modelo_Intermedia");
			switch (dano) {
				case "formula" -> hoja.getRow(12).getCell(1).removeFormula();
				case "orden" -> hoja.getCTWorksheet().getSheetData().getRowArray(12).setR(400);
				default -> {
					// Un texto compartido que no existe: el dato de la persona va dentro de la celda, así que se cambia de tipo.
					var celda = hoja.getRow(12).getCell(4).getCTCell();
					celda.unsetIs();
					celda.setT(STCellType.S);
					celda.setV("99999");
				}
			}
			libro.write(salida);
			assertThatThrownBy(() -> LibroVerificado.comprobar(salida.toByteArray(), TipoCompetencia.NACIONAL, 9))
					.isInstanceOf(Throwable.class);
		}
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
		byte[] sinUltimoByte = Arrays.copyOf(sano, sano.length - 1);
		byte[] conBytesDeMas = Arrays.copyOf(sano, sano.length + 3);
		byte[] directorioRoto = sano.clone();
		directorioRoto[inicioDelDirectorio(sano) + 16] ^= 1; // el CRC de la primera parte, según el directorio
		for (byte[] roto : List.of(sinUltimoByte, conBytesDeMas, directorioRoto)) {
			assertThatThrownBy(() -> LibroVerificado.comprobar(roto, TipoCompetencia.APM, 1)).isInstanceOf(Throwable.class);
		}
		// Un libro sano del otro formato tampoco es el pedido.
		assertThatThrownBy(() -> LibroVerificado.comprobar(sano, TipoCompetencia.NACIONAL, 1)).isInstanceOf(AssertionError.class);
	}
}
