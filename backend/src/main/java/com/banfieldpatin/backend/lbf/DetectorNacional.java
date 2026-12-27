package com.banfieldpatin.backend.lbf;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;

/** La hoja Intermedia de Nacional: numera a los deportistas y nombra a los dos responsables. */
final class DetectorNacional extends DetectorMapa {

	private static final String INSTITUCION = "INSTITUCION PARTICIPANTE";
	private static final String EVENTO = "EVENTO Y FECHA REALIZACION";

	private static final String LICENCIA = "LICENCIA Nº";
	private static final String NUMERO = "Nº";
	private static final String FUNCION = "FUNCION";
	private static final String NACIMIENTO = "F. NAC.";
	private static final String DOCUMENTO = "DNI";

	private static final String TECNICO = "TECNICO/A";
	private static final String DELEGADO = "DELEGADO/A";

	private final Map<String, Integer> responsables = new LinkedHashMap<>();

	DetectorNacional(XSSFSheet hoja) {
		super(hoja, List.of(EMISION, INSTITUCION, EVENTO, ORGANIZADOR, CATEGORIA),
				List.of(LICENCIA, NUMERO, FUNCION, NOMBRE, NACIMIENTO, DOCUMENTO, CATEGORIA));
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

	@Override
	void filas() {
		responsables();
		if (responsables.size() != 2) {
			return;
		}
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

	@Override
	int buscarFinDeTabla() {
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
	@Override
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

	@Override
	Integer documento() {
		return columnas.get(DOCUMENTO);
	}
}
