package com.banfieldpatin.backend.compartido;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;

/**
 * M15: las validaciones de fecha de los pedidos usan el día de Argentina aunque la JVM esté en UTC. Los instantes son
 * anteriores a la fecha real para que un reloj de sistema no pueda hacer pasar la prueba por casualidad.
 */
class RelojConfigTest {

	record Fechas(@Past LocalDate pasada, @PastOrPresent LocalDate pasadaOActual) {
	}

	private TimeZone original;

	@BeforeEach
	void servidorEnUtc() {
		original = TimeZone.getDefault();
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	@AfterEach
	void restaurar() {
		TimeZone.setDefault(original);
	}

	@ParameterizedTest(name = "{0}: en Argentina todavía es {1}")
	@CsvSource({
			"2020-03-15T00:00:00Z, 2020-03-14", // día, 21:00
			"2020-05-01T02:59:59Z, 2020-04-30", // mes, 23:59:59
			"2020-01-01T00:30:00Z, 2019-12-31", // año y temporada
			"2020-02-29T01:00:00Z, 2020-02-28", // bisiesto
			"2020-03-15T03:00:00Z, 2020-03-15" }) // medianoche argentina: ya cambió
	void elDiaDeLasValidacionesEsElDeArgentina(String instante, LocalDate hoy) {
		new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
				.withUserConfiguration(RelojConfig.class)
				.withBean("relojFijo", Clock.class, () -> Clock.fixed(Instant.parse(instante), ZoneOffset.UTC),
						definicion -> definicion.setPrimary(true))
				.run(contexto -> {
					Validator validador = contexto.getBean(Validator.class);
					assertThat(validador.validate(new Fechas(hoy.minusDays(1), hoy))).isEmpty();
					assertThat(validador.validate(new Fechas(hoy, hoy.plusDays(1))))
							.extracting(v -> v.getPropertyPath().toString())
							.containsExactlyInAnyOrder("pasada", "pasadaOActual");
				});
	}
}
