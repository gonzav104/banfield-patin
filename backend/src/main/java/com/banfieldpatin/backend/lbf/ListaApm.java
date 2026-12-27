package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.banfieldpatin.backend.lbf.LineasDeTexto.Letra;
import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;
import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.VerificadorLista.Impresion;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/**
 * Lista APM: completa la plantilla oficial con edición selectiva y la entrega solo si {@link VerificadorLista} comprueba que no cambió nada
 * más. Todos juntos, con la categoría abreviada. La plantilla no trae los rótulos de los responsables: se escriben en las tres últimas filas
 * de la tabla. Se imprime con el papel, los márgenes y la escala de la plantilla.
 */
final class ListaApm {

	private static final String FECHA = "dd/mm/yyyy";
	private static final String NUMERO = "0";
	private static final String DELEGADO = "DELEG";
	/** El rótulo se conserva, pero el club no designa a nadie. */
	private static final String SUBDELEGADO = "SUB DELEG";
	private static final String ENTRENADOR = "TECN";

	/** Píxeles útiles de cada columna, medidos con Excel 16. */
	private static final int ANCHO_NOMBRE = 256;
	private static final int ANCHO_CLUB = 91;
	private static final int ANCHO_ENCABEZADO = 600;
	/** Al imprimir, cada renglón ocupa algo más que los 12,75 puntos de la pantalla. */
	private static final double ALTO_LINEA = 14;
	/** Hasta acá el club se achica y sigue legible en un renglón, con unos 8 puntos; si no alcanza, se parte. */
	private static final double ACHIQUE = 1.3;
	/** Con dos cifras el orden ya no entra en su columna. */
	private static final int PRIMER_ORDEN_ANGOSTO = 10;

	private static final int RESPONSABLES = 3;
	/** Los deportistas que acompañan a los responsables en la última página. */
	private static final int DEPORTISTAS_CON_EL_PIE = 3;

	private ListaApm() {
	}

	static byte[] escribir(byte[] original, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		Cambios cambios = cambios(original, mapa, lista, emision);
		byte[] libro = ListaNacional.aplicar(original, cambios);
		VerificadorLista.comprobar(original, libro, cambios);
		return libro;
	}

	/** Todo lo que cambia respecto de la plantilla, y nada más. */
	static Cambios cambios(byte[] original, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		var medidas = MedidasHoja.sinAjustar(original, mapa);
		int primera = mapa.primeraFila();
		int deportistas = lista.participantes().size();
		int agregadas = Math.max(0, deportistas - mapa.capacidad());
		var tabla = new Tabla(mapa.columnas(), primera, ListaNacional.altos(medidas.filas(), mapa.capacidad(), agregadas));
		tabla.fecha(mapa.emision(), emision);
		tabla.encabezado(mapa.evento(), ListaExcel.evento(lista));
		tabla.encabezado(mapa.organizador(), lista.organizador());
		int fila = primera;
		for (ParticipanteLista p : lista.participantes()) {
			tabla.deportista(fila, fila - primera + 1, p, lista.institucion());
			fila++;
		}
		int delegado = mapa.filaDelegado() + agregadas;
		tabla.responsable(delegado, DELEGADO, ListaExcel.responsable(lista, FuncionResponsable.DELEGADO));
		tabla.valores.put(mapa.columnas().funcion() + (delegado + 1), SUBDELEGADO);
		tabla.responsable(mapa.filaTecnico() + agregadas, ENTRENADOR, ListaExcel.responsable(lista, FuncionResponsable.ENTRENADOR));
		// Con lugares vacíos en el medio no hay deportistas que acercar a las firmas.
		int conElPie = RESPONSABLES + (deportistas >= mapa.capacidad() ? DEPORTISTAS_CON_EL_PIE : 0);
		var cortes = Paginas.cortes(medidas.util(), medidas.encabezado(), medidas.titulos(), tabla.altos, medidas.pie(), conElPie).stream()
				.map(i -> primera + i - 1).toList();
		return new Cambios(mapa.hoja(), mapa.ultimaFila(), agregadas, tabla.valores, Map.of(), tabla.reducidas, tabla.partidas, tabla.centradas,
				new Impresion(null, mapa.titulos(), cortes));
	}

	/** Lo que se va escribiendo, y cuánto crece cada fila. */
	private static final class Tabla {

		private final Columnas columnas;
		private final int primera;
		private final List<Double> altos;
		private final Map<String, Object> valores = new LinkedHashMap<>();
		private final Map<String, String> reducidas = new LinkedHashMap<>();
		private final Map<String, Double> partidas = new LinkedHashMap<>();
		private final Set<String> centradas = new LinkedHashSet<>();

		Tabla(Columnas columnas, int primera, List<Double> altos) {
			this.columnas = columnas;
			this.primera = primera;
			this.altos = altos;
		}

		void encabezado(String celda, String valor) {
			valores.put(celda, valor);
			if (LineasDeTexto.contar(valor, ANCHO_ENCABEZADO, Letra.ARIAL_10) > 1) {
				reducidas.put(celda, null);
			}
		}

		void fecha(String celda, LocalDate valor) {
			valores.put(celda, valor);
			reducidas.put(celda, FECHA);
		}

		void deportista(int fila, long orden, ParticipanteLista p, String club) {
			valores.put(columnas.orden() + fila, orden);
			if (orden >= PRIMER_ORDEN_ANGOSTO) {
				reducidas.put(columnas.orden() + fila, null);
			}
			numero(columnas.numero() + fila, p.numeroCorredor());
			valores.put(columnas.categoria() + fila, AbreviaturaApm.codigo(p.categoria(), p.rama(), p.divisional()));
			valores.put(columnas.club() + fila, club);
			fecha(columnas.nacimiento() + fila, p.fechaNacimiento());
			numero(columnas.documento() + fila, p.dni());
			int delClub = LineasDeTexto.contar(club, ANCHO_CLUB, Letra.ARIAL_10);
			if (delClub > 1 && LineasDeTexto.contar(club, (int) (ANCHO_CLUB * ACHIQUE), Letra.ARIAL_10) == 1) {
				reducidas.put(columnas.club() + fila, null);
				delClub = 1;
			}
			nombre(fila, p.apellido(), p.nombre(), Letra.CALIBRI_10, delClub);
		}

		void responsable(int fila, String funcion, ResponsableRespuesta r) {
			valores.put(columnas.funcion() + fila, funcion);
			fecha(columnas.nacimiento() + fila, r.fechaNacimiento());
			numero(columnas.documento() + fila, r.dni());
			nombre(fila, r.apellido(), r.nombre(), Letra.ARIAL_10, 1);
		}

		/** Nombre y club comparten el alto de la fila: manda el que ocupa más renglones. */
		private void nombre(int fila, String apellido, String nombre, Letra letra, int delClub) {
			String completo = ListaExcel.nombreCompleto(apellido, nombre);
			valores.put(columnas.nombre() + fila, completo);
			int delNombre = LineasDeTexto.contar(completo, ANCHO_NOMBRE, letra);
			int renglones = Math.max(delNombre, delClub);
			if (renglones == 1) {
				return;
			}
			double alto = Math.max(renglones * ALTO_LINEA, altos.get(fila - primera));
			altos.set(fila - primera, alto);
			// La plantilla alterna celdas centradas y apoyadas abajo: en una fila alta quedarían a distinta altura.
			for (String columna : List.of(columnas.orden(), columnas.numero(), columnas.nombre(), columnas.categoria(), columnas.club(),
					columnas.nacimiento(), columnas.documento())) {
				centradas.add(columna + fila);
			}
			if (delNombre > 1) {
				partidas.put(columnas.nombre() + fila, alto);
			}
			if (delClub > 1) {
				partidas.put(columnas.club() + fila, alto);
			}
		}

		/** La plantilla trae en estas columnas celdas con formato de fecha o con separador de miles. */
		private void numero(String celda, String valor) {
			if (valor != null) {
				valores.put(celda, ListaExcel.numero(valor));
				reducidas.put(celda, NUMERO);
			}
		}
	}
}
