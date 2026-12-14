package com.banfieldpatin.backend.competencias;

import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.DEPORTISTA_INACTIVO;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.ESTADO_INACTIVO;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.ESTADO_SUSPENDIDO;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_APTO_VIGENTE;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_LICENCIA_VIGENTE;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_TEMPORADA;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.documentos.EstadoDocumento;

/** S1: qué avisa una competencia; la vigencia se mira a la fecha de la competencia. */
class AdvertenciasCompetenciaTest {

	private static final LocalDate FECHA = LocalDate.parse("2027-05-10");

	@Test
	void sinNadaPendienteNoAvisa() {
		assertThat(AdvertenciasCompetencia.evaluar(true, "ACTIVO", true, EstadoDocumento.APROBADO, 2027, FECHA)).isEmpty();
	}

	@Test
	void avisaLicenciaYAptoFaltantesONoAprobados() {
		assertThat(AdvertenciasCompetencia.evaluar(true, "ACTIVO", false, null, 2027, FECHA))
				.containsExactly(SIN_LICENCIA_VIGENTE, SIN_APTO_VIGENTE);
		for (var estado : new EstadoDocumento[] { EstadoDocumento.CARGADO, EstadoDocumento.OBSERVADO,
				EstadoDocumento.VENCIDO, EstadoDocumento.PENDIENTE }) {
			assertThat(AdvertenciasCompetencia.evaluar(true, "ACTIVO", true, estado, 2027, FECHA)).as(estado.name())
					.containsExactly(SIN_APTO_VIGENTE);
		}
	}

	@Test
	void elAptoValeSoloParaUnaFechaDentroDelAnioDeLaTemporada() {
		for (String fecha : new String[] { "2027-01-01", "2027-12-31" }) {
			assertThat(AdvertenciasCompetencia.evaluar(true, "ACTIVO", true, EstadoDocumento.APROBADO, 2027,
					LocalDate.parse(fecha))).as(fecha).isEmpty();
		}
		for (String fecha : new String[] { "2026-12-31", "2028-01-01" }) {
			assertThat(AdvertenciasCompetencia.evaluar(true, "ACTIVO", true, EstadoDocumento.APROBADO, 2027,
					LocalDate.parse(fecha))).as(fecha).containsExactly(SIN_APTO_VIGENTE);
		}
	}

	@Test
	void avisaElEstadoActualDelDeportista() {
		assertThat(AdvertenciasCompetencia.evaluar(false, "ACTIVO", true, EstadoDocumento.APROBADO, 2027, FECHA))
				.containsExactly(DEPORTISTA_INACTIVO);
		assertThat(AdvertenciasCompetencia.evaluar(true, null, true, EstadoDocumento.APROBADO, 2027, FECHA))
				.containsExactly(SIN_TEMPORADA);
		assertThat(AdvertenciasCompetencia.evaluar(true, "INACTIVO", true, EstadoDocumento.APROBADO, 2027, FECHA))
				.containsExactly(ESTADO_INACTIVO);
		assertThat(AdvertenciasCompetencia.evaluar(true, "SUSPENDIDO", true, EstadoDocumento.APROBADO, 2027, FECHA))
				.containsExactly(ESTADO_SUSPENDIDO);
	}
}
