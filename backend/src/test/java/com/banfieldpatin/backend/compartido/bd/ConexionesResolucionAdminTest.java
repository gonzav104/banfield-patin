package com.banfieldpatin.backend.compartido.bd;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.zaxxer.hikari.HikariDataSource;

/** M15: el pool exclusivo de resolución usa la misma inicialización de sesión (zona horaria) que el común. */
class ConexionesResolucionAdminTest {

	@Test
	void elPoolExclusivoHeredaLaInicializacionDeSesion() {
		var comun = new HikariDataSource();
		comun.setJdbcUrl("jdbc:postgresql://localhost:5432/no_se_conecta_test");
		comun.setConnectionInitSql("SET TIME ZONE 'America/Argentina/Buenos_Aires'");
		try (var conexiones = new ConexionesResolucionAdmin(comun, "clave-ficticia")) {
			var exclusiva = (HikariDataSource) ReflectionTestUtils.getField(conexiones, "exclusiva");
			assertThat(exclusiva.getConnectionInitSql()).isEqualTo(comun.getConnectionInitSql());
		}
	}
}
