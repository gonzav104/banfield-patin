package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.VerificadorLista.Impresion;

/** Completa una plantilla con datos inventados y un deportista más que las filas que trae, para verla antes de activarla. */
final class PruebaPlantilla {

	/** Con dos cifras el orden ya no entra en su columna. */
	private static final int PRIMER_ORDEN_ANGOSTO = 10;

	private PruebaPlantilla() {
	}

	/** Pasa por el mismo verificador que una lista real. */
	static byte[] generar(byte[] plantilla, MapaPlantilla mapa) {
		Cambios cambios = cambios(mapa, List.of());
		byte[] libro = ListaNacional.aplicar(plantilla, cambios);
		VerificadorLista.comprobar(plantilla, libro, cambios);
		return libro;
	}

	/** Todas las celdas que se completan. {@code cortes}: filas después de las que termina una página. */
	static Cambios cambios(MapaPlantilla mapa, List<Integer> cortes) {
		var fecha = LocalDate.of(2000, 1, 1);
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
			// Con ocho cifras, como uno real: en una columna angosta se vería en la prueba.
			valores.put(c.documento() + fila, 90_000_000 + orden);
			reducidas.put(c.nacimiento() + fila, "dd/mm/yyyy");
			licencias.put(c.licencia() + fila, "+" + c.documento() + fila);
		}
		return new Cambios(mapa.hoja(), mapa.ultimaFila(), 1, valores, licencias, reducidas, Map.of(), Set.of(),
				new Impresion(0.25, mapa.titulos(), cortes));
	}
}
