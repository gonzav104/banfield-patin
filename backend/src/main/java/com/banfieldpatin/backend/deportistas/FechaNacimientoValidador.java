package com.banfieldpatin.backend.deportistas;

import java.time.LocalDate;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class FechaNacimientoValidador implements ConstraintValidator<FechaNacimiento, LocalDate> {

	@Override
	public boolean isValid(LocalDate valor, ConstraintValidatorContext contexto) {
		return valor == null || valor.getYear() >= FechaNacimiento.PRIMER_ANIO;
	}
}
