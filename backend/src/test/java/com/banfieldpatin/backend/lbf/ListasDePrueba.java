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

	/** Tres líneas en la columna de nombres. */
	static final String APELLIDO_LARGO = "Fernández de la Muestra y Gómez-Ensayo del Simulacro";
	static final String NOMBRE_LARGO = "María Guadalupe de los Ángeles Inventada";
	/** El máximo que admiten las fichas: 100 y 100. */
	static final String CIEN = "Demostración Maximiliana ".repeat(4).strip() + "a";

	/** Con apellido y nombre propios en el primer deportista, el último y el delegado. */
	static VistaPreviaLista conNombre(int cantidad, String apellido, String nombre) {
		var base = lista(TipoCompetencia.NACIONAL, cantidad);
		var participantes = base.participantes().stream().map(p -> p.numeroCorredor().equals("101")
				|| p.numeroCorredor().equals(Integer.toString(100 + cantidad))
						? new ParticipanteLista(p.convocatoriaId(), apellido, nombre, p.dni(), p.fechaNacimiento(), p.rama(), p.divisional(), p.numeroCorredor(),
								p.categoriaCalculada(), p.categoriaAjustada(), p.categoria(), p.version(), p.advertencias())
						: p).toList();
		var delegado = base.responsables().get(1);
		var responsables = List.of(base.responsables().get(0), new ResponsableRespuesta(delegado.funcion(), delegado.origen(), apellido, nombre,
				delegado.dni(), delegado.fechaNacimiento(), delegado.version()));
		return new VistaPreviaLista(base.competenciaId(), base.formato(), base.temporada(), base.institucion(), base.evento(), base.fechaEvento(),
				base.organizador(), null, responsables, participantes, List.of(), true, "r");
	}

	/** Todos, también los responsables, con un nombre de tres líneas. */
	static VistaPreviaLista todosLargos(int cantidad) {
		return todos(cantidad, APELLIDO_LARGO, NOMBRE_LARGO);
	}

	static VistaPreviaLista todos(int cantidad, String apellido, String nombre) {
		var base = lista(TipoCompetencia.NACIONAL, cantidad);
		return new VistaPreviaLista(base.competenciaId(), base.formato(), base.temporada(), base.institucion(), base.evento(), base.fechaEvento(),
				base.organizador(), null,
				base.responsables().stream().map(r -> new ResponsableRespuesta(r.funcion(), r.origen(), apellido, nombre, r.dni(),
						r.fechaNacimiento(), r.version())).toList(),
				base.participantes().stream().map(p -> new ParticipanteLista(p.convocatoriaId(), apellido, nombre, p.dni(), p.fechaNacimiento(),
						p.rama(), p.divisional(), p.numeroCorredor(), p.categoriaCalculada(), p.categoriaAjustada(), p.categoria(), p.version(),
						p.advertencias())).toList(),
				List.of(), true, "r");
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
