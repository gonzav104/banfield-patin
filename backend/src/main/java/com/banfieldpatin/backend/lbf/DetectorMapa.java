package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/**
 * Ubica cada dato de una hoja por sus rótulos. Ante un rótulo que falta, sobra o se repite no elige: lo informa. Cada tipo de lista tiene
 * los suyos y reconoce a su manera las filas de la tabla.
 */
abstract class DetectorMapa {

	private static final String TITULO = "LISTA DE BUENA FE";
	private static final List<String> DIVISIONALES = List.of("ESCUELA", "TRANSICION", "INTERMEDIA", "FEDERADOS");
	static final String EMISION = "FECHA DE EMISION";
	static final String ORGANIZADOR = "ORGANIZADOR";
	static final String CATEGORIA = "CATEGORIA";
	/** Viene completa: se reconoce, pero no se escribe. */
	private static final String DISCIPLINA = "DISCIPLINA";
	static final String NOMBRE = "APELLIDO Y NOMBRE";
	/** El motor copia una fila interior: hacen falta la primera, una del medio y la última. */
	static final int MINIMO_DE_FILAS = 3;
	private static final int MAXIMO_POR_MENSAJE = 12;

	final XSSFSheet hoja;
	final List<CellRangeAddress> combinadas;
	final List<String> problemas = new ArrayList<>();
	/** Los textos de la hoja, normalizados, por fila y columna desde 1. */
	final TreeMap<Integer, TreeMap<Integer, String>> textos = new TreeMap<>();
	final Map<String, String> encabezado = new HashMap<>();
	private final Set<Integer> columnasDelEncabezado = new HashSet<>();
	final Map<String, Integer> columnas = new HashMap<>();
	int titulos;
	private int finDeTabla;
	MapaPlantilla mapa;

	private final List<String> rotulosDelEncabezado;
	private final List<String> rotulosDeColumnas;

	DetectorMapa(XSSFSheet hoja, List<String> rotulosDelEncabezado, List<String> rotulosDeColumnas) {
		this.hoja = hoja;
		this.combinadas = hoja.getMergedRegions();
		this.rotulosDelEncabezado = rotulosDelEncabezado;
		this.rotulosDeColumnas = rotulosDeColumnas;
		textos.putAll(textos(hoja));
	}

	private static TreeMap<Integer, TreeMap<Integer, String>> textos(XSSFSheet hoja) {
		var textos = new TreeMap<Integer, TreeMap<Integer, String>>();
		hoja.forEach(fila -> fila.forEach(celda -> {
			if (celda.getCellType() == CellType.STRING && !Conocido.normalizar(celda.getStringCellValue()).isEmpty()) {
				textos.computeIfAbsent(celda.getRowIndex() + 1, f -> new TreeMap<>()).put(celda.getColumnIndex() + 1,
						Conocido.normalizar(celda.getStringCellValue()));
			}
		}));
		return textos;
	}

	/** Lee la hoja aunque no esté completa: lo que se haya ubicado alcanza para comprobar que venga vacía. */
	static DetectorMapa leer(XSSFSheet hoja, TipoCompetencia tipo) {
		DetectorMapa detector = switch (tipo) {
			case NACIONAL -> new DetectorNacional(hoja);
			case APM -> new DetectorApm(hoja);
		};
		detector.detectar();
		detector.finDeTabla = detector.buscarFinDeTabla();
		return detector;
	}

	/** «LISTA DE BUENA FE - INTERMEDIA»: el título distingue la hoja de carga de la de Federados. */
	static boolean esIntermedia(XSSFSheet hoja) {
		return !titulo(hoja).isEmpty();
	}

	/** «LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS»: una sola hoja para todos. */
	static boolean esApm(XSSFSheet hoja) {
		return textos(hoja).values().stream().flatMap(f -> f.values().stream())
				.anyMatch(t -> t.startsWith(TITULO) && DIVISIONALES.stream().allMatch(t::contains));
	}

	/**
	 * De qué tipo es una hoja titulada «LISTA DE BUENA FE», aunque le falte algo; vacío si no es una lista. Deciden las columnas, que son
	 * otras en cada tipo: el título de APM también nombra a Intermedia. Sin columnas que reconocer, nombrar a más de una divisional es de APM.
	 */
	static Optional<TipoCompetencia> tipoDe(XSSFSheet hoja) {
		var titulos = textos(hoja).values().stream().flatMap(f -> f.values().stream()).filter(t -> t.startsWith(TITULO)).toList();
		if (titulos.isEmpty()) {
			return Optional.empty();
		}
		int deApm = leer(hoja, TipoCompetencia.APM).columnas.size();
		int deNacional = leer(hoja, TipoCompetencia.NACIONAL).columnas.size();
		boolean apm = deApm == deNacional ? titulos.stream().anyMatch(t -> DIVISIONALES.stream().filter(t::contains).count() > 1) : deApm > deNacional;
		return Optional.of(apm ? TipoCompetencia.APM : TipoCompetencia.NACIONAL);
	}

	/** Las celdas con el título de la hoja de carga, de cualquiera de los dos tipos. */
	static List<CellAddress> titulo(XSSFSheet hoja) {
		return textos(hoja).entrySet().stream()
				.flatMap(f -> f.getValue().entrySet().stream().filter(c -> c.getValue().startsWith(TITULO) && c.getValue().contains("INTERMEDIA"))
						.map(c -> new CellAddress(f.getKey() - 1, c.getKey() - 1)))
				.toList();
	}

	boolean tieneTabla() {
		return titulos > 0;
	}

	/** Nulo si hay problemas. */
	MapaPlantilla mapa() {
		return problemas.isEmpty() ? mapa : null;
	}

	List<String> problemas() {
		return problemas;
	}

	private void detectar() {
		String nombre = Conocido.normalizar(NOMBRE);
		var candidatas = textos.entrySet().stream().filter(f -> f.getValue().containsValue(nombre)).map(Map.Entry::getKey).toList();
		if (candidatas.isEmpty()) {
			problemas.add("no tiene la columna «" + NOMBRE + "»");
			return;
		}
		if (candidatas.size() > 1) {
			problemas.add("la columna «" + NOMBRE + "» está repetida");
			return;
		}
		titulos = candidatas.getFirst();
		columnas();
		encabezado();
		filas();
	}

	/** Ubica las filas de la tabla y, si no hubo problemas, arma el mapa. */
	abstract void filas();

	/** La última de los responsables, o hasta donde se reconozca la tabla. */
	abstract int buscarFinDeTabla();

	/** Lo único que la tabla puede traer escrito. */
	abstract boolean permitida(XSSFCell celda);

	private void columnas() {
		Map<String, String> rotulos = rotulos(rotulosDeColumnas);
		List<String> desconocidas = new ArrayList<>();
		textos.get(titulos).forEach((columna, texto) -> {
			String rotulo = rotulos.get(texto);
			if (rotulo == null) {
				desconocidas.add(referencia(titulos, columna));
			}
			else if (columnas.putIfAbsent(rotulo, columna) != null) {
				problemas.add("la columna «" + rotulo + "» está repetida");
			}
		});
		desconocidas(desconocidas, "columnas");
		rotulosDeColumnas.stream().filter(r -> !columnas.containsKey(r)).forEach(r -> problemas.add("Falta la columna «" + r + "»"));
	}

	/** El dato va a la derecha de su rótulo. */
	private void encabezado() {
		Map<String, String> rotulos = rotulos(rotulosDelEncabezado);
		String disciplina = Conocido.normalizar(DISCIPLINA);
		List<String> desconocidas = new ArrayList<>();
		int primera = 0;
		int columna = 0;
		for (var fila : textos.headMap(titulos).entrySet()) {
			for (var celda : fila.getValue().entrySet()) {
				String rotulo = rotulos.get(celda.getValue());
				if (rotulo == null && !celda.getValue().equals(disciplina)) {
					// Debajo del primer rótulo, en su columna, solo puede haber otros rótulos.
					if (primera > 0 && celda.getKey() == columna) {
						desconocidas.add(referencia(fila.getKey(), columna));
					}
					continue;
				}
				if (primera == 0) {
					primera = fila.getKey();
					columna = celda.getKey();
				}
				if (rotulo != null) {
					var dato = new CellAddress(fila.getKey() - 1, finDeCombinada(fila.getKey(), celda.getKey()));
					if (encabezado.putIfAbsent(rotulo, dato.formatAsString()) != null) {
						problemas.add("el rótulo «" + rotulo + "» está repetido");
					}
					else {
						ubicado(rotulo, dato);
					}
				}
			}
		}
		desconocidas(desconocidas, "rótulos");
		rotulosDelEncabezado.stream().filter(r -> !encabezado.containsKey(r)).forEach(r -> problemas.add("Falta el rótulo «" + r + "»"));
	}

	/** Escribir una celda antes o después de la que Excel muestra taparía el rótulo o dejaría el dato fuera del recuadro. */
	private void ubicado(String rotulo, CellAddress dato) {
		boolean dentroDeOtra = combinadas.stream().anyMatch(r -> r.isInRange(dato) && (r.getFirstRow() != dato.getRow() || r.getFirstColumn() != dato.getColumn()));
		boolean combinada = combinadas.stream().anyMatch(r -> r.isInRange(dato));
		// Un rótulo sin combinar que no entra en su columna sigue por encima de las de al lado.
		boolean desborda = !combinada && hoja.getColumnWidth(dato.getColumn() - 1) / 256 < Conocido.normalizar(rotulo).length()
				&& combinadas.stream().noneMatch(r -> r.isInRange(dato.getRow(), dato.getColumn() - 1));
		boolean hayOtra = !combinada && combinadas.stream().anyMatch(r -> r.containsRow(dato.getRow()) && r.getFirstColumn() > dato.getColumn());
		columnasDelEncabezado.add(dato.getColumn() + 1);
		if (dentroDeOtra || hayOtra || desborda || columnasDelEncabezado.size() > 1) {
			problemas.add("no se puede ubicar el dato de «" + rotulo + "»: su celda tiene que empezar justo donde termina el rótulo, alineada con las demás");
		}
	}

	private void desconocidas(List<String> celdas, String que) {
		if (!celdas.isEmpty()) {
			String primeras = String.join(", ", celdas.subList(0, Math.min(MAXIMO_POR_MENSAJE, celdas.size())));
			problemas.add("tiene " + que + " que el sistema no conoce en " + primeras + (celdas.size() > MAXIMO_POR_MENSAJE ? " y otras " + (celdas.size() - MAXIMO_POR_MENSAJE) : ""));
		}
	}

	// Lo que tiene que venir vacío

	/** Si la celda es del encabezado o de una fila de la tabla. */
	boolean esDeDatos(XSSFCell celda) {
		int fila = celda.getRowIndex() + 1;
		return encabezado.containsValue(celda.getReference()) || fila > titulos && fila <= finDeTabla;
	}

	/** La columna del documento, si se encontró. */
	abstract Integer documento();

	/** La licencia copia el documento de su fila. */
	boolean copiaElDocumento(XSSFCell celda) {
		Integer documento = documento();
		return documento == null || celda.getCellFormula().replaceAll("[+$ ]", "").equals(referencia(celda.getRowIndex() + 1, documento));
	}

	Set<Integer> columnasDeDatos() {
		Set<Integer> todas = new TreeSet<>(columnas.values());
		todas.addAll(columnasDelEncabezado);
		if (mapa != null) {
			todas.add(FormulaXlsx.columna(mapa.columnas().orden()));
		}
		return todas;
	}

	Set<Integer> filasDeDatos() {
		Set<Integer> todas = new TreeSet<>();
		encabezado.values().forEach(c -> todas.add(new CellAddress(c).getRow() + 1));
		IntStream.rangeClosed(titulos, finDeTabla).filter(f -> f > 0).forEach(todas::add);
		return todas;
	}

	// Utilidades

	String columna(String rotulo) {
		return letras(columnas.get(rotulo));
	}

	static Map<String, String> rotulos(List<String> rotulos) {
		return rotulos.stream().collect(Collectors.toMap(Conocido::normalizar, r -> r));
	}

	private int finDeCombinada(int fila, int columna) {
		return combinadas.stream().filter(r -> r.isInRange(fila - 1, columna - 1)).mapToInt(r -> r.getLastColumn() + 1).findFirst().orElse(columna);
	}

	XSSFCell celda(int fila, int columna) {
		var f = hoja.getRow(fila - 1);
		return f == null ? null : f.getCell(columna - 1);
	}

	static boolean esNumero(Cell celda, int esperado) {
		return celda.getCellType() == CellType.NUMERIC && celda.getNumericCellValue() == esperado;
	}

	static String letras(int columna) {
		return CellReference.convertNumToColString(columna - 1);
	}

	static String referencia(int fila, int columna) {
		return letras(columna) + fila;
	}
}
