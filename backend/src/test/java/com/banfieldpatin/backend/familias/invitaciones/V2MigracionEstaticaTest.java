package com.banfieldpatin.backend.familias.invitaciones;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Verificacion estatica (sin base de datos) de las migraciones. No ejecuta SQL: V2 solo puede llegar a la base
 * compartida tras una revision humana, y este test impide que V1 (ya aplicada) cambie o que V2 deje de ser aditiva.
 */
class V2MigracionEstaticaTest {

	private static final Path MIGRACIONES = Path.of("src/main/resources/db/migration");
	/** SHA-256 de V1__crear_esquema_inicial.sql tal como esta aplicada: debe permanecer identico. */
	private static final String SHA256_V1 = "fa041142c2e983d929c912a55a8136c000180677d14eab4fe685efed9fb9bd26";

	private static String leer(String nombre) throws IOException {
		return Files.readString(MIGRACIONES.resolve(nombre), StandardCharsets.UTF_8);
	}

	/** Quita comentarios de linea para que el texto explicativo no dispare las verificaciones. */
	private static String sinComentarios(String sql) {
		return sql.lines().map(l -> l.replaceFirst("--.*$", "")).collect(Collectors.joining("\n"));
	}

	@Test
	void v1PermaneceIdenticaALaAplicada() throws Exception {
		byte[] bytes = Files.readAllBytes(MIGRACIONES.resolve("V1__crear_esquema_inicial.sql"));
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		assertThat(hash).isEqualTo(SHA256_V1);
	}

	@Test
	void v23PermaneceIdenticaALaYaAplicada() throws Exception {
		byte[] bytes = Files.readAllBytes(MIGRACIONES.resolve("V23__solicitudes_familiares_deportistas.sql"));
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		assertThat(hash).isEqualTo("9f1c837cdf4c4daa362de7b7b4745dc7526d313c49406bc6ce584789214c563f");
	}

	@Test
	void elDirectorioSoloContieneLasMigracionesHastaV46() throws Exception {
		try (Stream<Path> archivos = Files.list(MIGRACIONES)) {
			assertThat(archivos.map(p -> p.getFileName().toString()).sorted().toList())
					.containsExactly("V10__versionar_deportista_temporada.sql", "V11__versionar_vinculos_deportista.sql",
							"V12__agregar_predecesor_a_operacion_carga.sql", "V13__reemplazo_documental_de_tutores.sql",
							"V14__crear_vigencias_tutor_deportista.sql", "V15__habilitar_cierre_acotado_vigencias_tutor.sql",
							"V16__habilitar_escrituras_acotadas_vigencias_tutor.sql",
							"V17__apto_fisico_en_documento.sql",
							"V18__pertenencia_inmutable_usuario.sql", "V19__version_sesion_usuario.sql",
							"V1__crear_esquema_inicial.sql",
							"V20__revocar_sesiones_al_desactivar_familia_o_escuela.sql",
							"V21__perfil_propio_vinculo_cuenta_tutor.sql",
							"V22__tutores_declarados_verificacion.sql",
							"V23_1__transicion_solicitud_deportista.sql",
							"V23_2__proteccion_idempotencia_solicitudes.sql",
							"V23_3__resolucion_solicitud_deportista_admin.sql",
							"V23_4__separar_resolucion_admin_y_auditoria.sql",
							"V23__solicitudes_familiares_deportistas.sql",
							"V24__solicitudes_responsabilidad.sql", "V25__resolucion_administrativa_responsabilidad.sql",
							"V26__solicitudes_correccion.sql", "V27__resolucion_administrativa_correccion.sql",
							"V28__solicitudes_correccion_adulto.sql",
							"V29__resolucion_administrativa_correccion_adulto.sql",
							"V2__crear_invitacion.sql",
							"V30__versionar_dni_ante_cambio_de_identidad.sql", "V31__empadronamiento_historial.sql", "V32__licencias_vigencia_historial.sql", "V33__licencias_cancelacion_cambio.sql", "V34__aranceles_y_pagos_de_licencia.sql", "V35__comprobante_pago_en_carga_documental.sql", "V36__cierre_comprobante_pago.sql", "V37__revision_wada_y_solicitud.sql", "V38__presentacion_apto_fisico.sql", "V39__transferencias_a_la_federacion.sql",
							"V3__crear_usuario_mfa.sql", "V40__envio_federativo.sql", "V41__competencias_concurrencia_historial.sql",
							"V42__orden_desconvocatoria_publicacion.sql",
							"V43__lista_buena_fe_datos.sql",
							"V44__lista_buena_fe_categorias.sql",
							"V45__lista_buena_fe_versiones.sql",
							"V46__plantillas_lista_buena_fe.sql",
							"V4__restricciones_familia_deportista.sql",
							"V5__reforzar_integridad_documental.sql",
							"V6__registrar_operaciones_carga_documental.sql",
				"V7__versionar_familia.sql", "V8__versionar_tutor.sql", "V9__versionar_deportista.sql");
		}
	}

	@Test
	void v2EsAditivaYNoManejaTransacciones() throws Exception {
		// UPDATE solo se permite dentro de "BEFORE UPDATE ON" del trigger.
		String sql = sinComentarios(leer("V2__crear_invitacion.sql")).toUpperCase().replace("BEFORE UPDATE ON", "");
		for (String prohibida : List.of("DROP ", "ALTER ", "TRUNCATE", "DELETE ", "UPDATE ", "INSERT ", "BEGIN",
				"COMMIT", "ROLLBACK", "GRANT ", "REVOKE ", "CREATE OR REPLACE", "CREATE SCHEMA",
				"CREATE EXTENSION")) {
			assertThat(sql).as("V2 no debe contener '%s'", prohibida).doesNotContain(prohibida);
		}
	}

	@Test
	void todosLosObjetosEstanCalificadosConElEsquema() throws Exception {
		String sql = sinComentarios(leer("V2__crear_invitacion.sql"));
		assertThat(sql).doesNotContain("public.");
		assertThat(Pattern.compile("CREATE TABLE (\\S+)").matcher(sql).results().map(m -> m.group(1)).toList())
				.containsExactly("gestion_patin.invitacion");
		assertThat(Pattern.compile("REFERENCES\\s+(\\S+?)\\(").matcher(sql).results().map(m -> m.group(1)).toList())
				.isNotEmpty()
				.allSatisfy(t -> assertThat(t).startsWith("gestion_patin."));
		assertThat(Pattern.compile("(?m)^\\s*ON (\\S+)").matcher(sql).results().map(m -> m.group(1)).toList())
				.hasSize(4)
				.allSatisfy(t -> assertThat(t).startsWith("gestion_patin."));
		assertThat(sql).contains("BEFORE UPDATE ON gestion_patin.invitacion");
	}

	@Test
	void v2DefineChecksFkCompuestasEIndicesRequeridos() throws Exception {
		String sql = sinComentarios(leer("V2__crear_invitacion.sql"));
		assertThat(sql).contains(
				"ck_invitacion_token_hash_formato", "ck_invitacion_expiracion",
				"(usado_en IS NULL) = (usuario_id IS NULL)", "(revocada_en IS NULL) = (revocada_por IS NULL)",
				"usado_en IS NULL OR revocada_en IS NULL", "uq_invitacion_id_escuela",
				"FOREIGN KEY (familia_id, escuela_id)", "REFERENCES gestion_patin.familia(id, escuela_id)",
				"FOREIGN KEY (deportista_id, escuela_id)", "REFERENCES gestion_patin.deportista(id, escuela_id)",
				"FOREIGN KEY (creada_por, escuela_id)", "FOREIGN KEY (usuario_id, escuela_id)",
				"FOREIGN KEY (revocada_por, escuela_id)", "REFERENCES gestion_patin.usuario(id, escuela_id)",
				"CREATE UNIQUE INDEX uq_invitacion_token_hash", "WHERE usuario_id IS NOT NULL",
				"ix_invitacion_escuela_fecha", "ix_invitacion_familia",
				"gestion_patin.actualizar_timestamp_modificacion()");
	}

	@Test
	void elTokenSoloSeAlmacenaComoHashYNoHayColumnaDeEstadoNiDeTokenEnClaro() throws Exception {
		String sql = sinComentarios(leer("V2__crear_invitacion.sql"));
		assertThat(sql).containsPattern("(?m)^\\s+token_hash\\s+varchar\\(64\\) NOT NULL,");
		assertThat(sql).doesNotContainPattern("(?m)^\\s+token\\s");
		assertThat(sql).doesNotContainPattern("(?m)^\\s+estado\\s");
		// deportista_id es nullable (extension RF-04): sin NOT NULL.
		assertThat(sql).containsPattern("(?m)^\\s+deportista_id\\s+uuid,");
	}

	@Test
	void lasReferenciasDeV2ExistenEnV1() throws Exception {
		String v1 = leer("V1__crear_esquema_inicial.sql");
		for (String objeto : List.of("uq_familia_id_escuela UNIQUE (id, escuela_id)",
				"uq_usuario_id_escuela UNIQUE (id, escuela_id)", "uq_deportista_id_escuela UNIQUE (id, escuela_id)",
				"CREATE OR REPLACE FUNCTION gestion_patin.actualizar_timestamp_modificacion()")) {
			assertThat(v1).contains(objeto);
		}
	}
}
