package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaRenderer;
import org.apache.poi.ss.formula.FormulaShifter;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.SharedFormula;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/**
 * Segunda opinión sobre una lista ya escrita: abre la plantilla y el resultado con Apache POI, sin usar el código que lo escribió, y
 * exige que toda diferencia esté entre los cambios declarados. Los mensajes nombran partes y celdas, nunca su contenido.
 */
final class VerificadorLista {

	/**
	 * Cambios autorizados, con las celdas como quedan en el resultado. {@code insercion} es la fila de la plantilla antes de la que entran
	 * las {@code agregadas}. Las fórmulas se agregan solo donde la plantilla no las trae. En {@code reducidas}, el formato nuevo o nulo;
	 * en {@code partidas}, el alto en puntos de la fila de cada texto partido en líneas. Las {@code centradas} lo quedan en el alto de su fila.
	 * Sin {@code impresion}, se imprime como la plantilla.
	 */
	record Cambios(String hoja, int insercion, int agregadas, Map<String, Object> valores, Map<String, String> formulas,
			Map<String, String> reducidas, Map<String, Double> partidas, Set<String> centradas, Impresion impresion) {

		/** Dónde queda una fila de la plantilla. */
		int corrida(int fila) {
			return fila >= insercion ? fila + agregadas : fila;
		}

		boolean nueva(int fila) {
			return fila >= insercion && fila < insercion + agregadas;
		}

		/** La fila de la plantilla que corresponde a una del resultado: las nuevas copian la anterior a la inserción, que es interior. */
		int origen(int fila) {
			return nueva(fila) ? insercion - 1 : fila >= insercion ? fila - agregadas : fila;
		}

		/** Sin los valores: son datos personales. */
		@Override
		public String toString() {
			return "Cambios[" + hoja + ", " + valores.size() + " valores]";
		}
	}

	/**
	 * Cómo se reparte en páginas.
	 *
	 * @param lateral margen izquierdo y derecho, en pulgadas, con la hoja a una página de ancho y las necesarias de alto; nulo si el papel, los
	 *     márgenes y la escala son los de la plantilla
	 * @param titulos la fila que se repite arriba de cada página
	 * @param cortes las filas del resultado después de las que termina una página
	 */
	record Impresion(Double lateral, int titulos, List<Integer> cortes) {
	}

	private static final String SIN_ENCABEZADOS = "los encabezados no se repiten en cada página";

	private final Cambios cambios;
	private final XSSFWorkbook plantilla;
	private final XSSFWorkbook libro;
	private final XSSFSheet antes;
	private final XSSFSheet ahora;
	private final FormulaEvaluator evaluador;
	private final FormulaShifter corredor;

	private VerificadorLista(XSSFWorkbook plantilla, XSSFWorkbook libro, Cambios cambios) {
		this.cambios = cambios;
		this.plantilla = plantilla;
		this.libro = libro;
		this.antes = plantilla.getSheet(cambios.hoja());
		this.ahora = libro.getSheet(cambios.hoja());
		exigir(antes != null && ahora != null, "falta la hoja de carga");
		this.evaluador = libro.getCreationHelper().createFormulaEvaluator();
		this.corredor = cambios.agregadas() == 0 ? null
				: FormulaShifter.createForRowShift(plantilla.getSheetIndex(antes), cambios.hoja(), cambios.insercion() - 1,
						SpreadsheetVersion.EXCEL2007.getLastRowIndex() - cambios.agregadas(), cambios.agregadas(), SpreadsheetVersion.EXCEL2007);
	}

	static void comprobar(byte[] plantilla, byte[] libro, Cambios cambios) {
		try (var original = new XSSFWorkbook(new ByteArrayInputStream(plantilla)); var escrito = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
			var verificador = new VerificadorLista(original, escrito, cambios);
			verificador.partes(descomprimir(plantilla), descomprimir(libro));
			verificador.hojas();
			verificador.filas();
			verificador.combinadas();
			verificador.nombres();
		} catch (PlantillaNoCompatibleException e) {
			throw e;
		} catch (IOException | RuntimeException e) {
			// Sin la causa: POI repite en sus mensajes el contenido de las celdas.
			throw new PlantillaNoCompatibleException("La lista generada no se pudo comprobar (" + e.getClass().getSimpleName() + ").");
		}
	}

	// Partes del archivo

	/** Idénticas byte a byte, salvo las que los cambios alcanzan: esas se comparan después de quitarles lo autorizado. */
	private void partes(Map<String, byte[]> originales, Map<String, byte[]> escritas) {
		exigir(originales.keySet().equals(escritas.keySet()), "cambiaron las partes del archivo");
		String parteHoja = nombre(antes);
		String parteEstilos = nombre(plantilla.getStylesSource());
		String parteLibro = plantilla.getPackagePart().getPartName().getName().substring(1);
		String parteDibujo = antes.getDrawingPatriarch() == null ? null : nombre(antes.getDrawingPatriarch());
		String parteCalculo = plantilla.getCalculationChain() == null ? null : nombre(plantilla.getCalculationChain());
		List<String> otras = new ArrayList<>();
		plantilla.sheetIterator().forEachRemaining(h -> otras.add(nombre((XSSFSheet) h)));
		for (String parte : originales.keySet()) {
			byte[] original = originales.get(parte);
			byte[] escrita = escritas.get(parte);
			if (Arrays.equals(original, escrita)) {
				continue;
			}
			Document a = xml(original);
			Document b = xml(escrita);
			if (parte.equals(parteHoja)) {
				celdas(a, b);
				List.of(a, b).forEach(VerificadorLista::sinCeldas);
				desmarcar(a);
				desmarcar(b);
				if (cambios.impresion() != null) {
					if (cambios.impresion().lateral() != null) {
						ajuste(a, b);
						margenes(a, b);
					}
					cortes(a, b);
				}
				elementos(b, "brk").forEach(e -> e.setAttribute("id", Integer.toString(original(Integer.parseInt(e.getAttribute("id")), "un salto de página"))));
			}
			else if (parte.equals(parteLibro)) {
				libro(a, b);
			}
			else if (parte.equals(parteEstilos)) {
				estilos(a, b);
			}
			else if (otras.contains(parte)) {
				desmarcar(a);
				desmarcar(b);
			}
			else if (cambios.agregadas() > 0 && parte.equals(parteDibujo)) {
				hijos(b.getDocumentElement()).forEach(this::imagen);
			}
			else if (cambios.agregadas() > 0 && parte.equals(parteCalculo)) {
				ordenDeCalculo(b);
			}
			else {
				throw diferencia("cambió la parte " + parte);
			}
			exigir(a.getDocumentElement().isEqualNode(b.getDocumentElement()), "hay un cambio no autorizado en la parte " + parte);
		}
	}

	/**
	 * Lo que POI no muestra al leer: de una celda repetida se queda con la última, y no distingue una fórmula de matriz ni un texto con
	 * formato propio. Filas y celdas van en orden, sin repetirse, y cada una lleva solo lo que ya traía o lo que se escribió.
	 */
	private void celdas(Document plantilla, Document hoja) {
		Map<String, Element> originales = new HashMap<>();
		elementos(plantilla, "c").forEach(c -> originales.put(c.getAttribute("r"), c));
		int filaPrevia = 0;
		for (Element fila : elementos(hoja, "row")) {
			String numero = fila.getAttribute("r");
			exigir(numero.matches("[1-9][0-9]{0,6}") && Integer.parseInt(numero) > filaPrevia, "hay una fila repetida o fuera de orden");
			filaPrevia = Integer.parseInt(numero);
			int columnaPrevia = -1;
			for (Element c : hijos(fila)) {
				String referencia = c.getAttribute("r");
				exigir(c.getLocalName().equals("c") && referencia.matches("[A-Z]{1,3}" + numero), "hay una celda fuera de orden en la fila " + numero);
				int columna = new CellReference(referencia).getCol();
				exigir(columna > columnaPrevia, "hay una celda repetida o fuera de orden en la fila " + numero);
				columnaPrevia = columna;
				forma(c, originales.get(new CellReference(cambios.origen(filaPrevia) - 1, columna).formatAsString()), referencia);
			}
		}
	}

	private void forma(Element c, Element original, String referencia) {
		for (var atributo : atributos(c)) {
			exigir(Set.of("r", "s", "t").contains(atributo) || original != null && original.getAttribute(atributo).equals(c.getAttribute(atributo)),
					"cambió un atributo de la celda " + referencia);
		}
		Element formulaOriginal = original == null ? null : parte(original, "f");
		List<String> vistas = new ArrayList<>();
		for (Element e : hijos(c)) {
			String nombre = e.getLocalName();
			exigir(!vistas.contains(nombre), "se repite el contenido de la celda " + referencia);
			vistas.add(nombre);
			switch (nombre) {
				case "v" -> {
				}
				case "f" -> {
					// Compartida o simple, da la misma fórmula y POI ya la compara; cualquier otra tiene que venir de la plantilla.
					for (String atributo : atributos(e)) {
						boolean compartida = Set.of("si", "ref").contains(atributo) && e.getAttribute("t").equals("shared")
								|| atributo.equals("t") && Set.of("normal", "shared").contains(e.getAttribute("t"));
						exigir(compartida || formulaOriginal != null && formulaOriginal.getAttribute(atributo).equals(e.getAttribute(atributo)),
								"cambió la clase de fórmula de la celda " + referencia);
					}
				}
				case "is" -> {
					boolean escrita = cambios.valores().get(referencia) instanceof String;
					boolean simple = hijos(e).size() == 1 && hijos(e).getFirst().getLocalName().equals("t");
					Element previo = original == null ? null : parte(original, "is");
					exigir(escrita || previo != null && previo.isEqualNode(e), "cambió el contenido de la celda " + referencia);
					exigir(!escrita || simple, "cambió el formato del texto de la celda " + referencia);
				}
				default -> throw diferencia("cambió el contenido de la celda " + referencia);
			}
		}
	}

	private static Element parte(Element celda, String nombre) {
		return hijos(celda).stream().filter(e -> e.getLocalName().equals(nombre)).findFirst().orElse(null);
	}

	private static List<String> atributos(Element elemento) {
		var mapa = elemento.getAttributes();
		return IntStream.range(0, mapa.getLength()).mapToObj(i -> mapa.item(i).getNodeName()).filter(n -> !n.startsWith("xmlns")).toList();
	}

	/** Las celdas, sus combinaciones y la dimensión se comprueban aparte. */
	private static void sinCeldas(Document hoja) {
		for (String nombre : List.of("sheetData", "mergeCells", "dimension")) {
			elementos(hoja, nombre).forEach(e -> e.getParentNode().removeChild(e));
		}
	}

	/** Una página de ancho y las necesarias de alto; en lo demás, la configuración de la plantilla. */
	private static void ajuste(Document a, Document b) {
		var propiedades = elementos(b, "pageSetUpPr");
		var pagina = elementos(b, "pageSetup");
		exigir(propiedades.size() == 1 && propiedades.getFirst().getAttribute("fitToPage").equals("1") && pagina.size() == 1
				&& pagina.getFirst().getAttribute("fitToWidth").equals("1") && pagina.getFirst().getAttribute("fitToHeight").equals("0")
				&& !pagina.getFirst().hasAttribute("scale"), "la hoja de carga no se imprime en una página de ancho");
		for (Document d : List.of(a, b)) {
			elementos(d, "pageSetup").forEach(p -> List.of("scale", "fitToWidth", "fitToHeight").forEach(p::removeAttribute));
			for (String nombre : List.of("pageSetUpPr", "sheetPr")) {
				for (Element e : elementos(d, nombre)) {
					e.removeAttribute("fitToPage");
					if (atributos(e).isEmpty() && hijos(e).isEmpty()) {
						e.getParentNode().removeChild(e);
					}
				}
			}
		}
	}

	private void margenes(Document a, Document b) {
		String lateral = Double.toString(cambios.impresion().lateral());
		var escritos = elementos(b, "pageMargins");
		exigir(escritos.size() == 1 && List.of("left", "right").stream().allMatch(l -> escritos.getFirst().getAttribute(l).equals(lateral)),
				"los márgenes laterales no son los previstos");
		for (Document d : List.of(a, b)) {
			elementos(d, "pageMargins").forEach(m -> List.of("left", "right").forEach(m::removeAttribute));
		}
	}

	private void cortes(Document a, Document b) {
		var previstos = cambios.impresion().cortes();
		if (previstos.isEmpty()) {
			return;
		}
		var saltos = elementos(b, "rowBreaks");
		String cantidad = Integer.toString(previstos.size());
		// El esquema fija su lugar: Excel pide reparar una hoja con partes fuera de orden.
		String previa = elementos(b, "headerFooter").isEmpty() ? "pageSetup" : "headerFooter";
		exigir(elementos(a, "rowBreaks").isEmpty() && saltos.size() == 1 && saltos.getFirst().getPreviousSibling() instanceof Element e
				&& e.getLocalName().equals(previa) && saltos.getFirst().getAttribute("count").equals(cantidad)
				&& saltos.getFirst().getAttribute("manualBreakCount").equals(cantidad) && atributos(saltos.getFirst()).size() == 2
				&& hijos(saltos.getFirst()).stream().map(s -> s.getLocalName() + s.getAttribute("id") + "|" + s.getAttribute("max") + "|" + s.getAttribute("man")
						+ "|" + atributos(s).size()).toList().equals(previstos.stream().map(f -> "brk" + f + "|16383|1|3").toList()),
				"las páginas no se cortan donde corresponde");
		saltos.getFirst().getParentNode().removeChild(saltos.getFirst());
	}

	private static void desmarcar(Document hoja) {
		elementos(hoja, "sheetView").forEach(v -> v.removeAttribute("tabSelected"));
	}

	/** Hoja activa y nombres definidos, que también se comprueban con POI. */
	private void libro(Document a, Document b) {
		if (cambios.impresion() != null) {
			titulos(a, b);
		}
		if (elementos(a, "bookViews").isEmpty()) {
			for (Element vistas : elementos(b, "bookViews")) {
				var vista = hijos(vistas);
				exigir(vista.size() == 1 && atributos(vista.getFirst()).equals(List.of("activeTab")) && hijos(vista.getFirst()).isEmpty(),
						"hay un cambio no autorizado en la parte xl/workbook.xml");
				vistas.getParentNode().removeChild(vistas);
			}
		}
		for (Document d : List.of(a, b)) {
			elementos(d, "workbookView").forEach(v -> v.removeAttribute("activeTab"));
			elementos(d, "definedName").forEach(n -> n.setTextContent(""));
		}
	}

	private void titulos(Document a, Document b) {
		String indice = Integer.toString(libro.getSheetIndex(ahora));
		var titulos = elementos(b, "definedName").stream().filter(n -> esTitulo(n.getAttribute("name")) && n.getAttribute("localSheetId").equals(indice)).toList();
		exigir(titulos.size() == 1 && atributos(titulos.getFirst()).size() == 2, SIN_ENCABEZADOS);
		var nombres = titulos.getFirst().getParentNode();
		nombres.removeChild(titulos.getFirst());
		if (elementos(a, "definedNames").isEmpty() && hijos((Element) nombres).isEmpty()) {
			nombres.getParentNode().removeChild(nombres);
		}
	}

	private static boolean esTitulo(String nombre) {
		return nombre.equals("_xlnm.Print_Titles");
	}

	/** Solo se agregan estilos y formatos al final. Un formato agregado no puede usar un número de Excel (hasta 163) ni repetir otro. */
	private static void estilos(Document a, Document b) {
		var usados = new HashSet<String>();
		elementos(a, "numFmts").forEach(n -> hijos(n).forEach(f -> usados.add(f.getAttribute("numFmtId"))));
		int previos = elementos(a, "numFmts").stream().mapToInt(n -> hijos(n).size()).sum();
		elementos(b, "numFmts").stream().flatMap(n -> hijos(n).stream()).skip(previos).map(f -> f.getAttribute("numFmtId"))
				.forEach(id -> exigir(id.matches("[1-9][0-9]{2,8}") && Integer.parseInt(id) > 163 && usados.add(id), "se redefinió uno de los formatos numéricos"));
		for (String lista : List.of("cellXfs", "numFmts")) {
			var originales = elementos(a, lista);
			for (Element escrita : elementos(b, lista)) {
				if (originales.isEmpty()) {
					escrita.getParentNode().removeChild(escrita);
					continue;
				}
				int cantidad = hijos(originales.getFirst()).size();
				hijos(escrita).stream().skip(cantidad).forEach(escrita::removeChild);
				escrita.setAttribute("count", originales.getFirst().getAttribute("count"));
			}
		}
	}

	/** Una imagen fija no se mueve; una que conserva su tamaño baja entera o no baja; las demás pueden estirarse. */
	private void imagen(Element ancla) {
		String modo = ancla.getAttribute("editAs");
		if (modo.equals("absolute")) {
			return;
		}
		int bajo = 0;
		for (Element extremo : hijos(ancla)) {
			boolean fin = extremo.getLocalName().equals("to");
			if (!fin && !extremo.getLocalName().equals("from")) {
				continue;
			}
			for (Element fila : hijos(extremo)) {
				if (fila.getLocalName().equals("row")) {
					int actual = Integer.parseInt(fila.getTextContent());
					int original = fin && modo.equals("oneCell") ? actual - bajo : original(actual, "una imagen");
					bajo = actual - original;
					fila.setTextContent(Integer.toString(original));
				}
			}
		}
	}

	/** Dónde estaba en la plantilla. Dibujos y saltos numeran igual: el índice desde 0 es también el de la fila anterior. */
	private int original(int indice, String cosa) {
		int primera = cambios.insercion() - 1;
		exigir(indice < primera || indice >= primera + cambios.agregadas(), cosa + " no acompañó a las filas");
		return indice < primera ? indice : indice - cambios.agregadas();
	}

	private void ordenDeCalculo(Document parte) {
		String propia = Long.toString(ahora.getWorkbook().getCTWorkbook().getSheets().getSheetArray(libro.getSheetIndex(ahora)).getSheetId());
		String actual = "";
		for (Element c : elementos(parte, "c")) {
			actual = c.hasAttribute("i") ? c.getAttribute("i") : actual;
			if (actual.equals(propia)) {
				var celda = new CellReference(c.getAttribute("r"));
				int fila = celda.getRow() + 1;
				exigir(celda(ahora, fila, celda.getCol()) instanceof XSSFCell x && x.getCellType() == CellType.FORMULA,
						"el orden de cálculo nombra la celda " + c.getAttribute("r") + ", que no tiene fórmula");
				if (fila >= cambios.insercion() + cambios.agregadas()) {
					c.setAttribute("r", new CellReference(fila - 1 - cambios.agregadas(), celda.getCol()).formatAsString());
				}
			}
		}
	}

	// Contenido, con POI

	private void hojas() {
		exigir(libro.getActiveSheetIndex() == libro.getSheetIndex(ahora), "el libro no abre en la hoja de carga");
		exigir(ahora.isSelected() || !ahora.getCTWorksheet().isSetSheetViews(), "la hoja de carga no está marcada");
		for (int i = 0; i < libro.getNumberOfSheets(); i++) {
			XSSFSheet hoja = libro.getSheetAt(i);
			exigir(hoja == ahora || !hoja.isSelected(), "hay más de una hoja marcada");
		}
	}

	private void filas() {
		int creadas = 0;
		Map<Integer, Double> altos = new HashMap<>();
		cambios.partidas().forEach((celda, alto) -> altos.put(new CellReference(celda).getRow() + 1, alto));
		for (var r : ahora) {
			XSSFRow fila = (XSSFRow) r;
			int numero = fila.getRowNum() + 1;
			boolean nueva = cambios.nueva(numero);
			XSSFRow original = antes.getRow(cambios.origen(numero) - 1);
			creadas += original == null ? 1 : 0;
			exigir(original == null || aspecto(fila, null).equals(aspecto(original, altos.get(numero))), "cambió el aspecto de la fila " + numero);
			for (var c : fila) {
				celda((XSSFCell) c, original == null ? null : original.getCell(c.getColumnIndex()), nueva);
			}
			if (original != null) {
				for (var c : original) {
					exigir(fila.getCell(c.getColumnIndex()) != null, "falta una celda en la fila " + numero);
				}
			}
		}
		boolean copiada = antes.getRow(cambios.insercion() - 2) != null;
		exigir(ahora.getPhysicalNumberOfRows() == antes.getPhysicalNumberOfRows() + creadas + (copiada ? cambios.agregadas() : 0), "cambió la cantidad de filas");
		for (var pendientes : List.of(cambios.valores().keySet(), cambios.formulas().keySet(), cambios.reducidas().keySet(),
				cambios.partidas().keySet(), cambios.centradas())) {
			for (String celda : pendientes) {
				var r = new CellReference(celda);
				exigir(celda(ahora, r.getRow() + 1, r.getCol()) != null, "falta la celda " + celda);
			}
		}
	}

	/** Con {@code alto}, el que se declaró en lugar del propio. */
	private static List<Object> aspecto(XSSFRow fila, Double alto) {
		var f = fila.getCTRow();
		return List.of(alto != null ? alto : f.isSetHt() ? f.getHt() : -1.0, alto != null || f.getCustomHeight(), f.getHidden(), f.getCustomFormat(), f.getS(), f.getOutlineLevel(), f.getCollapsed(),
				f.getThickTop(), f.getThickBot());
	}

	private void celda(XSSFCell celda, XSSFCell original, boolean nueva) {
		String referencia = celda.getAddress().formatAsString();
		estilo(celda, original, referencia);
		Object valor = cambios.valores().get(referencia);
		String agregada = cambios.formulas().get(referencia);
		boolean conFormula = original != null && original.getCellType() == CellType.FORMULA;
		if (valor != null) {
			exigir(!conFormula && valor.equals(leido(celda, valor)), "el dato de la celda " + referencia + " no se lee igual");
		}
		else if (conFormula || agregada != null) {
			exigir(celda.getCellType() == CellType.FORMULA, "falta la fórmula de la celda " + referencia);
			String esperada = conFormula ? corrida(original, nueva ? celda.getRowIndex() - original.getRowIndex() : 0) : normalizada(agregada, libro);
			exigir(normalizada(celda.getCellFormula(), libro).equals(esperada) && (agregada == null || esperada.equals(normalizada(agregada, libro))),
					"cambió la fórmula de la celda " + referencia);
			exigir(conFormula || original == null || original.getCellType() == CellType.BLANK, "la celda " + referencia + " ya tenía contenido");
			resultado(celda, referencia);
		}
		else {
			boolean vacia = original == null || nueva;
			exigir(vacia ? celda.getCellType() == CellType.BLANK
					: celda.getCellType() == original.getCellType() && Objects.equals(celda.getRawValue(), original.getRawValue())
							&& celda.toString().equals(original.toString()),
					"cambió el contenido de la celda " + referencia);
		}
	}

	private static Object leido(XSSFCell celda, Object esperado) {
		return switch (celda.getCellType()) {
			case STRING -> celda.getStringCellValue();
			case NUMERIC -> esperado instanceof LocalDate
					? DateUtil.isCellDateFormatted(celda) ? celda.getLocalDateTimeCellValue().toLocalDate() : null
					: celda.getNumericCellValue() == Math.rint(celda.getNumericCellValue()) ? (Object) (long) celda.getNumericCellValue() : null;
			default -> null;
		};
	}

	/** El resultado guardado es el que da recalcular: es lo que se ve en la Vista protegida. */
	private void resultado(XSSFCell celda, String referencia) {
		var calculado = evaluador.evaluate(celda);
		boolean igual = calculado != null && celda.getRawValue() != null && calculado.getCellType() == celda.getCachedFormulaResultType()
				&& switch (calculado.getCellType()) {
					case NUMERIC -> calculado.getNumberValue() == celda.getNumericCellValue();
					case STRING -> calculado.getStringValue().equals(celda.getStringCellValue());
					case BOOLEAN -> calculado.getBooleanValue() == celda.getBooleanCellValue();
					default -> false;
				};
		exigir(igual, "el resultado guardado en la celda " + referencia + " no es el de su fórmula");
	}

	private void estilo(XSSFCell celda, XSSFCell original, String referencia) {
		XSSFCellStyle estilo = celda.getCellStyle();
		if (original == null) {
			// Creada al escribir: se ve como ya se veía su lugar.
			XSSFRow fila = celda.getRow();
			CellStyle heredado = fila.isFormatted() ? fila.getRowStyle() : ahora.getColumnStyle(celda.getColumnIndex());
			exigir(estilo.getIndex() == (heredado == null ? 0 : heredado.getIndex()), "cambió el estilo de la celda " + referencia);
			return;
		}
		XSSFCellStyle previo = original.getCellStyle();
		boolean partida = cambios.partidas().containsKey(referencia);
		boolean reducida = cambios.reducidas().containsKey(referencia);
		boolean centrada = cambios.centradas().contains(referencia);
		if (!partida && !reducida && !centrada) {
			exigir(estilo.getIndex() == previo.getIndex(), "cambió el estilo de la celda " + referencia);
			return;
		}
		String formato = cambios.reducidas().get(referencia);
		exigir(estilo.getShrinkToFit() == (reducida || !partida && previo.getShrinkToFit()) && estilo.getWrapText() == (partida || !reducida && previo.getWrapText())
				&& estilo.getVerticalAlignment() == (centrada ? VerticalAlignment.CENTER : previo.getVerticalAlignment()) && rasgos(estilo).equals(rasgos(previo))
				&& estilo.getCoreXf().getApplyNumberFormat() == (formato != null || previo.getCoreXf().getApplyNumberFormat())
				&& estilo.getDataFormatString().equals(formato == null ? previo.getDataFormatString() : formato), "cambió el estilo de la celda " + referencia);
	}

	/** Fuente, relleno, bordes, alineación horizontal y protección. */
	private static List<Object> rasgos(XSSFCellStyle e) {
		var x = e.getCoreXf();
		return List.of(x.getFontId(), x.getFillId(), x.getBorderId(), x.getXfId(), x.getApplyFont(), x.getApplyFill(), x.getApplyBorder(), x.getApplyProtection(), e.getAlignment(), e.getRotation(), e.getIndention(),
				e.getReadingOrder(), e.getLocked(), e.getHidden(), e.getQuotePrefixed());
	}

	/** Las que quedan debajo bajan, las que cruzan crecen y las de la fila copiada se repiten. */
	private void combinadas() {
		List<String> esperadas = new ArrayList<>();
		IntUnaryOperator corrida = indice -> cambios.corrida(indice + 1) - 1;
		int modelo = cambios.insercion() - 2;
		for (CellRangeAddress m : antes.getMergedRegions()) {
			esperadas.add(new CellRangeAddress(corrida.applyAsInt(m.getFirstRow()), corrida.applyAsInt(m.getLastRow()), m.getFirstColumn(), m.getLastColumn()).formatAsString());
			for (int i = 1; m.getFirstRow() == modelo && m.getLastRow() == modelo && i <= cambios.agregadas(); i++) {
				esperadas.add(new CellRangeAddress(modelo + i, modelo + i, m.getFirstColumn(), m.getLastColumn()).formatAsString());
			}
		}
		var escritas = ahora.getMergedRegions().stream().map(CellRangeAddress::formatAsString).sorted().toList();
		exigir(escritas.equals(esperadas.stream().sorted().toList()), "cambiaron las celdas combinadas");
		var hoja = ahora.getCTWorksheet();
		exigir(!hoja.isSetMergeCells() || !hoja.getMergeCells().isSetCount() || hoja.getMergeCells().getCount() == escritas.size(),
				"la cantidad de combinaciones no coincide");
	}

	/** Incluye el área y los títulos de impresión. */
	private void nombres() {
		var previos = plantilla.getAllNames();
		int propia = libro.getSheetIndex(ahora);
		var actuales = new ArrayList<>(libro.getAllNames());
		if (cambios.impresion() != null) {
			var titulos = actuales.stream().filter(n -> esTitulo(n.getNameName()) && n.getSheetIndex() == propia).toList();
			int fila = cambios.impresion().titulos();
			// El texto completo: POI lee las filas repetidas sin mirar de qué hoja son.
			exigir(titulos.size() == 1 && titulos.getFirst().getRefersToFormula().equals("'" + cambios.hoja().replace("'", "''") + "'!$" + fila + ":$" + fila),
					SIN_ENCABEZADOS);
			actuales.removeAll(titulos);
		}
		exigir(previos.size() == actuales.size(), "cambiaron los nombres definidos");
		for (int i = 0; i < previos.size(); i++) {
			String previo = previos.get(i).getRefersToFormula();
			String actual = actuales.get(i).getRefersToFormula();
			boolean igual = corredor == null ? Objects.equals(previo, actual)
					: corrida(previo, FormulaType.NAMEDRANGE, -1, 0).equals(normalizada(actual, FormulaType.NAMEDRANGE, libro));
			exigir(igual && previos.get(i).getNameName().equals(actuales.get(i).getNameName()), "cambió un nombre definido");
		}
	}

	// Fórmulas, con el analizador de POI

	private String corrida(XSSFCell original, int copia) {
		return corrida(original.getCellFormula(), FormulaType.CELL, plantilla.getSheetIndex(antes), copia);
	}

	/** La fórmula de la plantilla después de insertar las filas y, si es de una fila nueva, copiada {@code copia} filas más abajo. */
	private String corrida(String formula, FormulaType tipo, int hoja, int copia) {
		var contexto = XSSFEvaluationWorkbook.create(plantilla);
		Ptg[] partes = FormulaParser.parse(formula, contexto, tipo, hoja);
		if (corredor != null) {
			corredor.adjustFormula(partes, hoja);
		}
		if (copia > 0) {
			partes = new SharedFormula(SpreadsheetVersion.EXCEL2007).convertSharedFormulas(partes, copia, 0);
		}
		return FormulaRenderer.toFormulaString(contexto, partes);
	}

	private static String normalizada(String formula, XSSFWorkbook libro) {
		return normalizada(formula, FormulaType.CELL, libro);
	}

	private static String normalizada(String formula, FormulaType tipo, XSSFWorkbook libro) {
		var contexto = XSSFEvaluationWorkbook.create(libro);
		return FormulaRenderer.toFormulaString(contexto, FormulaParser.parse(formula, contexto, tipo, 0));
	}

	// Utilidades

	private static Map<String, byte[]> descomprimir(byte[] libro) throws IOException {
		Map<String, byte[]> partes = new LinkedHashMap<>();
		try (var zip = new ZipInputStream(new ByteArrayInputStream(libro))) {
			for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
				partes.put(entrada.getName(), zip.readAllBytes());
			}
		}
		return partes;
	}

	private static Document xml(byte[] contenido) {
		try {
			var fabrica = DocumentBuilderFactory.newDefaultNSInstance();
			fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			return fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(contenido));
		} catch (SAXException | IOException | ParserConfigurationException e) {
			throw diferencia("una parte cambió y no es un XML legible");
		}
	}

	private static List<Element> elementos(Document documento, String nombre) {
		var nodos = documento.getElementsByTagNameNS("*", nombre);
		List<Element> elementos = new ArrayList<>();
		for (int i = 0; i < nodos.getLength(); i++) {
			elementos.add((Element) nodos.item(i));
		}
		return elementos;
	}

	private static List<Element> hijos(Element padre) {
		List<Element> hijos = new ArrayList<>();
		for (var n = padre.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element e) {
				hijos.add(e);
			}
		}
		return hijos;
	}

	private static XSSFCell celda(XSSFSheet hoja, int fila, int columna) {
		XSSFRow r = hoja.getRow(fila - 1);
		return r == null ? null : r.getCell(columna);
	}

	private static String nombre(POIXMLDocumentPart parte) {
		return parte.getPackagePart().getPartName().getName().substring(1);
	}

	private static void exigir(boolean cumple, String motivo) {
		if (!cumple) {
			throw diferencia(motivo);
		}
	}

	private static PlantillaNoCompatibleException diferencia(String motivo) {
		return new PlantillaNoCompatibleException("La lista generada no se entrega: " + motivo + ".");
	}
}
