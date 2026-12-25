package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.lbf.PaqueteXlsx.hijos;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.xml.XMLConstants;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Edición selectiva de una hoja: escribe en sus celdas y agrega filas a un bloque conservando el resto del libro. Las celdas mantienen
 * su estilo y los textos nunca se interpretan como fórmulas. La posición del cursor no se corre al agregar filas.
 */
final class HojaXlsx {

	private static final String PRINCIPAL = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
	private static final String RELACION = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
	private static final String DIBUJO = "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing";
	private static final String TIPOS = "http://schemas.openxmlformats.org/package/2006/content-types";

	private static final int MAXIMO_TEXTO = 32_767;
	/** Del 1/3/1900 en adelante: antes, Excel cuenta un 29 de febrero que no existió. */
	static final LocalDate PRIMERA_FECHA = LocalDate.of(1900, 3, 1);

	/** Lo que no depende de las filas o el motor sabe correr. Cualquier otro elemento impide ampliar. */
	private static final Set<String> AMPLIABLES = Set.of("sheetPr", "dimension", "sheetViews", "sheetFormatPr", "cols", "sheetData",
			"sheetProtection", "mergeCells", "phoneticPr", "printOptions", "pageMargins", "pageSetup", "headerFooter", "rowBreaks", "colBreaks",
			"drawing");
	private static final String TITULOS = "_xlnm.Print_Titles";
	private static final Set<String> FORMULAS = Set.of("f", "formula", "formula1", "formula2");

	private static final Pattern REFERENCIA = Pattern.compile("([A-Z]{1,3})([1-9][0-9]{0,6})");
	private static final Pattern SECUENCIA_DE_EXCEL = Pattern.compile("_(?=x[0-9A-Fa-f]{4}_)");

	private record Celda(int fila, int columna) {

		static Celda de(String referencia) {
			var m = REFERENCIA.matcher(referencia);
			if (!m.matches() || FormulaXlsx.columna(m.group(1)) > FormulaXlsx.ULTIMA_COLUMNA || Integer.parseInt(m.group(2)) > FormulaXlsx.ULTIMA_FILA) {
				throw new IllegalArgumentException("La celda " + referencia + " no existe.");
			}
			return new Celda(Integer.parseInt(m.group(2)), FormulaXlsx.columna(m.group(1)));
		}

		@Override
		public String toString() {
			return FormulaXlsx.letras(columna) + fila;
		}
	}

	private record Compartida(String formula, Celda origen) {
	}

	private final PaqueteXlsx paquete;
	private final String nombre;
	private final String parteLibro;
	private final Document libro;
	private final String id;
	private final String parte;
	private final Document hoja;
	private final Element datos;
	private final TreeMap<Integer, Element> filas = new TreeMap<>();
	private final Map<String, Document> cambios = new LinkedHashMap<>();
	private final Map<String, String> agregados = new HashMap<>();

	private HojaXlsx(PaqueteXlsx paquete, String nombre) {
		this.paquete = paquete;
		this.nombre = nombre;
		this.parteLibro = destino(paquete.relaciones(""), r -> r.tipo().equals("officeDocument"));
		this.libro = paquete.xml(parteLibro);
		Element declarada = hojas().stream().filter(h -> h.getAttribute("name").equals(nombre)).findFirst()
				.orElseThrow(() -> new PlantillaNoCompatibleException("El libro no tiene la hoja esperada."));
		this.id = declarada.getAttribute("sheetId");
		this.parte = parte(declarada);
		this.hoja = paquete.xml(parte);
		this.datos = hijo(hoja.getDocumentElement(), "sheetData");
		if (datos == null) {
			throw new PlantillaNoCompatibleException("La hoja no tiene celdas.");
		}
		indexar();
	}

	static HojaXlsx abrir(PaqueteXlsx paquete, String nombre) {
		return new HojaXlsx(paquete, nombre);
	}

	PaqueteXlsx guardar() {
		cambios.put(parte, hoja);
		return paquete.con(cambios);
	}

	// Escritura de celdas

	void texto(String celda, String valor) {
		if (valor.length() > MAXIMO_TEXTO) {
			throw new IllegalArgumentException("El texto no entra en la celda " + celda + ".");
		}
		Element c = destino(celda);
		c.setAttribute("t", "inlineStr");
		Element t = agregar(agregar(c, "is"), "t");
		t.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve");
		t.setTextContent(codificado(valor));
	}

	void numero(String celda, long valor) {
		valor(destino(celda), valor);
	}

	void fecha(String celda, LocalDate valor) {
		if (valor.isBefore(PRIMERA_FECHA)) {
			throw new IllegalArgumentException("La fecha de la celda " + celda + " no es válida.");
		}
		Element propiedades = hijo(libro.getDocumentElement(), "workbookPr");
		boolean desde1904 = propiedades != null && Set.of("1", "true").contains(propiedades.getAttribute("date1904"));
		numero(celda, valor.toEpochDay() - LocalDate.of(1899, 12, 30).toEpochDay() - (desde1904 ? 1462 : 0));
	}

	void vaciar(String celda) {
		destino(celda);
	}

	boolean tieneFormula(String celda) {
		Element c = existente(Celda.de(celda));
		return c != null && hijo(c, "f") != null;
	}

	/** Agrega una fórmula, sin «=», y su resultado, un número o un texto: Excel no calcula en la Vista protegida. */
	void formula(String celda, String formula, Object resultado) {
		agregar(destino(celda), "f").setTextContent(formula);
		resultado(celda, resultado);
	}

	/** Guarda el resultado de una fórmula de la plantilla, sin cambiarla. */
	void resultado(String celda, Object valor) {
		if (!tieneFormula(celda)) {
			throw new IllegalArgumentException("La celda " + celda + " no tiene fórmula.");
		}
		Element c = existente(Celda.de(celda));
		hijos(c, PRINCIPAL, "v").forEach(c::removeChild);
		c.removeAttribute("t");
		if (valor instanceof String texto) {
			c.setAttribute("t", "str");
			agregar(c, "v").setTextContent(codificado(texto));
		}
		else {
			valor(c, ((Number) valor).longValue());
		}
	}

	/**
	 * Achica el dato hasta que entre en el ancho de la celda y, si {@code formato} no es nulo, cambia cómo se muestra. El estilo se agrega
	 * al final: los de la plantilla no cambian.
	 */
	void reducir(String celda, String formato) {
		alinear(celda, "shrinkToFit", "1", formato);
	}

	/** Parte el texto en líneas, con la letra de la plantilla, y le da a su fila ese alto, en puntos. */
	void partir(String celda, double alto) {
		alinear(celda, "wrapText", "1", null);
		Element fila = filas.get(Celda.de(celda).fila());
		fila.setAttribute("ht", Double.toString(alto));
		fila.setAttribute("customHeight", "1");
	}

	/** Centra el dato en el alto de su fila, sin cambiar nada más de su estilo. */
	void centrar(String celda) {
		alinear(celda, "vertical", "center", null);
	}

	/** Imprime la hoja en una página de ancho y las que hagan falta de alto. Papel, márgenes y orientación no cambian. */
	void ajustarAlAncho() {
		Element raiz = hoja.getDocumentElement();
		Element pagina = hijo(raiz, "pageSetup");
		if (pagina == null) {
			throw new PlantillaNoCompatibleException("La hoja no tiene configuración de página.");
		}
		Element propiedades = hijo(raiz, "sheetPr");
		if (propiedades == null) {
			propiedades = (Element) raiz.insertBefore(nuevo(raiz, "sheetPr"), raiz.getFirstChild());
		}
		Element ajuste = hijo(propiedades, "pageSetUpPr");
		(ajuste == null ? agregar(propiedades, "pageSetUpPr") : ajuste).setAttribute("fitToPage", "1");
		pagina.removeAttribute("scale");
		pagina.setAttribute("fitToWidth", "1");
		pagina.setAttribute("fitToHeight", "0");
	}

	/** En pulgadas. Los de arriba y abajo no cambian. */
	void margenesLaterales(double ancho) {
		Element margenes = hijo(hoja.getDocumentElement(), "pageMargins");
		if (margenes == null) {
			throw new PlantillaNoCompatibleException("La hoja no tiene márgenes de página.");
		}
		margenes.setAttribute("left", Double.toString(ancho));
		margenes.setAttribute("right", Double.toString(ancho));
	}

	/** Repite una fila arriba de cada página, después de la primera. */
	void repetirAlImprimir(int fila) {
		Element raiz = libro.getDocumentElement();
		String indice = Integer.toString(IntStream.range(0, hojas().size()).filter(i -> hojas().get(i).getAttribute("sheetId").equals(id)).findFirst().orElseThrow());
		Element nombres = hijo(raiz, "definedNames");
		if (nombres == null) {
			// El esquema fija el orden: después de las hojas y, si están, de los grupos de funciones y las referencias externas.
			Element anterior = Stream.of("externalReferences", "functionGroups", "sheets").map(n -> hijo(raiz, n)).filter(Objects::nonNull).findFirst().orElseThrow();
			nombres = (Element) raiz.insertBefore(nuevo(raiz, "definedNames"), anterior.getNextSibling());
		}
		if (hijos(nombres, PRINCIPAL, "definedName").stream().anyMatch(n -> n.getAttribute("name").equals(TITULOS) && n.getAttribute("localSheetId").equals(indice))) {
			throw new PlantillaNoCompatibleException("La hoja ya repite títulos al imprimir.");
		}
		Element titulos = agregar(nombres, "definedName");
		titulos.setAttribute("name", TITULOS);
		titulos.setAttribute("localSheetId", indice);
		titulos.setTextContent("'" + nombre.replace("'", "''") + "'!$" + fila + ":$" + fila);
		cambios.put(parteLibro, libro);
	}

	/** Termina una página después de cada una de esas filas, que van en orden. */
	void cortarDespuesDe(List<Integer> filas) {
		if (filas.isEmpty()) {
			return;
		}
		Element raiz = hoja.getDocumentElement();
		Element anterior = Stream.of("headerFooter", "pageSetup").map(n -> hijo(raiz, n)).filter(Objects::nonNull).findFirst()
				.orElseThrow(() -> new PlantillaNoCompatibleException("La hoja no tiene configuración de página."));
		if (hijo(raiz, "rowBreaks") != null) {
			throw new PlantillaNoCompatibleException("La hoja ya tiene saltos de página.");
		}
		Element saltos = (Element) raiz.insertBefore(nuevo(raiz, "rowBreaks"), anterior.getNextSibling());
		saltos.setAttribute("count", Integer.toString(filas.size()));
		saltos.setAttribute("manualBreakCount", Integer.toString(filas.size()));
		for (int fila : filas) {
			Element salto = agregar(saltos, "brk");
			salto.setAttribute("id", Integer.toString(fila));
			salto.setAttribute("max", Integer.toString(FormulaXlsx.ULTIMA_COLUMNA - 1));
			salto.setAttribute("man", "1");
		}
	}

	private void alinear(String celda, String atributo, String valor, String formato) {
		Element c = existente(Celda.de(celda));
		if (c == null) {
			throw new IllegalArgumentException("La celda " + celda + " no existe en la hoja.");
		}
		String original = c.hasAttribute("s") ? c.getAttribute("s") : "0";
		c.setAttribute("s", agregados.computeIfAbsent(original + "|" + atributo + "|" + formato,
				k -> estiloAgregado(entero(original), atributo, valor, formato)));
	}

	private String estiloAgregado(int original, String atributo, String valor, String formato) {
		String parteEstilos = destino(paquete.relaciones(parteLibro), r -> r.tipo().equals("styles"));
		Document estilos = cambios.computeIfAbsent(parteEstilos, paquete::xml);
		Element lista = hijo(estilos.getDocumentElement(), "cellXfs");
		List<Element> existentes = lista == null ? List.of() : hijos(lista, PRINCIPAL, "xf");
		if (original >= existentes.size()) {
			throw new PlantillaNoCompatibleException("La hoja usa un estilo que no existe.");
		}
		Element nuevo = (Element) existentes.get(original).cloneNode(true);
		Element alineacion = hijo(nuevo, "alignment");
		if (alineacion == null) {
			alineacion = (Element) nuevo.insertBefore(nuevo(nuevo, "alignment"), nuevo.getFirstChild());
		}
		// Excel admite achicar o partir, no las dos cosas a la vez.
		if (atributo.equals("wrapText")) {
			alineacion.removeAttribute("shrinkToFit");
		}
		else if (atributo.equals("shrinkToFit")) {
			alineacion.removeAttribute("wrapText");
		}
		alineacion.setAttribute(atributo, valor);
		nuevo.setAttribute("applyAlignment", "1");
		if (formato != null) {
			nuevo.setAttribute("numFmtId", formato(estilos.getDocumentElement(), formato));
			nuevo.setAttribute("applyNumberFormat", "1");
		}
		lista.appendChild(nuevo);
		lista.setAttribute("count", Integer.toString(existentes.size() + 1));
		return Integer.toString(existentes.size());
	}

	private String formato(Element estilos, String codigo) {
		Element lista = hijo(estilos, "numFmts");
		if (lista == null) {
			lista = (Element) estilos.insertBefore(nuevo(estilos, "numFmts"), estilos.getFirstChild());
		}
		// Hasta el 163 son de Excel.
		int id = 164;
		List<Element> existentes = hijos(lista, PRINCIPAL, "numFmt");
		for (Element f : existentes) {
			if (f.getAttribute("formatCode").equals(codigo)) {
				return f.getAttribute("numFmtId");
			}
			id = Math.max(id, entero(f.getAttribute("numFmtId")) + 1);
		}
		Element agregado = agregar(lista, "numFmt");
		agregado.setAttribute("numFmtId", Integer.toString(id));
		agregado.setAttribute("formatCode", codigo);
		lista.setAttribute("count", Integer.toString(existentes.size() + 1));
		return Integer.toString(id);
	}

	/** El libro abre en esta hoja. Se desmarca cualquier otra: dos hojas marcadas quedan agrupadas y se escriben a la vez. */
	void activar() {
		Element raiz = libro.getDocumentElement();
		Element vistas = hijo(raiz, "bookViews");
		if (vistas == null) {
			vistas = (Element) raiz.insertBefore(nuevo(raiz, "bookViews"), hijo(raiz, "sheets"));
			agregar(vistas, "workbookView");
		}
		List<Element> hojas = hojas();
		for (int i = 0; i < hojas.size(); i++) {
			boolean propia = hojas.get(i).getAttribute("sheetId").equals(id);
			if (propia) {
				String indice = Integer.toString(i);
				hijos(vistas, PRINCIPAL, "workbookView").forEach(v -> v.setAttribute("activeTab", indice));
				marcar(hoja, true);
			}
			else {
				String parteOtra = parte(hojas.get(i));
				Document otra = cambios.getOrDefault(parteOtra, paquete.xml(parteOtra));
				if (marcar(otra, false)) {
					cambios.put(parteOtra, otra);
				}
			}
		}
		cambios.put(parteLibro, libro);
	}

	private static boolean marcar(Document hoja, boolean marcada) {
		Element vistas = hijo(hoja.getDocumentElement(), "sheetViews");
		boolean cambio = false;
		for (Element vista : vistas == null ? List.<Element>of() : hijos(vistas, PRINCIPAL, "sheetView")) {
			cambio |= Set.of("1", "true").contains(vista.getAttribute("tabSelected")) != marcada;
			if (marcada) {
				vista.setAttribute("tabSelected", "1");
			}
			else {
				vista.removeAttribute("tabSelected");
			}
		}
		return cambio;
	}

	private static void valor(Element c, long valor) {
		agregar(c, "v").setTextContent(Long.toString(valor));
	}

	/** La celda, vacía y lista para escribir. */
	private Element destino(String referencia) {
		Celda celda = Celda.de(referencia);
		for (Element combinada : combinadas()) {
			String[] extremos = combinada.getAttribute("ref").split(":");
			Celda desde = Celda.de(extremos[0]);
			Celda hasta = Celda.de(extremos[extremos.length - 1]);
			if (!celda.equals(desde) && celda.fila() >= desde.fila() && celda.fila() <= hasta.fila() && celda.columna() >= desde.columna()
					&& celda.columna() <= hasta.columna()) {
				throw new IllegalArgumentException("La celda " + referencia + " queda oculta en una combinación.");
			}
		}
		Element c = existente(celda);
		if (c == null) {
			c = crear(celda);
		}
		if (hijo(c, "f") != null) {
			throw new IllegalArgumentException("La celda " + referencia + " tiene una fórmula.");
		}
		vaciar(c);
		return c;
	}

	private static void vaciar(Element c) {
		while (c.getFirstChild() != null) {
			c.removeChild(c.getFirstChild());
		}
		c.removeAttribute("t");
	}

	private Element existente(Celda celda) {
		Element fila = filas.get(celda.fila());
		return fila == null ? null : celdas(fila).stream().filter(c -> c.getAttribute("r").equals(celda.toString())).findFirst().orElse(null);
	}

	private Element crear(Celda celda) {
		Element fila = filas.get(celda.fila());
		if (fila == null) {
			fila = nuevo(datos, "row");
			fila.setAttribute("r", Integer.toString(celda.fila()));
			var siguiente = filas.higherEntry(celda.fila());
			datos.insertBefore(fila, siguiente == null ? null : siguiente.getValue());
			filas.put(celda.fila(), fila);
		}
		// Es una ayuda opcional para la lectura y podría dejar afuera la celda nueva.
		fila.removeAttribute("spans");
		Element c = nuevo(fila, "c");
		c.setAttribute("r", celda.toString());
		String estilo = estilo(fila, celda.columna());
		if (!estilo.isEmpty()) {
			c.setAttribute("s", estilo);
		}
		fila.insertBefore(c, celdas(fila).stream().filter(otra -> Celda.de(otra.getAttribute("r")).columna() > celda.columna()).findFirst().orElse(null));
		return c;
	}

	/** El que ya se veía en una celda ausente: el de su fila o, si no tiene, el de su columna. */
	private String estilo(Element fila, int columna) {
		if (Set.of("1", "true").contains(fila.getAttribute("customFormat"))) {
			return fila.getAttribute("s");
		}
		Element columnas = hijo(hoja.getDocumentElement(), "cols");
		return columnas == null ? ""
				: hijos(columnas, PRINCIPAL, "col").stream()
						.filter(c -> Integer.parseInt(c.getAttribute("min")) <= columna && columna <= Integer.parseInt(c.getAttribute("max")))
						.map(c -> c.getAttribute("style")).findFirst().orElse("");
	}

	/** Lo que XML no admite se escribe como lo hace Excel, {@code _xHHHH_}; un texto que ya tiene esa forma se protege. */
	private static String codificado(String texto) {
		var salida = new StringBuilder();
		SECUENCIA_DE_EXCEL.matcher(texto).replaceAll("_x005F_").codePoints().forEach(c -> {
			boolean admitido = c == '\t' || c == '\n' || c >= ' ' && c != 0xFFFE && c != 0xFFFF && (c < 0xD800 || c > 0xDFFF);
			salida.append(admitido ? Character.toString(c) : String.format("_x%04X_", c));
		});
		return salida.toString();
	}

	// Ampliación de un bloque

	/**
	 * Agrega filas al bloque que va de {@code primera} a {@code ultima}. Entran antes de la última y copian la anterior a ella, que
	 * es interior: así los bordes de cierre siguen al final y los rangos que abarcan el bloque crecen con él.
	 */
	void ampliar(int primera, int ultima, int cantidad) {
		if (cantidad < 0 || primera < 1) {
			throw new IllegalArgumentException("La ampliación no es válida.");
		}
		if (cantidad == 0) {
			return;
		}
		if (ultima - primera < 2) {
			throw new PlantillaNoCompatibleException("El bloque no tiene una fila interior para copiar.");
		}
		if (Math.max(ultima, filas.isEmpty() ? 0 : filas.lastKey()) > FormulaXlsx.ULTIMA_FILA - cantidad) {
			throw new PlantillaNoCompatibleException("Las filas no entran en la hoja.");
		}
		comprobarAmpliable();
		separarCompartidas();
		filas.values().forEach(fila -> celdas(fila).forEach(c -> {
			Element f = hijo(c, "f");
			if (f != null) {
				f.setTextContent(correr(f.getTextContent(), true, ultima, cantidad));
			}
		}));
		correrFilas(ultima, cantidad);
		copiar(ultima - 1, cantidad);
		correrCombinadas(ultima, cantidad);
		Element dimension = hijo(hoja.getDocumentElement(), "dimension");
		if (dimension != null) {
			dimension.setAttribute("ref", correr(dimension.getAttribute("ref"), true, ultima, cantidad));
		}
		Element saltos = hijo(hoja.getDocumentElement(), "rowBreaks");
		if (saltos != null) {
			// El salto está debajo de su fila: acompaña a la siguiente.
			hijos(saltos, PRINCIPAL, "brk").forEach(s -> sumar(s, "id", ultima - 1, cantidad));
		}
		correrNombres(ultima, cantidad);
		correrImagenes(ultima, cantidad);
		correrOrdenDeCalculo(ultima, cantidad);
	}

	private void comprobarAmpliable() {
		for (var n = hoja.getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element e && !(PRINCIPAL.equals(e.getNamespaceURI()) && AMPLIABLES.contains(e.getLocalName()))) {
				throw new PlantillaNoCompatibleException("La hoja tiene un elemento que no se puede correr: " + e.getLocalName() + ".");
			}
		}
		boolean derivados = hijos(paquete.xml("[Content_Types].xml").getDocumentElement(), TIPOS, "Override").stream()
				.map(t -> t.getAttribute("ContentType").toLowerCase(Locale.ROOT)).anyMatch(t -> t.contains("chart") || t.contains("pivot"));
		if (derivados) {
			throw new PlantillaNoCompatibleException("El libro tiene gráficos o tablas dinámicas que podrían depender de la hoja.");
		}
		String buscado = nombre.replace("'", "''").toLowerCase(Locale.ROOT);
		for (Element otra : hojas()) {
			String parteOtra = parte(otra);
			if (!parteOtra.equals(parte) && dependeDe(paquete.xml(parteOtra).getDocumentElement(), buscado)) {
				throw new PlantillaNoCompatibleException("Otra hoja tiene fórmulas que dependen de la que se amplía.");
			}
		}
	}

	private static boolean dependeDe(Element raiz, String hoja) {
		var todos = raiz.getElementsByTagNameNS("*", "*");
		for (int i = 0; i < todos.getLength(); i++) {
			if (FORMULAS.contains(todos.item(i).getLocalName()) && todos.item(i).getTextContent().toLowerCase(Locale.ROOT).contains(hoja)) {
				return true;
			}
		}
		return false;
	}

	/** Cada celda pasa a tener su propia fórmula: al correr filas, las que comparten dejan de ser copias exactas. */
	private void separarCompartidas() {
		Map<String, Compartida> compartidas = new HashMap<>();
		for (Element fila : filas.values()) {
			for (Element c : celdas(fila)) {
				Element f = hijo(c, "f");
				if (f == null || f.getAttribute("t").isEmpty() || f.getAttribute("t").equals("normal")) {
					continue;
				}
				Celda celda = Celda.de(c.getAttribute("r"));
				if (!f.getAttribute("t").equals("shared")) {
					throw new PlantillaNoCompatibleException("La celda " + celda + " tiene una fórmula de matriz.");
				}
				if (!f.getTextContent().isEmpty()) {
					compartidas.put(f.getAttribute("si"), new Compartida(f.getTextContent(), celda));
				}
				Compartida compartida = compartidas.get(f.getAttribute("si"));
				if (compartida == null) {
					throw new PlantillaNoCompatibleException("La celda " + celda + " comparte una fórmula que no está.");
				}
				f.setTextContent(FormulaXlsx.copiar(compartida.formula(), celda.fila() - compartida.origen().fila(),
						celda.columna() - compartida.origen().columna()));
				List.of("t", "ref", "si").forEach(f::removeAttribute);
			}
		}
	}

	private void correrFilas(int desde, int cantidad) {
		for (int numero : List.copyOf(filas.tailMap(desde, true).descendingKeySet())) {
			Element fila = filas.remove(numero);
			numerar(fila, numero + cantidad);
			filas.put(numero + cantidad, fila);
		}
	}

	/** Copia alto, estilos y fórmulas de la fila modelo en las que siguen; los valores no. */
	private void copiar(int modelo, int cantidad) {
		Element original = filas.get(modelo);
		if (original == null) {
			return;
		}
		var siguiente = filas.higherEntry(modelo);
		for (int i = 1; i <= cantidad; i++) {
			Element fila = (Element) original.cloneNode(true);
			numerar(fila, modelo + i);
			for (Element c : celdas(fila)) {
				Element f = hijo(c, "f");
				vaciar(c);
				if (f != null) {
					f.setTextContent(FormulaXlsx.copiar(f.getTextContent(), i, 0));
					c.appendChild(f);
				}
			}
			datos.insertBefore(fila, siguiente == null ? null : siguiente.getValue());
			filas.put(modelo + i, fila);
		}
	}

	private static void numerar(Element fila, int numero) {
		fila.setAttribute("r", Integer.toString(numero));
		celdas(fila).forEach(c -> c.setAttribute("r", new Celda(numero, Celda.de(c.getAttribute("r")).columna()).toString()));
	}

	/** Las que están enteras en la fila modelo también se repiten en cada fila nueva. */
	private void correrCombinadas(int desde, int cantidad) {
		List<Element> combinadas = combinadas();
		for (Element combinada : combinadas) {
			String original = combinada.getAttribute("ref");
			combinada.setAttribute("ref", correr(original, true, desde, cantidad));
			String[] extremos = original.split(":");
			if (Celda.de(extremos[0]).fila() == desde - 1 && Celda.de(extremos[extremos.length - 1]).fila() == desde - 1) {
				for (int i = 1; i <= cantidad; i++) {
					Element nueva = (Element) combinada.cloneNode(false);
					nueva.setAttribute("ref", FormulaXlsx.copiar(original, i, 0));
					combinada.getParentNode().appendChild(nueva);
				}
			}
		}
		if (!combinadas.isEmpty()) {
			hijo(hoja.getDocumentElement(), "mergeCells").setAttribute("count", Integer.toString(combinadas().size()));
		}
	}

	/** Área de impresión, títulos y nombres definidos viven en el libro y siempre nombran su hoja. */
	private void correrNombres(int desde, int cantidad) {
		Element nombres = hijo(libro.getDocumentElement(), "definedNames");
		if (nombres == null) {
			return;
		}
		for (Element definido : hijos(nombres, PRINCIPAL, "definedName")) {
			String corrido = correr(definido.getTextContent(), false, desde, cantidad);
			if (!corrido.equals(definido.getTextContent())) {
				definido.setTextContent(corrido);
				cambios.put(parteLibro, libro);
			}
		}
	}

	/** Como Excel: una imagen se mueve con sus celdas, y solo se estira si está anclada por sus dos extremos. */
	private void correrImagenes(int desde, int cantidad) {
		Element referencia = hijo(hoja.getDocumentElement(), "drawing");
		if (referencia == null) {
			return;
		}
		String parteDibujo = destino(paquete.relaciones(parte), r -> r.id().equals(referencia.getAttributeNS(RELACION, "id")));
		Document dibujo = cambios.getOrDefault(parteDibujo, paquete.xml(parteDibujo));
		for (var n = dibujo.getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling()) {
			if (!(n instanceof Element ancla)) {
				continue;
			}
			if (!Set.of("oneCellAnchor", "twoCellAnchor", "absoluteAnchor").contains(ancla.getLocalName()) || vinculaCelda(ancla)) {
				throw new PlantillaNoCompatibleException("La hoja tiene un dibujo que no se puede correr.");
			}
			if (ancla.getLocalName().equals("absoluteAnchor") || ancla.getAttribute("editAs").equals("absolute")) {
				continue;
			}
			Element inicio = filaDelAncla(ancla, "from");
			boolean corrida = correrAncla(inicio, desde, cantidad);
			if (ancla.getLocalName().equals("twoCellAnchor")) {
				Element fin = filaDelAncla(ancla, "to");
				corrida |= correrAncla(fin, ancla.getAttribute("editAs").equals("oneCell") ? corrida ? 1 : Integer.MAX_VALUE : desde, cantidad);
			}
			if (corrida) {
				cambios.put(parteDibujo, dibujo);
			}
		}
	}

	private static boolean vinculaCelda(Element ancla) {
		var formas = ancla.getElementsByTagNameNS(DIBUJO, "sp");
		for (int i = 0; i < formas.getLength(); i++) {
			if (!((Element) formas.item(i)).getAttribute("textlink").isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static Element filaDelAncla(Element ancla, String extremo) {
		return hijos(ancla, DIBUJO, extremo).stream().flatMap(e -> hijos(e, DIBUJO, "row").stream()).findFirst()
				.orElseThrow(() -> new PlantillaNoCompatibleException("Un dibujo de la hoja no tiene posición."));
	}

	/** El dibujo numera las filas desde 0. */
	private static boolean correrAncla(Element fila, int desde, int cantidad) {
		int actual = entero(fila.getTextContent());
		if (actual + 1 < desde) {
			return false;
		}
		fila.setTextContent(Integer.toString(actual + cantidad));
		return true;
	}

	/** Orden de cálculo guardado por Excel: si nombra una celda que ya no tiene fórmula, pide reparar el libro. */
	private void correrOrdenDeCalculo(int desde, int cantidad) {
		for (var relacion : paquete.relaciones(parteLibro)) {
			if (!relacion.tipo().equals("calcChain")) {
				continue;
			}
			Document orden = cambios.getOrDefault(relacion.destino(), paquete.xml(relacion.destino()));
			String actual = "";
			for (Element c : hijos(orden.getDocumentElement(), PRINCIPAL, "c")) {
				// La hoja se omite cuando es la misma que en la entrada anterior.
				actual = c.hasAttribute("i") ? c.getAttribute("i") : actual;
				if (actual.equals(id)) {
					c.setAttribute("r", correr(c.getAttribute("r"), true, desde, cantidad));
				}
			}
			cambios.put(relacion.destino(), orden);
		}
	}

	private String correr(String formula, boolean propia, int desde, int cantidad) {
		return FormulaXlsx.insertar(formula, nombre, propia, desde, cantidad);
	}

	private static void sumar(Element e, String atributo, int desde, int cantidad) {
		int valor = entero(e.getAttribute(atributo));
		if (valor >= desde) {
			e.setAttribute(atributo, Integer.toString(valor + cantidad));
		}
	}

	// Lectura

	/** Exige filas y celdas numeradas y en orden, como Excel. */
	private void indexar() {
		for (Element fila : hijos(datos, PRINCIPAL, "row")) {
			int numero = entero(fila.getAttribute("r"));
			int columna = 0;
			for (Element c : celdas(fila)) {
				Celda celda;
				try {
					celda = Celda.de(c.getAttribute("r"));
				} catch (IllegalArgumentException e) {
					throw new PlantillaNoCompatibleException("La fila " + numero + " tiene celdas sin posición.", e);
				}
				if (celda.fila() != numero || celda.columna() <= columna) {
					throw new PlantillaNoCompatibleException("La fila " + numero + " tiene celdas fuera de orden.");
				}
				columna = celda.columna();
			}
			if (numero < 1 || numero > FormulaXlsx.ULTIMA_FILA || !filas.isEmpty() && numero <= filas.lastKey()) {
				throw new PlantillaNoCompatibleException("La hoja tiene filas fuera de orden.");
			}
			filas.put(numero, fila);
		}
	}

	private List<Element> hojas() {
		Element hojas = hijo(libro.getDocumentElement(), "sheets");
		return hojas == null ? List.of() : hijos(hojas, PRINCIPAL, "sheet");
	}

	private String parte(Element declarada) {
		String relacion = declarada.getAttributeNS(RELACION, "id");
		return destino(paquete.relaciones(parteLibro), r -> r.id().equals(relacion) && r.tipo().equals("worksheet"));
	}

	private List<Element> combinadas() {
		Element combinadas = hijo(hoja.getDocumentElement(), "mergeCells");
		return combinadas == null ? List.of() : hijos(combinadas, PRINCIPAL, "mergeCell");
	}

	private static List<Element> celdas(Element fila) {
		return hijos(fila, PRINCIPAL, "c");
	}

	private static Element hijo(Element padre, String nombre) {
		return hijos(padre, PRINCIPAL, nombre).stream().findFirst().orElse(null);
	}

	private static Element agregar(Element padre, String nombre) {
		return (Element) padre.appendChild(nuevo(padre, nombre));
	}

	/** Con el prefijo del padre: el espacio de nombres no siempre es el predeterminado. */
	private static Element nuevo(Element padre, String nombre) {
		return padre.getOwnerDocument().createElementNS(PRINCIPAL, padre.getPrefix() == null ? nombre : padre.getPrefix() + ":" + nombre);
	}

	private static String destino(List<PaqueteXlsx.Relacion> relaciones, java.util.function.Predicate<PaqueteXlsx.Relacion> buscada) {
		return relaciones.stream().filter(buscada).map(PaqueteXlsx.Relacion::destino).filter(java.util.Objects::nonNull).findFirst()
				.orElseThrow(() -> new PlantillaNoCompatibleException("Al libro le falta una relación."));
	}

	private static int entero(String valor) {
		try {
			return Integer.parseInt(valor.strip());
		} catch (NumberFormatException e) {
			throw new PlantillaNoCompatibleException("La hoja tiene una posición que no es un número.", e);
		}
	}
}
