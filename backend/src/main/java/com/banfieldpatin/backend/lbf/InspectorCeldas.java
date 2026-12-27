package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/**
 * Mira las celdas de todas las hojas en busca de datos de personas y ubica la tabla de la hoja de carga. Los mensajes dicen dónde está
 * cada cosa, nunca qué dice.
 */
final class InspectorCeldas {

	private static final int CELDAS_POR_MENSAJE = 12;
	/** Excel redondea el ancho a píxeles enteros al guardar. */
	private static final double TOLERANCIA = 0.06;
	private static final String ARREGLO_DEL_AREA = "Ampliala o quitala en Diseño de página, Área de impresión.";
	/** Una nota que nombra una firma o un certificado se trata como si lo fuera. */
	private static final String SI_ES_UNA_ANOTACION = " Si es una anotación que no es parte del modelo oficial, borrala.";
	/** Si el modelo es otro hay que medirlo de nuevo, y eso no lo puede hacer ADMIN. */
	private static final String COMO_LA_OFICIAL = " de la plantilla oficial. Si la LBF cambió el modelo, avisá a quien administra el sistema.";
	private static final String ARIAL = "Arial";
	private static final String CALIBRI = "Calibri";
	private static final Pattern LETRA_DE_PAGINA = Pattern.compile("&\"([^\",]*)(?:,(?:Regular|Bold|Italic|Bold Italic|Normal|Negrita|Cursiva|Negrita Cursiva))?\"");

	/**
	 * Lo que se midió con la plantilla oficial de cada tipo, y con lo que se calculan los renglones de un nombre largo.
	 *
	 * @param base puntos de la letra de base, Arial: define cuántos píxeles mide cada carácter de ancho de columna
	 * @param puntos los de la letra de la tabla
	 */
	private record Medidas(int base, int puntos, double anchoNombre, String letraNombre) {
	}

	private static final Medidas NACIONAL = new Medidas(11, 12, 37.38, ARIAL);
	/** El entrenador puede venir en Arial, como en la oficial. */
	private static final Medidas APM = new Medidas(10, 10, 38.63, CALIBRI);
	private static final double ANCHO_CLUB_APM = 14;

	private final XSSFWorkbook libro;
	private final TipoCompetencia tipo;
	private final Medidas medidas;
	private final Set<Hallazgo> rechazos = new LinkedHashSet<>();
	private final Set<Hallazgo> avisos = new LinkedHashSet<>();
	private MapaPlantilla mapa;

	private InspectorCeldas(XSSFWorkbook libro, TipoCompetencia tipo) {
		this.libro = libro;
		this.tipo = tipo;
		this.medidas = tipo == TipoCompetencia.APM ? APM : NACIONAL;
	}

	record Resultado(MapaPlantilla mapa, Set<Hallazgo> rechazos, Set<Hallazgo> avisos) {
	}

	static Resultado revisar(XSSFWorkbook libro, TipoCompetencia tipo) {
		var inspector = new InspectorCeldas(libro, tipo);
		var visibles = IntStream.range(0, libro.getNumberOfSheets()).filter(i -> libro.getSheetVisibility(i) == SheetVisibility.VISIBLE)
				.mapToObj(libro::getSheetAt).toList();
		if (inspector.esDelOtroTipo(visibles)) {
			// Mirarla con los rótulos del tipo equivocado solo agregaría motivos que no lo son.
			return new Resultado(null, inspector.rechazos, inspector.avisos);
		}
		for (int i = 0; i < libro.getNumberOfSheets(); i++) {
			inspector.hoja(libro.getSheetAt(i), i);
		}
		if (tipo == TipoCompetencia.APM) {
			inspector.apm(visibles);
		}
		else {
			inspector.nacional(visibles);
		}
		return new Resultado(inspector.mapa, inspector.rechazos, inspector.avisos);
	}

	// Hoja de carga

	/** Por el título, aunque tenga otros problemas. El de APM también nombra a Intermedia: ante la duda, manda la que se puede completar. */
	private boolean esDelOtroTipo(List<XSSFSheet> visibles) {
		var otro = tipo == TipoCompetencia.APM ? TipoCompetencia.NACIONAL : TipoCompetencia.APM;
		if (visibles.stream().noneMatch(h -> esDeCarga(h, otro)) || visibles.stream().anyMatch(h -> esDeCarga(h, tipo))
				|| tipo == TipoCompetencia.NACIONAL && visibles.stream().anyMatch(h -> DetectorMapa.esIntermedia(h) && DetectorMapa.leer(h, tipo).mapa() != null)) {
			return false;
		}
		String nombre = otro == TipoCompetencia.APM ? "APM" : "Nacional";
		rechazar(Motivo.OTRO_TIPO, "Este archivo es la plantilla " + nombre + ". Elegí " + nombre + " en el tipo de lista y volvé a cargarlo.");
		return true;
	}

	private static boolean esDeCarga(XSSFSheet hoja, TipoCompetencia tipo) {
		return DetectorMapa.esApm(hoja) ? tipo == TipoCompetencia.APM : tipo == TipoCompetencia.NACIONAL && DetectorMapa.esIntermedia(hoja);
	}

	private void nacional(List<XSSFSheet> visibles) {
		var intermedias = visibles.stream().filter(DetectorMapa::esIntermedia).toList();
		if (intermedias.size() == 1) {
			hojaDeCarga(intermedias.getFirst());
		}
		else {
			rechazar(Motivo.ESTRUCTURA, intermedias.isEmpty()
					? "No se encontró la hoja Intermedia. Tiene que estar visible y titulada «LISTA DE BUENA FE - INTERMEDIA»."
					: "Hay más de una hoja Intermedia: no se sabe cuál completar.");
		}
	}

	private void apm(List<XSSFSheet> visibles) {
		var candidatas = visibles.stream().filter(DetectorMapa::esApm).toList();
		if (candidatas.size() == 1) {
			hojaDeCarga(candidatas.getFirst());
			partesOficiales(candidatas.getFirst());
		}
		else if (candidatas.size() > 1) {
			rechazar(Motivo.ESTRUCTURA, "Hay más de una hoja de carga: no se sabe cuál completar.");
		}
		else {
			rechazar(Motivo.ESTRUCTURA, "No se encontró la hoja de carga. Tiene que estar visible y titulada «LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS».");
		}
	}

	/** Lo que trae la plantilla APM oficial y es fácil perder al prepararla. Una nueva podría no traerlo: lo decide una persona. */
	private void partesOficiales(XSSFSheet hoja) {
		boolean conFormulas = IntStream.range(0, libro.getNumberOfSheets()).filter(i -> libro.getSheetVisibility(i) != SheetVisibility.VISIBLE)
				.mapToObj(libro::getSheetAt).flatMap(oculta -> StreamSupport.stream(oculta.spliterator(), false))
				.flatMap(fila -> StreamSupport.stream(fila.spliterator(), false)).anyMatch(celda -> celda.getCellType() == CellType.FORMULA);
		if (!conFormulas) {
			avisar(Motivo.ESTRUCTURA, "El archivo no tiene la hoja oculta con fórmulas que trae la plantilla oficial de 2026. Si la mostraste para revisarla, volvé a ocultarla. "
					+ "Si la quitaste con Inspeccionar documento, cargá una copia que la conserve.", null);
		}
		if (hoja.getDrawingPatriarch() == null || hoja.getDrawingPatriarch().getShapes().isEmpty()) {
			avisar(Motivo.ESTRUCTURA, "La lista no tiene ninguna imagen, y la plantilla oficial de 2026 trae el logo. Comprobá que no falte.", lugar(hoja));
		}
	}

	private void hojaDeCarga(XSSFSheet hoja) {
		String lugar = lugar(hoja);
		var detector = DetectorMapa.leer(hoja, tipo);
		detector.problemas().forEach(p -> rechazar(Motivo.ESTRUCTURA, lugar + ": " + p + "."));
		informar(detector.columnasDeDatos().stream().filter(c -> columnaOculta(hoja, c - 1)).map(DetectorMapa::letras).toList(),
				c -> rechazar(Motivo.ESTRUCTURA, lugar + ": tiene ocultas columnas que se completan: " + c + ". Mostralas."));
		informar(detector.filasDeDatos().stream().filter(f -> hoja.getRow(f - 1) != null && filaOculta(hoja.getRow(f - 1))).map(String::valueOf).toList(),
				f -> rechazar(Motivo.ESTRUCTURA, lugar + ": tiene ocultas filas que se completan: " + f + ". Mostralas."));
		if (hoja.getRepeatingRows() != null || hoja.getRepeatingColumns() != null) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": ya repite títulos al imprimir. Quitalos en Diseño de página, Imprimir títulos: el sistema agrega los suyos.");
		}
		// Nacional se ajusta a una página de ancho y Excel ignora los de columna; APM se imprime como la plantilla.
		if (hoja.getRowBreaks().length > 0 || tipo == TipoCompetencia.APM && hoja.getColumnBreaks().length > 0) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": ya tiene saltos de página. Quitalos en Diseño de página: el sistema los calcula para cada lista.");
		}
		mapa = detector.mapa();
		if (mapa != null) {
			nombres(hoja, lugar);
			impresion(hoja, lugar);
			var emision = new CellReference(mapa.emision());
			var fila = hoja.getRow(emision.getRow());
			var celda = fila == null ? null : fila.getCell(emision.getCol());
			if (celda == null || !DateUtil.isADateFormat(celda.getCellStyle().getDataFormat(), celda.getCellStyle().getDataFormatString())) {
				rechazar(Motivo.ESTRUCTURA, lugar + ": la celda " + mapa.emision() + " no tiene formato de fecha y mostraría un número.");
			}
		}
	}

	private void impresion(XSSFSheet hoja, String lugar) {
		var areas = AreaDeImpresion.de(hoja);
		if (areas.isEmpty()) {
			return;
		}
		if (areas.size() > 1) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": tiene más de un área de impresión y cada una sale en hojas separadas. " + ARREGLO_DEL_AREA);
			return;
		}
		if (AreaDeImpresion.esDeOtraHoja(hoja)) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": el área de impresión señala otra hoja. " + ARREGLO_DEL_AREA);
			return;
		}
		var area = areas.getFirst();
		var faltan = AreaDeImpresion.faltantes(area, hoja, mapa);
		if (!faltan.partes().isEmpty()) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": el área de impresión deja afuera " + enumerar(faltan.partes()) + ". " + ARREGLO_DEL_AREA
					+ (faltan.textos().isEmpty() ? "" : SI_ES_UNA_ANOTACION));
			informar(faltan.textos(), c -> rechazar(Motivo.ESTRUCTURA, lugar + ": lo que quedó fuera del área de impresión está en " + c + "."));
			return;
		}
		List<String> afuera = new ArrayList<>();
		hoja.forEach(fila -> fila.forEach(c -> {
			if (!vacia((XSSFCell) c) && !area.isInRange(c)) {
				afuera.add(((XSSFCell) c).getReference());
			}
		}));
		informar(afuera, c -> avisar(Motivo.ESTRUCTURA, "Hay contenido que no se va a imprimir, porque está fuera del área de impresión. Comprobá que no haga falta en la lista.",
				lugar + ": " + c));
		var dibujos = hoja.getDrawingPatriarch();
		if (dibujos != null && dibujos.getShapes().stream().anyMatch(d -> d.getAnchor() instanceof XSSFClientAnchor a && !AreaDeImpresion.contiene(area, a))) {
			avisar(Motivo.ESTRUCTURA, "Una imagen no se imprime entera, porque una parte está fuera del área de impresión. Comprobá que no haga falta en la lista.", lugar);
		}
	}

	/** Las líneas de un nombre largo se calculan con ese ancho y esa letra. */
	private void nombres(XSSFSheet hoja, String lugar) {
		int columna = FormulaXlsx.columna(mapa.columnas().nombre()) - 1;
		if (otroAncho(hoja, columna, medidas.anchoNombre())) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": la columna de nombres tiene otro ancho, y los nombres largos podrían salir cortados. Volvé al ancho" + COMO_LA_OFICIAL);
		}
		var base = libro.getFontAt((int) libro.getStylesSource().getCellStyleXfAt(0).getFontId());
		if (!ARIAL.equals(base.getFontName()) || base.getFontHeightInPoints() != medidas.base()) {
			rechazar(Motivo.ESTRUCTURA, "El libro usa otra letra de base, que cambia el ancho de las columnas, y los nombres largos podrían salir cortados. Volvé al estilo Normal" + COMO_LA_OFICIAL);
		}
		// Los de los responsables de APM se miden como si estuvieran en Arial, que es más ancha: sirve también para Calibri.
		if (IntStream.rangeClosed(mapa.primeraFila(), mapa.finDeTabla())
				.anyMatch(fila -> !conLetra(hoja, fila, columna, medidas.letraNombre()) && !(fila > mapa.ultimaFila() && conLetra(hoja, fila, columna, ARIAL)))) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": la columna de nombres usa otra letra, y los nombres largos podrían salir cortados. Volvé a la letra" + COMO_LA_OFICIAL);
		}
		if (tipo == TipoCompetencia.APM) {
			club(hoja, lugar);
		}
	}

	/** El club también se parte en renglones si no entra. Se mide en Arial. */
	private void club(XSSFSheet hoja, String lugar) {
		int columna = FormulaXlsx.columna(mapa.columnas().club()) - 1;
		if (otroAncho(hoja, columna, ANCHO_CLUB_APM)) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": la columna del club tiene otro ancho, y un nombre largo podría salir cortado. Volvé al ancho" + COMO_LA_OFICIAL);
		}
		if (IntStream.rangeClosed(mapa.primeraFila(), mapa.ultimaFila()).anyMatch(fila -> !conLetra(hoja, fila, columna, CALIBRI) && !conLetra(hoja, fila, columna, ARIAL))) {
			rechazar(Motivo.ESTRUCTURA, lugar + ": la columna del club usa otra letra, y un nombre largo podría salir cortado. Volvé a la letra" + COMO_LA_OFICIAL);
		}
	}

	private static boolean otroAncho(XSSFSheet hoja, int columna, double medido) {
		return Math.abs(hoja.getColumnWidth(columna) / 256.0 - medido) > TOLERANCIA;
	}

	private boolean conLetra(XSSFSheet hoja, int fila, int columna, String nombre) {
		var celda = hoja.getRow(fila - 1) == null ? null : hoja.getRow(fila - 1).getCell(columna);
		var letra = celda == null ? null : celda.getCellStyle().getFont();
		return letra != null && nombre.equals(letra.getFontName()) && letra.getFontHeightInPoints() == medidas.puntos() && !letra.getBold() && !letra.getItalic();
	}

	// Todas las hojas

	private void hoja(XSSFSheet hoja, int indice) {
		String lugar = lugar(hoja);
		if (!Conocido.hoja(hoja.getSheetName())) {
			clasificarTexto(hoja.getSheetName(), "El nombre de la hoja " + (indice + 1), Optional.empty());
		}
		switch (libro.getSheetVisibility(indice)) {
			case VERY_HIDDEN -> rechazar(Motivo.CONTENIDO_OCULTO, lugar + " está oculta y Excel no permite mostrarla.");
			case HIDDEN -> avisar(Motivo.CONTENIDO_OCULTO, tipo == TipoCompetencia.APM
					? "El archivo tiene una hoja oculta. La plantilla oficial trae una con fórmulas: no la borres. Mostrala en Excel, comprobá que no tenga datos de personas y volvé a ocultarla."
					: "El archivo tiene una hoja oculta. Mostrala en Excel y comprobá que no tenga datos de personas.", lugar);
			default -> { }
		}
		pagina(hoja, lugar);
		var detector = DetectorMapa.leer(hoja, tipo);
		boolean conTabla = detector.tieneTabla();
		List<String> cubiertas = new ArrayList<>();
		List<String> llenas = new ArrayList<>();
		List<String> resultados = new ArrayList<>();
		List<String> formulas = new ArrayList<>();
		List<String> personales = new ArrayList<>();
		List<String> desconocidas = new ArrayList<>();
		var combinadas = hoja.getMergedRegions();
		Map<Integer, Boolean> ocultas = new HashMap<>();
		hoja.forEach(fila -> fila.forEach(c -> {
			var celda = (XSSFCell) c;
			if (vacia(celda)) {
				return;
			}
			String referencia = celda.getReference();
			if (tapada(celda, combinadas) || filaOculta(fila) || ocultas.computeIfAbsent(celda.getColumnIndex(), columna -> columnaOculta(hoja, columna))) {
				cubiertas.add(referencia);
			}
			else if (conTabla && detector.esDeDatos(celda)) {
				if (!detector.permitida(celda)) {
					llenas.add(referencia);
				}
				else if (celda.getCellType() == CellType.FORMULA && !detector.copiaElDocumento(celda)) {
					formulas.add(referencia);
				}
				else if (celda.getCellType() == CellType.FORMULA && !sinResultado(celda)) {
					resultados.add(referencia);
				}
			}
			else if (esPersonal(celda)) {
				personales.add(referencia);
			}
			else if (!conocida(celda)) {
				desconocidas.add(referencia);
			}
		}));
		informar(cubiertas, c -> rechazar(Motivo.CONTENIDO_OCULTO, lugar + ": hay contenido que no se ve en " + c + ". Mostralo o borralo."));
		informar(llenas, c -> rechazar(Motivo.DATOS_PERSONALES, lugar + ": vaciá " + c + ". Las celdas que se completan tienen que venir sin datos."));
		informar(resultados, c -> rechazar(Motivo.DATOS_PERSONALES, lugar + ": la fórmula de " + c + " conserva el documento de una lista anterior. "
				+ InspectorPaquete.REMEDIO));
		informar(formulas, c -> rechazar(Motivo.ESTRUCTURA, lugar + ": la fórmula de la celda " + c + " no copia el documento de su fila."));
		informar(personales, c -> rechazar(Motivo.DATOS_PERSONALES, lugar + ": " + "parece haber un documento, un teléfono, un correo o una carpeta en " + c + ". Borralo."));
		informar(desconocidas, c -> avisar(Motivo.DATOS_PERSONALES, "Hay contenido que no está en las plantillas aprobadas. Comprobá que no sean datos de una persona.", lugar + ": " + c));
	}

	private void pagina(XSSFSheet hoja, String lugar) {
		var pagina = hoja.getCTWorksheet().getHeaderFooter();
		if (pagina == null) {
			return;
		}
		Stream.of(pagina.getOddHeader(), pagina.getOddFooter(), pagina.getEvenHeader(), pagina.getEvenFooter(), pagina.getFirstHeader(), pagina.getFirstFooter())
				.filter(t -> t != null)
				// Sin los códigos de Excel: letra, tamaño, color, número de página, nombre de la hoja.
				.map(t -> LETRA_DE_PAGINA.matcher(t).replaceAll(m -> Conocido.interno(m.group(1)) ? " " : Matcher.quoteReplacement(" " + m.group(1) + " ")))
				.map(t -> t.replaceAll("&K[0-9A-Fa-f]{6}|&[0-9]{1,3}(?![0-9])|&[A-Za-z]", " "))
				.filter(t -> !Set.of("", "PAGINA", "PAGINA DE", "DE").contains(Conocido.normalizar(t)))
				.forEach(t -> clasificarTexto(t, "El encabezado o pie de página", Optional.of(lugar)));
	}

	/** {@code que} nombra el texto. {@code lugar} es la hoja donde está, si {@code que} no la dice. */
	private void clasificarTexto(String texto, String que, Optional<String> lugar) {
		if (DatoPersonal.enTexto(texto)) {
			rechazar(Motivo.DATOS_PERSONALES, lugar.map(hoja -> hoja + ": ").orElse("") + que + " parece tener un documento, un teléfono, un correo o una carpeta. Cambialo.");
		}
		else {
			avisar(Motivo.DATOS_PERSONALES, que + " no está en las plantillas aprobadas. Comprobá que no nombre a una persona.", lugar.orElse(null));
		}
	}

	/** Debajo de una combinación, Excel muestra solo la primera celda. */
	private static boolean tapada(XSSFCell celda, List<CellRangeAddress> combinadas) {
		return combinadas.stream().anyMatch(r -> r.isInRange(celda) && (celda.getRowIndex() > r.getFirstRow() || celda.getColumnIndex() > r.getFirstColumn()));
	}

	private static boolean filaOculta(Row fila) {
		return fila.getZeroHeight() || fila.getHeight() == 0;
	}

	private static boolean columnaOculta(XSSFSheet hoja, int columna) {
		return hoja.isColumnHidden(columna) || hoja.getColumnWidth(columna) == 0;
	}

	/** El resultado guardado de una fórmula también es un texto que alguien pudo dejar. */
	private static boolean conocida(XSSFCell celda) {
		return switch (celda.getCellType()) {
			case STRING -> Conocido.texto(celda.getStringCellValue());
			case FORMULA -> Conocido.numeroOFormula(celda)
					&& (celda.getCachedFormulaResultType() != CellType.STRING || Conocido.texto(celda.getStringCellValue()));
			default -> Conocido.numeroOFormula(celda);
		};
	}

	private static boolean vacia(XSSFCell celda) {
		return celda.getCellType() == CellType.BLANK || celda.getCellType() == CellType.STRING && celda.getStringCellValue().isBlank();
	}

	/** Cero es lo que muestra Excel cuando el documento está vacío. */
	private static boolean sinResultado(XSSFCell celda) {
		return switch (celda.getCachedFormulaResultType()) {
			case NUMERIC -> celda.getNumericCellValue() == 0;
			case STRING -> celda.getStringCellValue().isBlank();
			default -> false;
		};
	}

	private static boolean esPersonal(XSSFCell celda) {
		var tipo = celda.getCellType() == CellType.FORMULA ? celda.getCachedFormulaResultType() : celda.getCellType();
		return switch (tipo) {
			case NUMERIC -> DatoPersonal.esNumeroDeDocumento(celda.getNumericCellValue());
			case STRING -> DatoPersonal.enTexto(celda.getStringCellValue());
			default -> false;
		} || celda.getCellType() == CellType.FORMULA && DatoPersonal.enTexto(celda.getCellFormula());
	}

	private String lugar(XSSFSheet hoja) {
		return InspectorPaquete.lugar(libro.getSheetIndex(hoja) + 1, hoja.getSheetName());
	}

	/** «a, b y c». */
	private static String enumerar(List<String> partes) {
		String ultima = partes.getLast();
		return partes.size() == 1 ? ultima : String.join(", ", partes.subList(0, partes.size() - 1)) + " y " + ultima;
	}

	private static void informar(List<String> celdas, java.util.function.Consumer<String> mensaje) {
		if (!celdas.isEmpty()) {
			String primeras = String.join(", ", celdas.subList(0, Math.min(CELDAS_POR_MENSAJE, celdas.size())));
			mensaje.accept(celdas.size() > CELDAS_POR_MENSAJE ? primeras + " y " + (celdas.size() - CELDAS_POR_MENSAJE) + " más" : primeras);
		}
	}

	private void rechazar(Motivo motivo, String mensaje) {
		rechazos.add(new Hallazgo(motivo, mensaje));
	}

	private void avisar(Motivo motivo, String mensaje, String detalle) {
		avisos.add(new Hallazgo(motivo, mensaje, detalle));
	}
}
