package com.banfieldpatin.backend.db;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.ConsolidadoAdminService;
import com.banfieldpatin.backend.competencias.ConvocatoriaAdminService;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.lbf.DatosListaAdminService;
import com.banfieldpatin.backend.lbf.FuncionResponsable;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import tools.jackson.databind.json.JsonMapper;

/** Una competencia cerrada con todo lo que pide la lista de buena fe, salvo la plantilla. Ningún dato corresponde a una persona. */
final class ListaExportable {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;

	private ListaExportable() {
	}

	/** {@code origen}: la conexión del sistema. {@code owner}: la que puede preparar datos. */
	static UUID crear(DataSource origen, JdbcClient owner, UsuarioAutenticado admin, UUID temporada, TipoCompetencia tipo, int deportistas) {
		var jdbc = JdbcClient.create(origen);
		var tx = new TransactionTemplate(new DataSourceTransactionManager(origen));
		var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
		var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(3));
		var competencias = new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC());
		var consolidado = new ConsolidadoAdminService(jdbc, auditoria, propiedades);
		var datos = new DatosListaAdminService(jdbc, auditoria, propiedades);
		int anio = owner.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :id").param("id", temporada).query(Integer.class).single();
		int previos = owner.sql("SELECT count(*) FROM gestion_patin.deportista WHERE escuela_id = :e").param("e", admin.escuelaId())
				.query(Integer.class).single();
		var semillas = new DatosDb(owner);
		List<UUID> todos = IntStream.rangeClosed(1, deportistas).mapToObj(i -> {
			UUID id = semillas.deportista(admin.escuelaId(), Integer.toString(40000000 + previos + i), "Nombre", "Apellido" + i);
			owner.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento = :n WHERE id = :id").param("n", LocalDate.of(anio - 12, 5, 1))
					.param("id", id).update();
			owner.sql("""
					INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id, rama, divisional, numero_corredor)
					VALUES (:e, :d, :t, 'Damas', 'Transicion', :n)
					""").param("e", admin.escuelaId()).param("d", id).param("t", temporada).param("n", Integer.toString(previos + i)).update();
			return id;
		}).toList();
		UUID competencia = tx.execute(t -> competencias.crear(admin, new CompetenciaSolicitud(temporada, "Copa", tipo, "San Pedro",
				LocalDate.now().plusDays(30), Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS), null), SIN_DATOS)).id();
		tx.execute(t -> new ConvocatoriaAdminService(jdbc, auditoria, propiedades).convocar(admin, competencia, todos, SIN_DATOS));
		tx.execute(t -> competencias.publicar(admin, competencia, 0, SIN_DATOS));
		for (var fila : tx.execute(t -> consolidado.consolidado(admin, competencia, (EstadoInscripcion) null, false, Pagina.pedir(0, 100)))
				.filas().contenido()) {
			tx.execute(t -> consolidado.responder(admin, competencia, fila.id(),
					new RespuestaAdminSolicitud(RespuestaFamilia.PARTICIPA, "Avisó", Long.parseLong(fila.version())), SIN_DATOS));
		}
		tx.execute(t -> competencias.cerrar(admin, competencia, 1, SIN_DATOS));
		tx.execute(t -> datos.guardarCabecera(admin, competencia, new CabeceraListaSolicitud("Liga de Prueba", null, 0L), SIN_DATOS));
		owner.sql("UPDATE gestion_patin.escuela SET nombre_federativo = 'Club de Prueba' WHERE id = :id").param("id", admin.escuelaId()).update();
		if (!owner.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.lista_responsable WHERE escuela_id = :e)").param("e", admin.escuelaId())
				.query(Boolean.class).single()) {
			for (FuncionResponsable funcion : FuncionResponsable.values()) {
				tx.execute(t -> datos.guardarPredeterminado(admin, funcion,
						new ResponsableSolicitud("Prueba", "Persona", "20111222", LocalDate.of(1990, 1, 1), 0L), SIN_DATOS));
			}
		}
		return competencia;
	}
}
