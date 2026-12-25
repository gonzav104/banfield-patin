package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.w3c.dom.Element;

/**
 * Lo que traen las plantillas ya aprobadas. Un programa no distingue un nombre de un texto de la asociación: lo que no está acá lo mira
 * una persona.
 */
final class Conocido {

	private static final Pattern SIGNOS = Pattern.compile("(\\p{M}{4})\\p{M}++");
	private static final Conocido APROBADO = new Conocido();

	private final Set<String> textos = new HashSet<>();
	/** Números y fórmulas, junto con su celda. */
	private final Set<String> valores = new HashSet<>();
	private final Set<String> hojas = new HashSet<>();
	private final Set<String> imagenes = new HashSet<>();
	/** Fuentes, estilos, temas y formatos, junto con los que Excel pone en cualquier libro. */
	private final Set<String> internos = new HashSet<>();

	private Conocido() {
		GramaticaXlsx.renglones("nombres-de-excel.txt").forEach(r -> internos.addAll(List.of(r.split("\\|"))));
		for (var plantilla : PlantillaAnual.values()) {
			try (var libro = new XSSFWorkbook(new ByteArrayInputStream(plantilla.abrir()))) {
				reunirInternos(PaqueteXlsx.leer(plantilla.abrir()));
				libro.getAllPictures().forEach(i -> imagenes.add(huella(i.getData())));
				libro.forEach(hoja -> {
					hojas.add(hoja.getSheetName());
					hoja.forEach(fila -> fila.forEach(celda -> {
						if (celda.getCellType() == CellType.STRING) {
							textos.add(normalizar(celda.getStringCellValue()));
						}
						else {
							valores.add(valor((XSSFCell) celda));
						}
					}));
				});
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private void reunirInternos(PaqueteXlsx paquete) {
		Map.of("xl/styles.xml", "estilos", "xl/theme/theme1.xml", "tema", "xl/sharedStrings.xml", "textos").forEach(
				(parte, gramatica) -> GramaticaXlsx.recorrer(gramatica, paquete.xml(parte), new GramaticaXlsx.Visita() {

					@Override
					public void noPrevisto(Element e) {
						throw new IllegalStateException("La gramática no describe " + e.getLocalName() + ".");
					}

					@Override
					public void sobrante() {
						throw new IllegalStateException("La gramática no describe " + parte + ".");
					}

					@Override
					public void nombre(String clase, String valor) {
						internos.add(valor);
					}
				}));
	}

	static boolean interno(String nombre) {
		return APROBADO.internos.contains(nombre);
	}

	static boolean texto(String texto) {
		String normalizado = normalizar(texto);
		return normalizado.isEmpty() || APROBADO.textos.contains(normalizado);
	}

	static boolean numeroOFormula(XSSFCell celda) {
		return APROBADO.valores.contains(valor(celda));
	}

	static boolean hoja(String nombre) {
		return APROBADO.hojas.contains(nombre);
	}

	static boolean imagen(byte[] contenido) {
		return APROBADO.imagenes.contains(huella(contenido));
	}

	private static String valor(XSSFCell celda) {
		String contenido = switch (celda.getCellType()) {
			case FORMULA -> "=" + celda.getCellFormula();
			case NUMERIC -> Double.toString(celda.getNumericCellValue());
			default -> celda.getCellType().name();
		};
		return celda.getReference() + "|" + contenido;
	}

	/** Mayúsculas, sin tildes, y un solo espacio en lugar de signos: «F. NAC.» y «f nac» son el mismo rótulo. */
	static String normalizar(String texto) {
		// Ordenar miles de signos combinados sobre una misma letra es cuadrático; ninguna lleva más de dos o tres.
		String acotado = SIGNOS.matcher(texto.replace('°', 'º')).replaceAll("$1");
		return Normalizer.normalize(acotado, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT)
				.replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
	}

	private static String huella(byte[] contenido) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
