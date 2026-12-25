package com.banfieldpatin.backend.lbf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;

/**
 * Lista cerrada de lo que puede traer cada XML de una plantilla: elemento, quién lo contiene, si se repite, atributos y tipo de cada
 * valor. Excel y las bibliotecas ignoran en silencio lo que no conocen; acá se informa, porque es donde un dato pasa inadvertido.
 */
final class GramaticaXlsx {

	/** Lo que se encuentra al recorrer una parte. */
	interface Visita {

		/** Un elemento previsto. Se llama antes de revisar sus atributos y lo que contiene. */
		default void elemento(Element e) {
		}

		/** Un elemento que no está previsto en ese lugar. Lo que contiene no se recorre. */
		void noPrevisto(Element e);

		/** Un texto, atributo, comentario o espacio de nombres que no corresponde. */
		void sobrante();

		/** Un nombre escrito por una persona o por Excel: fuente, estilo, tema, imagen. */
		default void nombre(String clase, String valor) {
		}
	}

	private record Regla(boolean repite, String contenido, Map<String, String> atributos) {
	}

	private static final int PROFUNDIDAD = 40;
	/** Lo que entra en una celda. */
	private static final int MAXIMO_TEXTO = 32_767;

	private static final Map<String, String> ESPACIOS = espacios("http://schemas.openxmlformats.org/spreadsheetml/2006/main", "",
			"http://schemas.openxmlformats.org/officeDocument/2006/relationships", "r:", "http://schemas.openxmlformats.org/markup-compatibility/2006", "mc:",
			"http://schemas.openxmlformats.org/drawingml/2006/main", "a:", "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing", "xdr:",
			"http://schemas.openxmlformats.org/package/2006/content-types", "ct:", "http://schemas.openxmlformats.org/package/2006/relationships", "rel:",
			"http://www.w3.org/XML/1998/namespace", "xml:", "http://www.w3.org/2001/XMLSchema-instance", "xsi:",
			"http://schemas.openxmlformats.org/package/2006/metadata/core-properties", "cp:", "http://purl.org/dc/elements/1.1/", "dc:", "http://purl.org/dc/terms/", "dcterms:",
			"http://purl.org/dc/dcmitype/", "dcmitype:", "http://schemas.openxmlformats.org/officeDocument/2006/extended-properties", "ep:",
			"http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes", "vt:");
	/** Las extensiones de cada versión de Excel. */
	private static final Pattern DE_MICROSOFT = Pattern
			.compile("http://schemas\\.microsoft\\.com/office/(spreadsheetml|drawing|thememl|excel|mac/excel)/20\\d\\d/(\\d{1,2}/)*(main|ac|revision\\d*|calcfeatures|workbookCompatibilityVersion|slicer|chartex|decorative)");
	/** Otros que Excel y Google declaran sin usarlos. */
	private static final Set<String> DECLARABLES = Set.of("http://schemas.openxmlformats.org/drawingml/2006/chart", "http://schemas.openxmlformats.org/drawingml/2006/diagram",
			"urn:schemas-microsoft-com:mac:vml");
	private static final String DECLARACION = "http://www.w3.org/2000/xmlns/";
	private static final Pattern PREFIJO = Pattern.compile("[A-Za-z][A-Za-z0-9]{0,7}");

	/** Sin vueltas atrás: un número de miles de cifras seguido de una letra tardaría minutos. */
	static final Pattern NUMERO = Pattern.compile("[-+]?([0-9]++(\\.[0-9]*+)?|\\.[0-9]++)([eE][-+]?[0-9]{1,3}+)?");
	private static final Pattern FORMATO = Pattern.compile("(General|\\[(\\$[^\\p{L}\\]]*(-[0-9A-Fa-f]+)?|Red|Black|Blue|h+|m+|s+)\\]|\"[^\"\\p{L}\\p{N}]*\"|\\\\[^\\p{L}\\p{N}]|_.|\\*.|AM/PM|A/P|[-#0?.,/%:;@ ()+$dDmMyYhHsSeE])*");
	private static final Map<String, Pattern> TIPOS = Map.ofEntries(tipo("n", "[-+]?([0-9]{1,6}+|10[0-4][0-9]{4})?(\\.[0-9]{0,20}+)?([eE]-?[0-9]{1,3})?"), tipo("medidas", "-?[0-9]{1,10}"),
			tipo("puntos", "[0-9]{1,5}|429496729[0-9]"), tipo("b", "0|1|true|false"),
			tipo("color", "[0-9A-Fa-f]{1,20}"), tipo("ref", "\\$?[A-Z]{0,3}\\$?[0-9]{0,7}(:\\$?[A-Z]{0,3}\\$?[0-9]{0,7})?( [A-Z]{1,3}[0-9]{1,7}(:[A-Z]{1,3}[0-9]{1,7})?)*"),
			tipo("id", "rId[0-9]{1,6}"), tipo("guid", "(8_)?\\{?[0-9A-Fa-f]{8}(-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}\\}?"), tipo("clave", "[A-Za-z0-9+/]{22}==|[A-Za-z0-9+/]{27}=|[A-Za-z0-9+/]{43}=|[A-Za-z0-9+/]{64}|[A-Za-z0-9+/]{86}=="),
			tipo("algoritmo", "SHA-(1|256|384|512)"), tipo("prefijos", "([A-Za-z0-9]{1,7}( [A-Za-z0-9]{1,7}){0,20})?"), tipo("tramos", "([0-9]{1,5}:[0-9]{1,5}( [0-9]{1,5}:[0-9]{1,5}){0,20})?"),
			tipo("medida", "[0-9.]{1,10}(mm|cm|in|pt|pc|pi)"), tipo("escritura", "[A-Z][a-z]{3}"), tipo("microsoft", "microsoft\\.com:(Single|[A-Z_]{2,16})"),
			tipo("extension", "xml|rels|bin|png|jpe?g|vml|gif|emf|wmf|odttf"), tipo("contenido", "application/(xml|vnd\\.openxmlformats-package\\.(relationships|core-properties)\\+xml|vnd\\.openxmlformats-officedocument\\.("
					+ "spreadsheetml\\.((sheet\\.main|worksheet|styles|sharedStrings|calcChain)\\+xml|printerSettings)|(theme|drawing|extended-properties)\\+xml|vmlDrawing|obfuscatedFont))"
					+ "|image/(png|jpe?g|gif|x-emf|x-wmf)"),
			tipo("relacion", "http://schemas\\.openxmlformats\\.org/(officeDocument/2006/relationships|package/2006/relationships/metadata)/[A-Za-z-]+"),
			tipo("destino", "/?(\\.\\./){0,3}([A-Za-z]{1,20}/){0,4}[A-Za-z]{1,20}[0-9]{0,4}\\.[a-z]{2,5}"), tipo("parte", "/[A-Za-z0-9/_.-]+"), Map.entry("formato", FORMATO));
	private static final Pattern ATRIBUTO = Pattern.compile("(?:(r|mc|xml|ms|xsi):)?([A-Za-z0-9]+):(.*)");

	private static final Map<String, Regla> REGLAS = leer();

	private GramaticaXlsx() {
	}

	private static Map<String, String> espacios(String... pares) {
		Map<String, String> espacios = new HashMap<>();
		for (int i = 0; i < pares.length; i += 2) {
			espacios.put(pares[i], pares[i + 1]);
		}
		return espacios;
	}

	private static Map.Entry<String, Pattern> tipo(String nombre, String patron) {
		return Map.entry(nombre, Pattern.compile(patron));
	}

	private static Map<String, Regla> leer() {
		String linea = "(none|thin|medium|dashed|dotted|thick|double|hair|mediumDashed|dashDot|mediumDashDot|dashDotDot|mediumDashDotDot|slantDashDot)";
		Map<String, Regla> reglas = new HashMap<>();
		for (String renglon : renglones("gramatica-xlsx.txt")) {
			String[] campos = renglon.replace("$COLOR", "auto:b indexed:n rgb:color theme:n tint:n").replace("$LINEA", linea)
					.replace("$CLAVE", "algorithmName:algoritmo hashValue:clave saltValue:clave spinCount:n").split(" \\|", 4);
			String nombre = campos[2].strip();
			boolean repite = nombre.endsWith("*");
			String contenido = null;
			Map<String, String> atributos = new HashMap<>();
			for (String atributo : campos[3].strip().split(" ")) {
				var partes = ATRIBUTO.matcher(atributo);
				if (atributo.startsWith("#")) {
					contenido = atributo.substring(1);
				}
				else if (partes.matches()) {
					atributos.put((partes.group(1) == null ? "" : partes.group(1) + ":") + partes.group(2), partes.group(3));
				}
				else if (!atributo.isEmpty()) {
					throw new IllegalStateException(renglon);
				}
			}
			var regla = new Regla(repite, contenido, atributos);
			for (String parte : campos[0].strip().split(",")) {
				for (String padre : campos[1].strip().split(",")) {
					reglas.put(parte + "|" + padre + "|" + (repite ? nombre.substring(0, nombre.length() - 1) : nombre), regla);
				}
			}
		}
		return reglas;
	}

	static java.util.List<String> renglones(String recurso) {
		try (var entrada = GramaticaXlsx.class.getResourceAsStream("/lbf/" + recurso)) {
			return new String(Objects.requireNonNull(entrada).readAllBytes(), StandardCharsets.UTF_8).lines().filter(r -> !r.isBlank() && !r.startsWith("#")).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Demasiado profundo o con un texto que no entra en una celda. Hay que preguntarlo antes de cualquier otra cosa: leer el texto de un
	 * elemento es recursivo, y comparar uno enorme puede tardar minutos.
	 */
	static boolean desmedido(Document documento) {
		int profundidad = 0;
		for (Node n = documento.getFirstChild(); n != null;) {
			if (textosLargos(n)) {
				return true;
			}
			if (n.getFirstChild() != null) {
				n = n.getFirstChild();
				if (++profundidad > PROFUNDIDAD) {
					return true;
				}
				continue;
			}
			while (n != null && n.getNextSibling() == null) {
				n = n.getParentNode();
				profundidad--;
			}
			n = n == null ? null : n.getNextSibling();
		}
		return false;
	}

	private static boolean textosLargos(Node nodo) {
		long largo = 0;
		for (Node n = nodo.getFirstChild(); n != null; n = n.getNextSibling()) {
			largo += n instanceof Text t && !t.getData().isBlank() ? t.getLength() : 0;
		}
		var atributos = nodo.getAttributes();
		for (int i = 0; atributos != null && i < atributos.getLength(); i++) {
			largo = Math.max(largo, atributos.item(i).getNodeValue().length());
		}
		return largo > MAXIMO_TEXTO;
	}

	/** El documento no puede ser desmedido. */
	static void recorrer(String parte, Document documento, Visita visita) {
		hijos(parte, "-", null, documento, visita);
	}

	private static void hijos(String parte, String padre, String contenido, Node nodo, Visita visita) {
		Set<String> unicos = new HashSet<>();
		var texto = new StringBuilder();
		for (Node n = nodo.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Text t) {
				texto.append(t.getData());
			}
			else if (!(n instanceof Element e)) {
				visita.sobrante();
			}
			else {
				String nombre = nombre(e);
				Regla regla = REGLAS.getOrDefault(parte + "|" + padre + "|" + nombre, REGLAS.get(parte + "|*|" + nombre));
				if (regla == null) {
					visita.noPrevisto(e);
				}
				else {
					if (!regla.repite() && !unicos.add(nombre)) {
						visita.sobrante();
					}
					visita.elemento(e);
					atributos(e, regla, visita);
					hijos(parte, nombre, regla.contenido(), e, visita);
				}
			}
		}
		if (contenido == null ? !texto.toString().isBlank() : !admite(contenido, texto.toString(), visita)) {
			visita.sobrante();
		}
	}

	private static void atributos(Element e, Regla regla, Visita visita) {
		for (int i = 0; i < e.getAttributes().getLength(); i++) {
			var atributo = (Attr) e.getAttributes().item(i);
			if (DECLARACION.equals(atributo.getNamespaceURI())) {
				boolean porDefecto = atributo.getName().equals("xmlns");
				if (!porDefecto && !PREFIJO.matcher(atributo.getLocalName()).matches() || espacio(atributo.getValue()) == null && !DECLARABLES.contains(atributo.getValue())) {
					visita.sobrante();
				}
				continue;
			}
			String tipo = regla.atributos().get(nombre(atributo));
			if (tipo == null || !admite(tipo, atributo.getValue(), visita)) {
				visita.sobrante();
			}
		}
	}

	private static boolean admite(String tipo, String valor, Visita visita) {
		if (tipo.equals("crudo")) {
			return true;
		}
		if (tipo.startsWith("nombre:")) {
			visita.nombre(tipo.substring("nombre:".length()), valor);
			return true;
		}
		if (tipo.startsWith("(")) {
			return Arrays.asList(tipo.substring(1, tipo.length() - 1).split("\\|", -1)).contains(valor);
		}
		if (tipo.equals("formato")) {
			if (valor.length() > 255 || !FORMATO.matcher(valor).matches()) {
				visita.nombre("formato", valor);
			}
			return true;
		}
		return valor.length() < 2000 && Objects.requireNonNull(TIPOS.get(tipo), tipo).matcher(valor).matches();
	}

	/** Con un prefijo propio según su espacio de nombres; el que traiga el archivo no importa. */
	static String nombre(Node nodo) {
		String espacio = nodo.getNamespaceURI() == null ? nodo instanceof Attr ? "" : null : espacio(nodo.getNamespaceURI());
		return espacio == null ? "?" : espacio + nodo.getLocalName();
	}

	private static String espacio(String uri) {
		return ESPACIOS.getOrDefault(uri, DE_MICROSOFT.matcher(uri).matches() ? "ms:" : null);
	}
}
