package com.banfieldpatin.backend.compartido;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RelojConfig {

	@Bean
	Clock reloj() {
		return Clock.systemUTC();
	}

	/** M15: {@code @Past} y {@code @PastOrPresent} comparan con el día de Argentina, no con el de la zona de la JVM. */
	@Bean
	ValidationConfigurationCustomizer diaDeArgentinaEnValidaciones(Clock reloj) {
		return configuracion -> configuracion.clockProvider(() -> reloj.withZone(ZoneId.of("America/Argentina/Buenos_Aires")));
	}
}
