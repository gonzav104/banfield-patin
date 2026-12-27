package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;

/**
 * Ubica cada dato de una hoja Nacional por sus rótulos. Ante un rótulo que falta, sobra o se repite no elige: lo informa. APM se agrega
 * cuando llegue su modelo oficial en blanco.
 */
final class DetectorMapa {

	private static final String EMISION = "FECHA DE EMISION";
	private static final String INSTITUCION = "INSTITUCION PARTICIPANTE";
	private static final String EVENTO = "EVENTO Y FECHA REALIZACION";
	private static final String ORGANIZADOR = "ORGANIZADOR";
	private static final String CATEGORIA = "CATEGORIA";
	/** Viene completa: se reconoce, pero no se escribe. */
	private static final String DISCIPLINA = "DISCIPLINA";
	private static final List<String> ENCABEZADO = List.of(EMISION, INSTITUCION, EVENTO, ORGANIZADOR, CATEGORIA);

	private static final String LICENCIA = "LICENCIA Nº";
	private static final String NUMERO = "Nº";
	private static final String FUNCION = "FUNCION";
	private static final String NOMBRE = "APELLIDO Y NOMBRE";
	private static final String NACIMIENTO = "F. NAC.";
	private static final String DOCUMENTO = "DNI";
	private static final List<String> COLUMNAS = List.of(LICENCIA, NUMERO, FUNCION, NOMBRE, NACIMIENTO, DOCUMENTO, CATEGORIA);

	private static final String TECNICO = "TECNICO/A";
	private static final String DELEGADO = "DELEGADO/A";
	/** El motor copia una fila interior: hacen falta la primera, una del medio y la última. */
	private static final int MINIMO_DE_FILAS = 3;
	private static final int MAXIMO_POR_MENSAJE = 12;

	private final XSSFSheet hoja;
	private final List<CellRangeAddress> combinadas;
	private final List<String> problemas = new ArrayList<>();
	/** Los textos de la hoja, normalizados, por fila y columna desde 1. */
	private final TreeMap<Integer, TreeMap<Integer, String>> textos = new TreeMap<>();
	private final Map<String, String> encabezado = new HashMap<>();
	private final Set<Integer> columnasDelEncabezado = new HashSet<>();
	private final Map<String, Integer> columnas = new HashMap<>();
	private final Map<String, Integer> responsables = new LinkedHashMap<>();
	private int titulos;
	private int finDeTabla;
	private MapaPlantilla mapa;

	private DetectorMapa(XSSFSheet hoja) {
		this.hoja = hoja;
		this.combinadas = hoja.getMergedRegions();
		hoja.forEach(fila -> fila.forEach(celda -> {
			if (celda.getCellType() == CellType.STRING && !Conocido.normalizar(celda.getStringCellValue()).isEmpty()) {
				textos.computeIfAbsent(celda.getRowIndex() + 1, f -> new TreeMap<>()).put(celda.getColumnIndex() + 1,
						Conocido.normalizar(celda.getStringCellValue()));
			}
		}));
	}

	/** Lee la hoja aunque no esté completa: lo que se haya ubicado alcanza para comprobar que venga vacía. */
	static DetectorMapa leer(XSSFSheet hoja) {
		var detector = new DetectorMapa(hoja);
		detector.detectar();
		detector.finDeTabla = detector.buscarFinDeTabla();
		return detector;
	}

	/** «LISTA DE BUENA FE - INTERMEDIA»: el título distingue la hoja de carga de la de Federados. */
	static boolean esIntermedia(XSSFSheet hoja) {
		return !titulo(hoja).isEmpty();
	}

	/** Las celdas con ese título. */
	static List<CellAddress> titulo(XSSFSheet hoja) {
		return new DetectorMapa(hoja).textos.entrySet().stream()
				.flatMap(f -> f.getValue().entrySet().stream().filter(c -> c.getValue().startsWith("LISTA DE BUENA FE") && c.getValue().contains("INTERMEDIA"))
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
		responsables();
		if (responsables.size() == 2) {
			filas();
		}
	}

	private void columnas() {
		Map<String, String> rotulos = rotulos(COLUMNAS);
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
		COLUMNAS.stream().filter(r -> !columnas.containsKey(r)).forEach(r -> problemas.add("Falta la columna «" + r + "»"));
	}

	/** El dato va a la derecha de su rótulo. */
	private void encabezado() {
		Map<String, String> rotulos = rotulos(ENCABEZADO);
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
		ENCABEZADO.stream().filter(r -> !encabezado.containsKey(r)).forEach(r -> problemas.add("Falta el rótulo «" + r + "»"));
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

	private void responsables() {
		Map<String, String> rotulos = rotulos(List.of(TECNICO, DELEGADO));
		Integer funcion = columnas.get(FUNCION);
		textos.tailMap(titulos, false).forEach((fila, celdas) -> {
			String rotulo = funcion == null ? null : rotulos.get(celdas.getOrDefault(funcion, ""));
			if (rotulo != null && responsables.putIfAbsent(rotulo, fila) != null) {
				problemas.add("el rótulo «" + rotulo + "» está repetido");
			}
		});
		if (funcion != null) {
			rotulos.values().stream().filter(r -> !responsables.containsKey(r)).sorted().forEach(r -> problemas.add("Falta el rótulo «" + r + "»"));
		}
	}

	private void filas() {
		int primera = titulos + 1;
		int tecnico = responsables.get(TECNICO);
		int delegado = responsables.get(DELEGADO);
		int capacidad = Math.min(tecnico, delegado) - primera;
		if (Math.abs(tecnico - delegado) != 1) {
			problemas.add("el técnico y el delegado tienen que ocupar las dos filas seguidas a los deportistas");
		}
		if (capacidad < MINIMO_DE_FILAS) {
			problemas.add("la tabla tiene que traer al menos tres filas de deportistas");
			return;
		}
		int ultima = Math.max(hoja.getRow(primera - 1) == null ? 0 : hoja.getRow(primera - 1).getLastCellNum(), 0);
		var numeradas = IntStream.rangeClosed(1, ultima).filter(c -> !columnas.containsValue(c))
				.filter(c -> IntStream.range(0, capacidad).allMatch(i -> esNumero(primera + i, c, i + 1))).boxed().toList();
		if (numeradas.size() != 1) {
			problemas.add("las filas de deportistas no están numeradas desde el 1 en una sola columna sin rótulo");
			return;
		}
		if (problemas.isEmpty()) {
			mapa = new MapaPlantilla(hoja.getSheetName(), encabezado.get(EMISION), encabezado.get(INSTITUCION), encabezado.get(EVENTO),
					encabezado.get(ORGANIZADOR), encabezado.get(CATEGORIA), titulos, primera, capacidad, tecnico, delegado,
					new Columnas(letras(numeradas.getFirst()), columna(LICENCIA), columna(NUMERO), columna(FUNCION), columna(NOMBRE), columna(NACIMIENTO),
							columna(DOCUMENTO), columna(CATEGORIA), null));
		}
	}

	private boolean esNumero(int fila, int columna, int esperado) {
		var celda = celda(fila, columna);
		return celda != null && esNumero(celda, esperado);
	}

	private static boolean esNumero(Cell celda, int esperado) {
		return celda.getCellType() == CellType.NUMERIC && celda.getNumericCellValue() == esperado;
	}

	// Lo que tiene que venir vacío

	/** Si la celda es del encabezado o de una fila de la tabla. */
	boolean esDeDatos(XSSFCell celda) {
		int fila = celda.getRowIndex() + 1;
		return encabezado.containsValue(celda.getReference()) || fila > titulos && fila <= finDeTabla;
	}

	private int buscarFinDeTabla() {
		int ultimo = responsables.values().stream().mapToInt(f -> f).max().orElse(titulos);
		return responsables.size() == 2 ? ultimo : Math.max(ultimo, finDeLoNumerado());
	}

	/** Sin los dos rótulos, la tabla llega hasta donde sigue la numeración, más las dos filas de los responsables. */
	private int finDeLoNumerado() {
		int fila = titulos + 1;
		while (estaNumerada(fila)) {
			fila++;
		}
		return fila == titulos + 1 ? titulos : fila + 1;
	}

	private boolean estaNumerada(int fila) {
		var contenido = hoja.getRow(fila - 1);
		// Solo las celdas que existen: una fila puede tener una sola, en la última columna.
		return contenido != null && StreamSupport.stream(contenido.spliterator(), false)
				.anyMatch(c -> !columnas.containsValue(c.getColumnIndex() + 1) && esNumero(c, fila - titulos));
	}

	/** Orden, función de los responsables y licencia: lo único que la tabla trae escrito. */
	boolean permitida(XSSFCell celda) {
		int fila = celda.getRowIndex() + 1;
		int columna = celda.getColumnIndex() + 1;
		return switch (celda.getCellType()) {
			// Un responsable numerado repetiría el orden de un deportista cuando hay más que filas.
			case NUMERIC -> !columnas.containsValue(columna) && !responsables.containsValue(fila) && celda.getNumericCellValue() == fila - titulos;
			case STRING -> Integer.valueOf(columna).equals(columnas.get(FUNCION)) && responsables.containsValue(fila);
			case FORMULA -> Integer.valueOf(columna).equals(columnas.get(LICENCIA));
			default -> false;
		};
	}

	/** La licencia copia el documento de su fila. */
	boolean copiaElDocumento(XSSFCell celda) {
		Integer documento = columnas.get(DOCUMENTO);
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

	private String columna(String rotulo) {
		return letras(columnas.get(rotulo));
	}

	private static Map<String, String> rotulos(List<String> rotulos) {
		return rotulos.stream().collect(Collectors.toMap(Conocido::normalizar, r -> r));
	}

	private int finDeCombinada(int fila, int columna) {
		return combinadas.stream().filter(r -> r.isInRange(fila - 1, columna - 1)).mapToInt(r -> r.getLastColumn() + 1).findFirst().orElse(columna);
	}

	private XSSFCell celda(int fila, int columna) {
		var f = hoja.getRow(fila - 1);
		return f == null ? null : f.getCell(columna - 1);
	}

	static String letras(int columna) {
		return CellReference.convertNumToColString(columna - 1);
	}

	private static String referencia(int fila, int columna) {
		return letras(columna) + fila;
	}
}
