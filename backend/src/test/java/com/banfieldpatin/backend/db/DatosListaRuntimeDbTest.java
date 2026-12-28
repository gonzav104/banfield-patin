package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.lbf.DatosListaAdminService;
import com.banfieldpatin.backend.lbf.FuncionResponsable;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.DatosListaRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta.Origen;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** F7-2 conectado como runtime restringido: predeterminados del club, reemplazo por competencia y cabecera. */
@Tag("db")
class DatosListaRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;

	@Test
	void predeterminadosReemplazoYCabecera() throws Exception {
		enBase((url, owner, runtimeSinUso, e) -> {
			conceder(url, "f7");
			var origen = fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE);
			var jdbc = JdbcClient.create(origen);
			var tx = new TransactionTemplate(new DataSourceTransactionManager(origen));
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(3));
			var competencias = new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC());
			var lista = new DatosListaAdminService(jdbc, auditoria, propiedades);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID competencia = tx.execute(t -> competencias.crear(admin, new CompetenciaSolicitud(e.temporada(), "Copa",
					TipoCompetencia.APM, "San Pedro", LocalDate.of(V41CompetenciaDbTest.ANIO, 12, 15),
					Instant.parse(V41CompetenciaDbTest.ANIO + "-12-01T00:00:00Z"), null), SIN_DATOS)).id();

			tx.execute(t -> lista.guardarPredeterminado(admin, FuncionResponsable.ENTRENADOR,
					new ResponsableSolicitud(" Gómez ", "Ana", "30.111.222", LocalDate.of(1990, 3, 4), 0L), SIN_DATOS));
			tx.execute(t -> lista.guardarPredeterminado(admin, FuncionResponsable.DELEGADO,
					new ResponsableSolicitud("Pérez", "Luz", null, null, 0L), SIN_DATOS));
			DatosListaRespuesta heredados = tx.execute(t -> lista.datos(admin, competencia));
			assertThat(heredados.organizador()).isNull();
			assertThat(heredados.version()).isEqualTo("0");
			assertThat(heredados.responsables())
					.extracting(ResponsableRespuesta::funcion, ResponsableRespuesta::origen, ResponsableRespuesta::apellido,
							ResponsableRespuesta::dni)
					.containsExactly(tuple(FuncionResponsable.ENTRENADOR, Origen.CLUB, "Gómez", "30111222"),
							tuple(FuncionResponsable.DELEGADO, Origen.CLUB, "Pérez", null));

			// El reemplazo vale solo para la competencia y no cambia el predeterminado.
			DatosListaRespuesta reemplazado = tx.execute(t -> lista.guardarReemplazo(admin, competencia,
					FuncionResponsable.DELEGADO, new ResponsableSolicitud("Díaz", "Sol", null, null, 0L), SIN_DATOS));
			assertThat(reemplazado.responsables()).extracting(ResponsableRespuesta::origen, ResponsableRespuesta::apellido)
					.containsExactly(tuple(Origen.CLUB, "Gómez"), tuple(Origen.COMPETENCIA, "Díaz"));
			var delClub = tx.execute(t -> lista.predeterminados(admin));
			assertThat(delClub).extracting(ResponsableRespuesta::apellido)
					.containsExactly("Gómez", "Pérez");
			assertThatThrownBy(() -> tx.execute(t -> lista.guardarReemplazo(admin, competencia, FuncionResponsable.DELEGADO,
					new ResponsableSolicitud("Otra", "Persona", null, null, 0L), SIN_DATOS)))
					.isInstanceOf(ExcepcionNegocio.class);
			long observada = Long.parseLong(reemplazado.responsables().get(1).version());
			DatosListaRespuesta restaurado = tx.execute(
					t -> lista.quitarReemplazo(admin, competencia, FuncionResponsable.DELEGADO, observada, SIN_DATOS));
			assertThat(restaurado.responsables()).extracting(ResponsableRespuesta::apellido).containsExactly("Gómez",
					"Pérez");

			// Una versión observada antes de restablecer no alcanza al reemplazo creado después.
			tx.execute(t -> lista.guardarReemplazo(admin, competencia, FuncionResponsable.DELEGADO,
					new ResponsableSolicitud("Nuevo", "Reemplazo", null, null, 0L), SIN_DATOS));
			assertThatThrownBy(() -> tx.execute(t -> lista.guardarReemplazo(admin, competencia, FuncionResponsable.DELEGADO,
					new ResponsableSolicitud("Viejo", "Dato", null, null, observada), SIN_DATOS)))
					.isInstanceOf(ExcepcionNegocio.class);
			assertThatThrownBy(() -> tx.execute(t -> lista.quitarReemplazo(admin, competencia, FuncionResponsable.DELEGADO,
					observada, SIN_DATOS))).isInstanceOf(ExcepcionNegocio.class);

			tx.execute(t -> lista.guardarCabecera(admin, competencia, new CabeceraListaSolicitud(" APM ", "  ", 0L),
					SIN_DATOS));
			DatosListaRespuesta cabecera = tx.execute(t -> lista.guardarCabecera(admin, competencia,
					new CabeceraListaSolicitud("Club Organizador", "Intermedia", 1L), SIN_DATOS));
			assertThat(cabecera.organizador()).isEqualTo("Club Organizador");
			assertThat(cabecera.categoriaEncabezado()).isEqualTo("Intermedia");
			assertThat(cabecera.version()).isEqualTo("2");
			assertThatThrownBy(() -> tx.execute(t -> lista.guardarCabecera(admin, competencia,
					new CabeceraListaSolicitud("Viejo", null, 1L), SIN_DATOS))).isInstanceOf(ExcepcionNegocio.class);

			var ajeno = new UsuarioAutenticado(e.admin(), UUID.randomUUID(), null, Rol.ADMIN);
			assertThatThrownBy(() -> tx.execute(t -> lista.datos(ajeno, competencia)))
					.isInstanceOfSatisfying(ExcepcionNegocio.class,
							x -> assertThat(x.getCodigo()).isEqualTo("COMPETENCIA_NO_ENCONTRADA"));
			var deOtraEscuela = tx.execute(t -> lista.predeterminados(ajeno));
			assertThat(deOtraEscuela).isEmpty();

			tx.execute(t -> competencias.cancelar(admin, competencia, 0, "Suspendida", SIN_DATOS));
			assertThatThrownBy(() -> tx.execute(t -> lista.guardarCabecera(admin, competencia,
					new CabeceraListaSolicitud("Tarde", null, 2L), SIN_DATOS)))
					.isInstanceOfSatisfying(ExcepcionNegocio.class,
							x -> assertThat(x.getCodigo()).isEqualTo("COMPETENCIA_NO_EDITABLE"));

			// Auditoría sin nombres ni documentos.
			assertThat(owner.sql("""
					SELECT count(*) FROM gestion_patin.auditoria
					WHERE accion LIKE 'LISTA%' AND detalle::text ~ 'Gómez|30111222|Díaz'
					""").query(Long.class).single()).isZero();
			assertThat(owner.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE accion LIKE 'LISTA%'")
					.query(Long.class).single()).isEqualTo(7);
		});
	}
}
