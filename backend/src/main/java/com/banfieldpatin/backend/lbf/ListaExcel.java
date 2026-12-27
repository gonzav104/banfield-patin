package com.banfieldpatin.backend.lbf;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/**
 * Escribe una lista exportable sobre una copia de la plantilla oficial de su formato. Los datos entran como valores
 * literales, nunca como fórmulas; si no caben, el bloque de deportistas crece y todo lo que sigue se desplaza. Cada formato tiene su
 * escritor: {@link ListaApm} y {@link ListaNacional}.
 */
final class ListaExcel {

	private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private ListaExcel() {
	}

	static byte[] escribir(VistaPreviaLista lista, LocalDate emision) throws IOException {
		if (!lista.exportable()) {
			throw new IllegalArgumentException("La lista tiene datos faltantes.");
		}
		var plantilla = PlantillaAnual.para(lista.temporada(), lista.formato());
		return switch (lista.formato()) {
			case APM -> ListaApm.escribir(plantilla.abrir(), plantilla.mapa, lista, emision);
			case NACIONAL -> ListaNacional.escribir(plantilla.abrir(), plantilla.mapa, lista, emision);
		};
	}

	/** Sobre una plantilla cargada por ADMIN. */
	static byte[] escribir(byte[] plantilla, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		if (!lista.exportable()) {
			throw new IllegalArgumentException("La lista tiene datos faltantes.");
		}
		return switch (lista.formato()) {
			// La carga de plantillas APM todavía no está habilitada.
			case APM -> throw new PlantillaNoCompatibleException("El sistema todavía no completa plantillas APM.");
			case NACIONAL -> ListaNacional.escribir(plantilla, mapa, lista, emision);
		};
	}

	static String evento(VistaPreviaLista lista) {
		return lista.evento() + " - " + FECHA.format(lista.fechaEvento());
	}

	static String categoria(ParticipanteLista p) {
		return p.categoria().nombre() + " " + p.rama() + " " + p.divisional();
	}

	static ResponsableRespuesta responsable(VistaPreviaLista lista, FuncionResponsable funcion) {
		return lista.responsables().stream().filter(r -> r.funcion() == funcion).findFirst().orElseThrow();
	}

	static String nombreCompleto(String apellido, String nombre) {
		return (apellido + " " + nombre).strip().replaceAll("\\s+", " ");
	}

	/** Número cuando lo es sin perder ceros a la izquierda; si no, texto. */
	static Object numero(String valor) {
		return valor.matches("[1-9][0-9]{0,14}") ? (Object) Long.valueOf(valor) : valor;
	}
}
