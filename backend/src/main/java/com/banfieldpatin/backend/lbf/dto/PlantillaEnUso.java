package com.banfieldpatin.backend.lbf.dto;

/** Con qué plantilla salen hoy las listas de una temporada y un tipo de competencia. */
public enum PlantillaEnUso {
	/** La revisión vigente que cargó ADMIN. */
	CARGADA,
	/** La copia que trae el sistema: nunca se activó otra. */
	SISTEMA,
	/** Ninguna: no se pueden generar listas. */
	NINGUNA
}
