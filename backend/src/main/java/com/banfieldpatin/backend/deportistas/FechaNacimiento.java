package com.banfieldpatin.backend.deportistas;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Fecha de nacimiento desde el 1/1/1900: antes es un error de tipeo, como 0213 por 2013. Acepta null. Que sea anterior a hoy lo
 * exige {@code @Past}.
 */
@Documented
@Constraint(validatedBy = FechaNacimientoValidador.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface FechaNacimiento {

	int PRIMER_ANIO = 1900;

	String message() default "La fecha de nacimiento debe ser de 1900 o posterior";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};
}
