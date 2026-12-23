package com.banfieldpatin.backend.deportistas.dto;

import java.util.UUID;

import com.banfieldpatin.backend.deportistas.Deportista;
import com.banfieldpatin.backend.deportistas.EnmascaradoDni;

/**
 * Fila del listado administrativo de deportistas. Sin escuelaId y con el DNI ENMASCARADO (O8): jamas el completo, que solo
 * viaja en el detalle individual ({@link DeportistaDetalle}), igual que la fecha de nacimiento. Los cuatro ultimos campos
 * son nulos si no se pidieron los estados; pedidos, {@code deportivo} es nulo sin datos en la temporada;
 * {@code estadoDni}, {@code apto} y {@code empadronamiento} son nulos con su modulo apagado, y los dos ultimos tambien
 * sin temporada.
 */
public record DeportistaResumen(UUID id, String nombre, String apellido, String dniEnmascarado, boolean activo,
		DeporteDeTemporada deportivo, String estadoDni, String apto, String empadronamiento) {

	/** Datos deportivos de la temporada aplicada. */
	public record DeporteDeTemporada(String categoria, String rama, String divisional, String numeroCorredor) {
	}

	public static DeportistaResumen de(Deportista d) {
		return new DeportistaResumen(d.getId(), d.getNombre(), d.getApellido(), EnmascaradoDni.de(d.getDni()),
				d.isActivo(), null, null, null, null);
	}

	public DeportistaResumen conEstados(DeporteDeTemporada deporte, String dni, String aptoFisico, String tramite) {
		return new DeportistaResumen(id, nombre, apellido, dniEnmascarado, activo, deporte, dni, aptoFisico,
				tramite);
	}

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "DeportistaResumen[id=" + id + "]";
	}
}
