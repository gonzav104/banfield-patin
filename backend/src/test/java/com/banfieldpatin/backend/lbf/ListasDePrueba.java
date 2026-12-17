package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/** Listas sintéticas: ningún dato corresponde a una persona. */
final class ListasDePrueba {

	static final LocalDate EMISION = LocalDate.of(2026, 12, 1);

	private ListasDePrueba() {
	}

	static VistaPreviaLista lista(TipoCompetencia formato, int cantidad) {
		var responsables = List.of(
				new ResponsableRespuesta(FuncionResponsable.ENTRENADOR, ResponsableRespuesta.Origen.CLUB, "Entrena",
						"Elsa", "20000001", LocalDate.of(1980, 2, 3), "1"),
				new ResponsableRespuesta(FuncionResponsable.DELEGADO, ResponsableRespuesta.Origen.CLUB, "Delega", "Dora",
						"20000002", LocalDate.of(1981, 4, 5), "1"));
		List<ParticipanteLista> participantes = IntStream.rangeClosed(1, cantidad)
				.mapToObj(i -> new ParticipanteLista(new UUID(0, i), "Apellido" + i, "Nombre", Integer.toString(40000000 + i),
						LocalDate.of(2013, 1, 1).plusDays(i), "Damas", "Transicion", Integer.toString(100 + i),
						CategoriaCompetencia.CUARTA, null, CategoriaCompetencia.CUARTA, "0", List.of()))
				.toList();
		return new VistaPreviaLista(new UUID(1, 1), formato, 2026, "Club de Prueba", "Copa", LocalDate.of(2026, 12, 15),
				"Liga de Prueba", null, responsables, participantes, List.of(), true, "r");
	}
}
