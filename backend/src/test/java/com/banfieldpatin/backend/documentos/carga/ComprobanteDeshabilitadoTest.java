package com.banfieldpatin.backend.documentos.carga;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.deportistas.DeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.seguridad.VerificadorSesionVigente;

/** U22-7a: con el empadronamiento apagado, ADMIN no carga comprobantes y nada se lee ni se bloquea. */
class ComprobanteDeshabilitadoTest {

  @Test
  void conElEmpadronamientoApagadoLaCargaDeComprobantesResponde503SinTocarLaBase() {
    var jdbc = mock(JdbcClient.class);
    var deportistas = mock(DeportistaRepository.class);
    var operaciones =
        new OperacionesCargaJdbc(
            jdbc,
            mock(PlatformTransactionManager.class),
            Clock.systemUTC(),
            mock(VerificadorSesionVigente.class),
            deportistas,
            mock(FamiliaDeportistaRepository.class),
            mock(AuditoriaService.class),
            null,
            false);
    var admin =
        new ContextoCarga(
            new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN),
            Instant.now().plusSeconds(600),
            1);

    assertThatThrownBy(() -> operaciones.preautorizar(admin, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            ExcepcionNegocio.class,
            ex -> org.assertj.core.api.Assertions.assertThat(ex.getCodigo()).isEqualTo("EMPADRONAMIENTO_DESHABILITADO"));
    verifyNoInteractions(jdbc, deportistas);
  }
}
