package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;
import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.VerificadorLista.Impresion;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/**
 * Lista Nacional: completa la plantilla oficial con edición selectiva y la entrega solo si {@link VerificadorLista} comprueba que no
 * cambió nada más. Dónde va cada dato lo dice el {@link MapaPlantilla}, y dónde se corta cada página, {@link MedidasHoja}. Siempre la hoja Intermedia, con todos juntos; la columna de función queda vacía para los deportistas.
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

	/** Los dos responsables y tres deportistas acompañan a las firmas y la certificación. Los renglones vacíos no cuentan. */
	private static final int FILAS_CON_EL_PIE = 5;

	private ListaNacional() {
	}

	static byte[] escribir(byte[] original, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		Cambios cambios = cambios(original, mapa, lista, emision);
		byte[] libro = aplicar(original, cambios);
		VerificadorLista.comprobar(original, libro, cambios);
		return libro;
	}

	/** Todo lo que cambia respecto de la plantilla, y nada más. */
	static Cambios cambios(byte[] original, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		var medidas = MedidasHoja.de(original, mapa);
		var c = mapa.columnas();
		int primera = mapa.primeraFila();
		int filas = Math.max(mapa.capacidad(), lista.participantes().size());
		int agregadas = filas - mapa.capacidad();
		// Entrenador y delegado ocupan las dos filas que siguen al bloque, en el orden de la plantilla.
		int ultima = primera + filas + 1;
		var altos = altos(medidas.filas(), mapa.capacidad(), agregadas);
		var tabla = new Tabla(c, primera, altos);
		tabla.valores.put(mapa.emision(), emision);
		tabla.valores.put(mapa.institucion(), lista.institucion());
		tabla.valores.put(mapa.evento(), ListaExcel.evento(lista));
		tabla.valores.put(mapa.organizador(), lista.organizador());
		if (lista.categoriaEncabezado() != null) {
			tabla.valores.put(mapa.categoria(), lista.categoriaEncabezado());
		}
		for (int i = 0; i < filas; i++) {
			tabla.valores.put(c.orden() + (primera + i), (long) i + 1);
			if (i + 1 >= PRIMER_ORDEN_ANGOSTO) {
				tabla.reducidas.put(c.orden() + (primera + i), null);
			}
		}
		int fila = primera;
		for (ParticipanteLista p : lista.participantes()) {
			tabla.numero(c.numero() + fila, p.numeroCorredor());
			tabla.persona(fila, p.apellido(), p.nombre(), p.fechaNacimiento(), p.dni());
			tabla.valores.put(c.categoria() + fila, ListaExcel.categoria(p));
			fila++;
		}
		tabla.responsable(mapa.filaTecnico() + agregadas, ListaExcel.responsable(lista, FuncionResponsable.ENTRENADOR));
		tabla.responsable(mapa.filaDelegado() + agregadas, ListaExcel.responsable(lista, FuncionResponsable.DELEGADO));
		// La licencia es una fórmula que copia el documento; el modelo no la trae en todas las filas.
		Map<String, String> licencias = new LinkedHashMap<>();
		for (int i = primera; i <= ultima; i++) {
			licencias.put(c.licencia() + i, "+" + c.documento() + i);
		}
		Set<String> centradas = new LinkedHashSet<>();
		for (int i = primera; i < primera + filas; i++) {
			if (tabla.partidas.containsKey(c.nombre() + i)) {
				centradas.add(c.orden() + i);
			}
		}
		var impresos = IntStream.rangeClosed(primera, ultima).mapToObj(i -> tabla.partidas.getOrDefault(c.nombre() + i, altos.get(i - primera))).toList();
		var cortes = Paginas.cortes(medidas.util(), medidas.encabezado(), medidas.titulos(), impresos, medidas.pie(),
				FILAS_CON_EL_PIE + filas - lista.participantes().size()).stream().map(i -> primera + i - 1).toList();
		return new Cambios(mapa.hoja(), mapa.ultimaFila(), agregadas, tabla.valores, licencias, tabla.reducidas, tabla.partidas, centradas,
				new Impresion(MedidasHoja.LATERAL, mapa.titulos(), cortes));
	}

	/** Las filas agregadas entran antes de la última de deportistas y copian la anterior a ella, como en {@link HojaXlsx#ampliar}. */
	private static List<Double> altos(List<Double> originales, int capacidad, int agregadas) {
		List<Double> altos = new ArrayList<>(originales);
		altos.addAll(capacidad - 1, Collections.nCopies(agregadas, originales.get(capacidad - 2)));
		return altos;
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
		cambios.centradas().forEach(hoja::centrar);
		hoja.ajustarAlAncho();
		hoja.margenesLaterales(cambios.impresion().lateral());
		hoja.repetirAlImprimir(cambios.impresion().titulos());
		hoja.cortarDespuesDe(cambios.impresion().cortes());
		hoja.activar();
		return hoja.guardar().escribir();
	}

	/** Lo que se va escribiendo en las filas de la tabla. */
	private static final class Tabla {

		private final Columnas columnas;
		private final int primera;
		private final List<Double> altos;
		private final Map<String, Object> valores = new LinkedHashMap<>();
		private final Map<String, String> reducidas = new LinkedHashMap<>();
		private final Map<String, Double> partidas = new LinkedHashMap<>();

		Tabla(Columnas columnas, int primera, List<Double> altos) {
			this.columnas = columnas;
			this.primera = primera;
			this.altos = altos;
		}

		void responsable(int fila, ResponsableRespuesta r) {
			persona(fila, r.apellido(), r.nombre(), r.fechaNacimiento(), r.dni());
		}

		void persona(int fila, String apellido, String nombre, LocalDate nacimiento, String dni) {
			String completo = (apellido + " " + nombre).strip().replaceAll("\\s+", " ");
			valores.put(columnas.nombre() + fila, completo);
			int lineas = LineasDeTexto.contar(completo, ANCHO_NOMBRE);
			if (lineas > 1) {
				partidas.put(columnas.nombre() + fila, Math.max(lineas * ALTO_LINEA + AIRE, altos.get(fila - primera)));
			}
			valores.put(columnas.nacimiento() + fila, nacimiento);
			reducidas.put(columnas.nacimiento() + fila, NACIMIENTO);
			numero(columnas.documento() + fila, dni);
		}

		/** Número cuando lo es sin perder ceros a la izquierda; si no, texto. */
		void numero(String celda, String valor) {
			if (valor != null) {
				valores.put(celda, valor.matches("[1-9][0-9]{0,14}") ? (Object) Long.valueOf(valor) : valor);
			}
		}
	}
}
