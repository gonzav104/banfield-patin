package com.banfieldpatin.backend.compartido.bd;

import java.util.Map;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.zaxxer.hikari.HikariDataSource;

/** Cambia de conexión antes de iniciar la transacción que comparten el ORM y JdbcClient. */
public final class ConexionesResolucionAdmin implements AutoCloseable {

	public static final String ROL = "banfield_resolucion_admin";
	private final ThreadLocal<Boolean> dedicada = new ThreadLocal<>();
	private final HikariDataSource comun;
	private final HikariDataSource exclusiva;

	ConexionesResolucionAdmin(HikariDataSource comun, String clave) {
		this.comun = comun;
		if (!clave.isBlank()) {
			exclusiva = new HikariDataSource();
			exclusiva.setJdbcUrl(comun.getJdbcUrl());
			exclusiva.setUsername(ROL);
			exclusiva.setPassword(clave);
			exclusiva.setConnectionInitSql(comun.getConnectionInitSql());
			exclusiva.setPoolName("resolucion-admin");
			exclusiva.setMaximumPoolSize(4);
			exclusiva.setMinimumIdle(0);
			exclusiva.setConnectionTimeout(3000);
		} else {
			exclusiva = null;
		}
	}

	DataSource fuenteDeDatos() {
		var fuente = new AbstractRoutingDataSource() {
			@Override
			protected Object determineCurrentLookupKey() {
				return dedicada.get();
			}
		};
		fuente.setDefaultTargetDataSource(comun);
		fuente.setLenientFallback(false);
		fuente.setTargetDataSources(exclusiva == null ? Map.of() : Map.of(Boolean.TRUE, exclusiva));
		return fuente;
	}

	public <T> T resolver(Supplier<T> transaccion) {
		if (exclusiva == null || dedicada.get() != null || TransactionSynchronizationManager.isActualTransactionActive()
				|| TransactionSynchronizationManager.isSynchronizationActive()) {
			throw noDisponible();
		}
		dedicada.set(Boolean.TRUE);
		try {
			return transaccion.get();
		} catch (CannotCreateTransactionException e) {
			throw noDisponible();
		} finally {
			dedicada.remove();
		}
	}

	public static ExcepcionNegocio noDisponible() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "CONEXION_RESOLUCION_NO_DISPONIBLE",
				"La resolución administrativa no está disponible.");
	}

	@Override
	public void close() {
		comun.close();
		if (exclusiva != null) {
			exclusiva.close();
		}
	}
}
