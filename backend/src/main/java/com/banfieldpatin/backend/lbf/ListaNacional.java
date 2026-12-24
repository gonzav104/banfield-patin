package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/**
 * Lista Nacional: completa la plantilla oficial con edición selectiva y la entrega solo si {@link VerificadorLista} comprueba que no
 * cambió nada más. Siempre la hoja Intermedia, con todos juntos; la columna de función queda vacía para los deportistas.
 */
final class ListaNacional {

	/** La plantilla trae mes/día/año con dos cifras; la lista se presenta día primero y con el año completo. */
	private static final String NACIMIENTO = "dd/mm/yyyy";
	/** Con dos cifras el orden ya no entra en su columna. */
	private static final int PRIMER_ORDEN_ANGOSTO = 10;

	/** Píxeles útiles de la columna de nombres, medidos con Excel 16. */
	private static final int ANCHO_NOMBRE = 293;
	private static final double ALTO_LINEA = 15;
	/** Lo que la fila de la plantilla deja libre alrededor de su única línea. */
	private static final double AIRE = 1.5;

	private ListaNacional() {
	}

	static byte[] escribir(byte[] original, PlantillaAnual plantilla, VistaPreviaLista lista, LocalDate emision) {
		Cambios cambios = cambios(plantilla, lista, emision);
		byte[] libro = aplicar(original, cambios);
		VerificadorLista.comprobar(original, libro, cambios);
		return libro;
	}

	/** Todo lo que cambia respecto de la plantilla, y nada más. */
	static Cambios cambios(PlantillaAnual plantilla, VistaPreviaLista lista, LocalDate emision) {
		Map<String, Object> valores = new LinkedHashMap<>();
		Map<String, String> licencias = new LinkedHashMap<>();
		Map<String, String> reducidas = new LinkedHashMap<>();
		Map<String, Double> partidas = new LinkedHashMap<>();
		valores.put("E6", emision);
		valores.put("E7", lista.institucion());
		valores.put("E8", ListaExcel.evento(lista));
		valores.put("E9", lista.organizador());
		if (lista.categoriaEncabezado() != null) {
			valores.put("E11", lista.categoriaEncabezado());
		}
		int primera = plantilla.primeraFila;
		int filas = Math.max(plantilla.capacidadInicial, lista.participantes().size());
		for (int i = 0; i < filas; i++) {
			valores.put("A" + (primera + i), (long) i + 1);
			if (i + 1 >= PRIMER_ORDEN_ANGOSTO) {
				reducidas.put("A" + (primera + i), null);
			}
		}
		int fila = primera;
		for (ParticipanteLista p : lista.participantes()) {
			numero(valores, "C" + fila, p.numeroCorredor());
			persona(valores, reducidas, partidas, fila, p.apellido(), p.nombre(), p.fechaNacimiento(), p.dni());
			valores.put("H" + fila, ListaExcel.categoria(p));
			fila++;
		}
		// Entrenador y delegado ocupan las dos filas que siguen al bloque.
		int tecnico = primera + filas;
		responsable(valores, reducidas, partidas, tecnico, ListaExcel.responsable(lista, FuncionResponsable.ENTRENADOR));
		responsable(valores, reducidas, partidas, tecnico + 1, ListaExcel.responsable(lista, FuncionResponsable.DELEGADO));
		// La licencia es una fórmula que copia el documento; el modelo no la trae en todas las filas.
		for (int i = primera; i <= tecnico + 1; i++) {
			licencias.put("B" + i, "+G" + i);
		}
		return new Cambios(plantilla.hoja, primera + plantilla.capacidadInicial - 1, filas - plantilla.capacidadInicial, valores, licencias, reducidas, partidas, true);
	}

	static byte[] aplicar(byte[] original, Cambios cambios) {
		var hoja = HojaXlsx.abrir(PaqueteXlsx.leer(original), cambios.hoja());
		// Alcanza con las dos filas anteriores a la última para que haya una interior que copiar.
		hoja.ampliar(cambios.insercion() - 2, cambios.insercion(), cambios.agregadas());
		cambios.valores().forEach((celda, valor) -> {
			switch (valor) {
				case LocalDate fecha -> hoja.fecha(celda, fecha);
				case Long numero -> hoja.numero(celda, numero);
				default -> hoja.texto(celda, (String) valor);
			}
		});
		cambios.formulas().forEach((celda, formula) -> {
			Object resultado = cambios.valores().getOrDefault(formula.substring(1), 0L);
			if (hoja.tieneFormula(celda)) {
				hoja.resultado(celda, resultado);
			}
			else {
				hoja.formula(celda, formula, resultado);
			}
		});
		cambios.reducidas().forEach(hoja::reducir);
		cambios.partidas().forEach(hoja::partir);
		if (cambios.ajustada()) {
			hoja.ajustarAlAncho();
		}
		hoja.activar();
		return hoja.guardar().escribir();
	}

	private static void responsable(Map<String, Object> valores, Map<String, String> reducidas, Map<String, Double> partidas, int fila,
			ResponsableRespuesta r) {
		persona(valores, reducidas, partidas, fila, r.apellido(), r.nombre(), r.fechaNacimiento(), r.dni());
	}

	private static void persona(Map<String, Object> valores, Map<String, String> reducidas, Map<String, Double> partidas, int fila,
			String apellido, String nombre, LocalDate nacimiento, String dni) {
		String completo = (apellido + " " + nombre).strip().replaceAll("\\s+", " ");
		valores.put("E" + fila, completo);
		int lineas = LineasDeTexto.contar(completo, ANCHO_NOMBRE);
		if (lineas > 1) {
			partidas.put("E" + fila, lineas * ALTO_LINEA + AIRE);
		}
		valores.put("F" + fila, nacimiento);
		reducidas.put("F" + fila, NACIMIENTO);
		numero(valores, "G" + fila, dni);
	}

	/** Número cuando lo es sin perder ceros a la izquierda; si no, texto. */
	private static void numero(Map<String, Object> valores, String celda, String valor) {
		if (valor != null) {
			valores.put(celda, valor.matches("[1-9][0-9]{0,14}") ? (Object) Long.valueOf(valor) : valor);
		}
	}
}
