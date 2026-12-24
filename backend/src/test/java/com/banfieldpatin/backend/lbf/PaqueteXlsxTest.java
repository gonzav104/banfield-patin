package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Lectura del ZIP: conserva cada parte y se niega ante un archivo dañado, desmedido o ambiguo. */
class PaqueteXlsxTest {

	@Test
	void sinCambiosConservaCadaParteYSuOrden() throws Exception {
		byte[] original = new LibroSintetico().bytes();
		var antes = LibroSintetico.abrir(original);
		var despues = LibroSintetico.abrir(PaqueteXlsx.leer(original).escribir());
		assertThat(despues.keySet()).containsExactlyElementsOf(antes.keySet());
		antes.forEach((nombre, contenido) -> assertThat(despues.get(nombre)).as(nombre).isEqualTo(contenido));
	}

	@Test
	void elMismoLibroProduceLosMismosBytes() throws Exception {
		var paquete = PaqueteXlsx.leer(new LibroSintetico().bytes());
		assertThat(paquete.escribir()).isEqualTo(paquete.escribir());
	}

	@ParameterizedTest
	@ValueSource(strings = { "../fuera.xml", "xl/../../fuera.xml", "/absoluta.xml", "xl\\hoja.xml", "C:/hoja.xml", "xl//hoja.xml", "xl/./hoja.xml",
			"xl/carpeta/", "XL/Workbook.xml", "xl/nulo\u0000.xml" })
	void rechazaNombresPeligrososORepetidos(String nombre) {
		rechaza(new LibroSintetico().agregar(nombre, new byte[1]).bytes());
	}

	@Test
	void rechazaLoQueNoEsUnZipEntero() {
		byte[] sano = new LibroSintetico().bytes();
		rechaza(new byte[0]);
		rechaza("no es un libro".getBytes(StandardCharsets.UTF_8));
		rechaza(Arrays.copyOf(sano, sano.length - 30));
		rechaza(Arrays.copyOf(sano, sano.length / 2));
	}

	/** Excel lee el directorio final: si dice otra cosa que el contenido, no se sabe qué libro se abriría. */
	@Test
	void rechazaUnDirectorioFinalQueNoCoincide() {
		byte[] sano = new LibroSintetico().bytes();
		byte[] nombre = "xl/media/image1.png".getBytes(StandardCharsets.US_ASCII);
		int ultimo = IntStream.iterate(sano.length - nombre.length, i -> i - 1)
				.filter(i -> Arrays.equals(sano, i, i + nombre.length, nombre, 0, nombre.length)).findFirst().orElseThrow();
		sano[ultimo + nombre.length - 5] = '9';
		rechaza(sano);
	}

	@Test
	void rechazaTamanosYCantidadesDesmedidas() {
		rechaza(new byte[PaqueteXlsx.MAXIMO_COMPRIMIDO + 1]);
		rechaza(new LibroSintetico().agregar("xl/bomba.xml", new byte[PaqueteXlsx.MAXIMO_EXPANDIDO]).bytes());
		Map<String, byte[]> muchas = new LinkedHashMap<>();
		IntStream.rangeClosed(0, PaqueteXlsx.MAXIMO_PARTES).forEach(i -> muchas.put("xl/p" + i + ".xml", new byte[0]));
		rechaza(LibroSintetico.zip(muchas));
	}

	@Test
	void rechazaXmlConTiposDeDocumentoOEntidades() {
		byte[] libro = new LibroSintetico().cambiar(LibroSintetico.PARTE_LIBRO, "<workbook ",
				"<!DOCTYPE workbook [<!ENTITY x SYSTEM \"file:///etc/hostname\">]><workbook ").bytes();
		assertThatThrownBy(() -> HojaXlsx.abrir(PaqueteXlsx.leer(libro), LibroSintetico.HOJA)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	private static void rechaza(byte[] bytes) {
		assertThatThrownBy(() -> PaqueteXlsx.leer(bytes)).isInstanceOf(PlantillaNoCompatibleException.class);
	}
}
