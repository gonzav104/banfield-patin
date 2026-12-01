package com.banfieldpatin.backend.compartido.bd;

import org.springframework.beans.factory.annotation.Value;
import javax.sql.DataSource;

import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.zaxxer.hikari.HikariDataSource;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DataSourceProperties.class)
class FuentesDeDatosConfig {

	@Bean
	ConexionesResolucionAdmin conexiones(DataSourceProperties propiedades, Environment entorno,
			@Value("${banfield.autoservicio.solicitudes.clave-resolucion:}") String clave) {
		var comun = propiedades.initializeDataSourceBuilder().type(HikariDataSource.class).build();
		Binder.get(entorno).bind("spring.datasource.hikari", Bindable.ofInstance(comun));
		return new ConexionesResolucionAdmin(comun, clave);
	}

	@Bean
	DataSource dataSource(ConexionesResolucionAdmin conexiones) {
		return conexiones.fuenteDeDatos();
	}
}
