package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

class PlantillaAnualTest {
	@Test
	void soloSeResuelvenRevisionesExplicitasDeLaTemporada() throws Exception {
		for (var tipo : TipoCompetencia.values()) {
			var plantilla = PlantillaAnual.para(2026, tipo);
			assertThat(plantilla.abrir()).isNotEmpty();
			assertThatThrownBy(() -> PlantillaAnual.para(2027, tipo)).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Test
	void apmSinPersonasConAuxiliarOcultaYLogo() throws Exception {
		var libro = abrir("apm", 1);
		var hoja = hoja(libro, 1, 11);
		assertThat(valor(xml(libro, "xl/workbook.xml"), "//sheet[2]/@state")).isEqualTo("hidden");
		for (int fila = 10; fila <= 39; fila++) {
			assertThat(valor(hoja, "count(//row[@r='" + fila + "']/c/v)")).isEqualTo("0");
		}
		// La línea de contacto de la asociación no se publica.
		assertThat(valor(hoja, "count(//c[@r='D3']/v)")).isEqualTo("0");
		assertThat(new String(libro.get("xl/sharedStrings.xml"), java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("@");
		assertThat(valor(xml(libro, "xl/drawings/drawing1.xml"), "//@descr")).isEmpty();
		assertThat(valor(hoja(libro, 2, 5), "count(//f)")).isEqualTo("90");
	}

	@Test
	void nacionalSinPersonasConLicenciasCalculadasInclusoEnLosExtremos() throws Exception {
		var libro = abrir("nacional", 2);
		assertThat(valor(xml(libro, "xl/workbook.xml"), "//sheet[2]/@name")).isEqualTo("LBF_Modelo_Intermedia");
		var intermedia = hoja(libro, 2, 16);
		for (int i : new int[] { 1, 2 }) {
			var hoja = hoja(libro, i, 16);
			for (int fila = 13; fila <= 22; fila++) {
				String celdas = "//row[@r='" + fila + "']/c";
				assertThat(valor(hoja, "count(" + celdas + "[not(starts-with(@r,'A') or starts-with(@r,'D'))]/v)")).isEqualTo("0");
			}
		}
		for (int fila = 13; fila <= 22; fila++) {
			var celda = "//c[@r='B" + fila + "']";
			assertThat(valor(intermedia, celda + "/f")).isEqualTo("+G" + fila);
			assertThat(valor(intermedia, "count(" + celda + "/v)")).isEqualTo("0");
		}
		assertThat(valor(hoja(libro, 3, 0), "count(//c[@r='A12']/v)")).isEqualTo("1");
	}

	private static Map<String, byte[]> abrir(String nombre, int imagenes) throws Exception {
		var contenido = new HashMap<String, byte[]>();
		try (var recurso = PlantillaAnualTest.class.getResourceAsStream("/lbf/2026/" + nombre + ".xlsx")) {
			assertThat(recurso).isNotNull();
			try (var zip = new ZipInputStream(recurso)) {
				for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
					contenido.put(entrada.getName(), zip.readAllBytes());
				}
			}
		}
		assertThat(contenido).doesNotContainKeys("xl/metadata", "docProps/core.xml");
		assertThat(contenido.keySet().stream().filter(k -> k.startsWith("xl/media/"))).hasSize(imagenes);
		contenido.forEach((ruta, datos) -> {
			if (ruta.endsWith(".jpg")) {
				assertThat(java.util.Arrays.copyOfRange(datos, datos.length - 2, datos.length)).as(ruta).containsExactly((byte) 0xff, (byte) 0xd9);
			} else if (ruta.endsWith(".png")) {
				assertThat(java.util.Arrays.copyOfRange(datos, datos.length - 4, datos.length)).as(ruta).containsExactly((byte) 0xae, (byte) 0x42, (byte) 0x60, (byte) 0x82);
			}
		});
		return contenido;
	}

	private static Document hoja(Map<String, byte[]> libro, int numero, int combinadas) throws Exception {
		var hoja = xml(libro, "xl/worksheets/sheet" + numero + ".xml");
		assertThat(valor(hoja, "count(//mergeCell)")).isEqualTo(String.valueOf(combinadas));
		assertThat(valor(hoja, "//pageSetup/@orientation")).isNotBlank();
		return hoja;
	}

	private static Document xml(Map<String, byte[]> libro, String parte) throws Exception {
		var factory = DocumentBuilderFactory.newInstance();
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		return factory.newDocumentBuilder().parse(new ByteArrayInputStream(libro.get(parte)));
	}

	private static String valor(Document documento, String expresion) throws Exception {
		return XPathFactory.newInstance().newXPath().evaluate(expresion, documento);
	}
}
