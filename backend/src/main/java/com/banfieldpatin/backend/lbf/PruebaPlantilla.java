package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;
import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.VerificadorLista.Impresion;

/** Completa una plantilla con datos inventados y un deportista más que las filas que trae, para verla antes de activarla. */
final class PruebaPlantilla {

	/** Con dos cifras el orden ya no entra en su columna. */
	private static final int PRIMER_ORDEN_ANGOSTO = 10;
	private static final LocalDate FECHA = LocalDate.of(2000, 1, 1);
	/** Con ocho cifras, como uno real: en una columna angosta se vería en la prueba. */
	private static final long DOCUMENTOS = 90_000_000;
	private static final List<String> DIVISIONALES = List.of("Escuela", "Transición", "Intermedia", "Federados");

	private PruebaPlantilla() {
	}

	/** Pasa por el mismo verificador que una lista real. */
	static byte[] generar(byte[] plantilla, MapaPlantilla mapa, TipoCompetencia tipo) {
		if (tipo == TipoCompetencia.APM) {
			return ListaApm.escribir(plantilla, mapa, listaApm(mapa), FECHA);
		}
		Cambios cambios = cambios(mapa, List.of());
		byte[] libro = ListaNacional.aplicar(plantilla, cambios);
		VerificadorLista.comprobar(plantilla, libro, cambios);
		return libro;
	}

	/** Como {@link #generar}, con un corte de página aunque no haga falta: así se ensaya también esa parte del motor. */
	static Cambios ensayo(byte[] plantilla, MapaPlantilla mapa, TipoCompetencia tipo) {
		var corte = List.of(mapa.primeraFila());
		if (tipo == TipoCompetencia.NACIONAL) {
			return cambios(mapa, corte);
		}
		Cambios c = ListaApm.cambios(plantilla, mapa, listaApm(mapa), FECHA);
		return new Cambios(c.hoja(), c.insercion(), c.agregadas(), c.valores(), c.formulas(), c.reducidas(), c.partidas(), c.centradas(),
				new Impresion(c.impresion().lateral(), c.impresion().titulos(), corte));
	}

	/** Una lista como cualquiera, con categorías variadas y un nombre que ocupa más de un renglón. */
	private static VistaPreviaLista listaApm(MapaPlantilla mapa) {
		int cantidad = mapa.capacidad() + 1;
		var categorias = CategoriaCompetencia.values();
		var participantes = IntStream.range(0, cantidad).mapToObj(i -> {
			var categoria = categorias[i * categorias.length / cantidad];
			return new ParticipanteLista(new UUID(0, i), "Persona", i == 1 ? "de prueba con un nombre largo que ocupa más de un renglón" : "de prueba",
					Long.toString(DOCUMENTOS + i + 1), FECHA, i % 2 == 0 ? "Damas" : "Varones", DIVISIONALES.get(i % DIVISIONALES.size()), Integer.toString(i + 1),
					categoria, null, categoria, "0", List.of());
		}).toList();
		var responsables = List.of(FuncionResponsable.ENTRENADOR, FuncionResponsable.DELEGADO).stream()
				.map(funcion -> new ResponsableRespuesta(funcion, ResponsableRespuesta.Origen.CLUB, "Persona", "de prueba",
						Long.toString(DOCUMENTOS + cantidad + funcion.ordinal() + 1), FECHA, "0")).toList();
		return new VistaPreviaLista(new UUID(0, 0), TipoCompetencia.APM, FECHA.getYear(), "Club de prueba", "Competencia de prueba", FECHA, "Organizador de prueba", null,
				responsables, participantes, List.of(), true, "0");
	}

	/** Todas las celdas que se completan en Nacional. {@code cortes}: filas después de las que termina una página. */
	static Cambios cambios(MapaPlantilla mapa, List<Integer> cortes) {
		var fecha = FECHA;
		var c = mapa.columnas();
		Map<String, Object> valores = new LinkedHashMap<>();
		Map<String, String> licencias = new LinkedHashMap<>();
		Map<String, String> reducidas = new LinkedHashMap<>();
		valores.put(mapa.emision(), fecha);
		List.of(mapa.institucion(), mapa.evento(), mapa.organizador(), mapa.categoria()).forEach(celda -> valores.put(celda, "Dato de prueba"));
		for (int fila = mapa.primeraFila(); fila <= mapa.finDeTabla() + 1; fila++) {
			long orden = fila - mapa.primeraFila() + 1L;
			if (orden <= mapa.capacidad() + 1) {
				valores.put(c.orden() + fila, orden);
				valores.put(c.numero() + fila, orden);
				valores.put(c.categoria() + fila, "Dato de prueba");
				if (orden >= PRIMER_ORDEN_ANGOSTO) {
					reducidas.put(c.orden() + fila, null);
				}
			}
			valores.put(c.nombre() + fila, "Persona de prueba");
			valores.put(c.nacimiento() + fila, fecha);
			valores.put(c.documento() + fila, DOCUMENTOS + orden);
			reducidas.put(c.nacimiento() + fila, "dd/mm/yyyy");
			licencias.put(c.licencia() + fila, "+" + c.documento() + fila);
		}
		return new Cambios(mapa.hoja(), mapa.ultimaFila(), 1, valores, licencias, reducidas, Map.of(), Set.of(),
				new Impresion(0.25, mapa.titulos(), cortes));
	}
}
