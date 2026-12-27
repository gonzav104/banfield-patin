package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.AdvertenciaCompetencia;
import com.banfieldpatin.backend.competencias.AdvertenciasCompetencia;
import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.lbf.dto.AjusteCategoriaSolicitud;
import com.banfieldpatin.backend.lbf.dto.DatosListaRespuesta;
import com.banfieldpatin.backend.lbf.dto.Faltante;
import com.banfieldpatin.backend.lbf.dto.Faltante.Alcance;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Lista de buena fe de una competencia {@code CERRADA} (F7-3).
 *
 * <ul>
 * <li><b>Conjunto:</b> todas las convocatorias {@code PARTICIPA} no desconvocadas. Un dato ausente se informa; nadie se
 * omite.</li>
 * <li><b>Categoría:</b> calculada por edad en la temporada de la competencia, con excepción registrada por ADMIN.</li>
 * <li><b>Orden:</b> categoría, apellido y nombre.</li>
 * <li><b>Faltantes:</b> impiden exportar. El número de corredor solo es obligatorio en APM (RF-18); las advertencias
 * de F6 no bloquean.</li>
 * </ul>
 */
@Service
public class ListaBuenaFeService {

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final DatosListaAdminService datos;
	private final SelectorPlantilla plantillas;
	private final LockTimeoutTransaccion lockTimeout;

	public ListaBuenaFeService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades,
			DatosListaAdminService datos, SelectorPlantilla plantillas) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.datos = datos;
		this.plantillas = plantillas;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	/** La vista previa y la plantilla con la que se calculó su revisión, leídas de la misma foto de la base. */
	record Preparada(VistaPreviaLista lista, SelectorPlantilla.Elegida plantilla) {
	}

	private record Cabecera(EstadoCompetencia estado, TipoCompetencia tipo, UUID temporadaId, int temporada, String evento, LocalDate fecha,
			String institucion) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public VistaPreviaLista vistaPrevia(UsuarioAutenticado admin, UUID competencia) {
		exigirAdmin(admin);
		return leer(admin, competencia).lista();
	}

	/** Para generar el archivo: con dos lecturas, una activación en el medio lo haría con otra plantilla que la de su revisión. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	Preparada preparar(UsuarioAutenticado admin, UUID competencia) {
		exigirAdmin(admin);
		return leer(admin, competencia);
	}

	private Preparada leer(UsuarioAutenticado admin, UUID competencia) {
		UUID escuela = admin.escuelaId();
		Cabecera cabecera = cabecera(escuela, competencia);
		if (cabecera.estado() != EstadoCompetencia.CERRADA) {
			throw noCerrada();
		}
		DatosListaRespuesta propios = datos.datos(admin, competencia);
		List<ParticipanteLista> participantes = participantes(escuela, competencia, cabecera.temporada());
		var plantilla = plantillas.elegir(escuela, cabecera.temporadaId(), cabecera.temporada(), cabecera.tipo()).orElse(null);
		List<Faltante> faltantes = faltantes(cabecera, plantilla, propios, participantes);
		return new Preparada(new VistaPreviaLista(competencia, cabecera.tipo(), cabecera.temporada(), cabecera.institucion(),
				cabecera.evento(), cabecera.fecha(), propios.organizador(), propios.categoriaEncabezado(),
				propios.responsables(), participantes, faltantes, faltantes.isEmpty(),
				revision(cabecera, plantilla, propios, participantes)), plantilla);
	}

	@Transactional
	public void ajustarCategoria(UsuarioAutenticado admin, UUID competencia, UUID convocatoria,
			AjusteCategoriaSolicitud pedido, DatosSolicitud solicitud) {
		exigirEscritura(admin, propiedades);
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		var actual = bloquear(jdbc, escuela, competencia);
		if (actual.estado() != EstadoCompetencia.CERRADA) {
			throw noCerrada();
		}
		boolean existe = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.inscripcion_competencia
				    WHERE escuela_id = :escuela AND competencia_id = :competencia AND id = :id
				      AND estado = 'PARTICIPA' AND desconvocado_en IS NULL)
				""").param("escuela", escuela).param("competencia", competencia).param("id", convocatoria)
				.query(Boolean.class).single();
		if (!existe) {
			// Ajena, inexistente o no confirmada: no está en la lista.
			throw new ExcepcionNegocio(HttpStatus.NOT_FOUND, "CONVOCATORIA_NO_ENCONTRADA",
					"La convocatoria no está entre los confirmados.");
		}
		String categoria = pedido.categoria();
		String sql = pedido.versionEsperada() == 0 ? """
				INSERT INTO gestion_patin.lista_ajuste_categoria (inscripcion_id, escuela_id, categoria, actualizado_por)
				VALUES (:id, :escuela, :categoria, :actor)
				ON CONFLICT DO NOTHING
				""" : """
				UPDATE gestion_patin.lista_ajuste_categoria
				SET categoria = :categoria, version = version + 1, actualizado_por = :actor, actualizado_en = now()
				WHERE escuela_id = :escuela AND inscripcion_id = :id AND version = :version
				""";
		var consulta = jdbc.sql(sql).param("id", convocatoria).param("escuela", escuela).param("categoria", categoria)
				.param("actor", admin.id());
		int filas = (pedido.versionEsperada() == 0 ? consulta : consulta.param("version", pedido.versionEsperada()))
				.update();
		if (filas == 0) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("inscripcionId", convocatoria.toString());
		detalle.put("categoria", categoria == null ? "CALCULADA" : categoria);
		auditoria.registrar(new EventoAuditoria(escuela, admin.id(), AccionAuditoria.LISTA_CATEGORIA_AJUSTADA,
				"LISTA_BUENA_FE", competencia, detalle, solicitud));
	}

	private static ExcepcionNegocio noCerrada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "COMPETENCIA_NO_CERRADA",
				"La lista se genera con la competencia CERRADA.");
	}

	private Cabecera cabecera(UUID escuela, UUID competencia) {
		return jdbc.sql("""
				SELECT c.estado, c.tipo, c.nombre, c.fecha, c.temporada_id, t.anio, e.nombre_federativo
				FROM gestion_patin.competencia c
				JOIN gestion_patin.temporada t ON t.id = c.temporada_id AND t.escuela_id = c.escuela_id
				JOIN gestion_patin.escuela e ON e.id = c.escuela_id
				WHERE c.escuela_id = :escuela AND c.id = :id
				""").param("escuela", escuela).param("id", competencia)
				.query((rs, n) -> new Cabecera(EstadoCompetencia.valueOf(rs.getString("estado")),
						TipoCompetencia.valueOf(rs.getString("tipo")), rs.getObject("temporada_id", UUID.class), rs.getInt("anio"), rs.getString("nombre"),
						rs.getObject("fecha", LocalDate.class), texto(rs.getString("nombre_federativo"))))
				.optional().orElseThrow(CompetenciaAdminService::noEncontrada);
	}

	private List<ParticipanteLista> participantes(UUID escuela, UUID competencia, int temporada) {
		record Fila(UUID id, UUID deportista, String apellido, String nombre, String dni, LocalDate nacimiento, String rama,
				String divisional, String numero, String ajuste, long version) {
		}
		List<Fila> filas = jdbc.sql("""
				SELECT i.id, i.deportista_id, d.apellido, d.nombre, d.dni, d.fecha_nacimiento, dt.rama, dt.divisional,
				       dt.numero_corredor, a.categoria, coalesce(a.version, 0) AS version
				FROM gestion_patin.inscripcion_competencia i
				JOIN gestion_patin.competencia c ON c.id = i.competencia_id AND c.escuela_id = i.escuela_id
				JOIN gestion_patin.deportista d ON d.id = i.deportista_id AND d.escuela_id = i.escuela_id
				LEFT JOIN gestion_patin.deportista_temporada dt
				       ON dt.deportista_id = d.id AND dt.escuela_id = i.escuela_id AND dt.temporada_id = c.temporada_id
				LEFT JOIN gestion_patin.lista_ajuste_categoria a
				       ON a.inscripcion_id = i.id AND a.escuela_id = i.escuela_id
				WHERE i.escuela_id = :escuela AND i.competencia_id = :competencia
				  AND i.estado = 'PARTICIPA' AND i.desconvocado_en IS NULL
				""").param("escuela", escuela).param("competencia", competencia)
				.query((rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getObject("deportista_id", UUID.class),
						texto(rs.getString("apellido")), texto(rs.getString("nombre")), texto(rs.getString("dni")),
						rs.getObject("fecha_nacimiento", LocalDate.class), texto(rs.getString("rama")),
						texto(rs.getString("divisional")), texto(rs.getString("numero_corredor")), rs.getString("categoria"),
						rs.getLong("version")))
				.list();
		var avisos = AdvertenciasCompetencia.de(jdbc, escuela, competencia,
				filas.stream().map(Fila::deportista).toList());
		return filas.stream().map(f -> {
			var calculada = CategoriaCompetencia.para(temporada, f.nacimiento()).orElse(null);
			var ajustada = f.ajuste() == null ? null : CategoriaCompetencia.valueOf(f.ajuste());
			return new ParticipanteLista(f.id(), f.apellido(), f.nombre(), f.dni(), f.nacimiento(), f.rama(),
					f.divisional(), f.numero(), calculada, ajustada, ajustada != null ? ajustada : calculada,
					Long.toString(f.version()),
					avisos.getOrDefault(f.deportista(), List.<AdvertenciaCompetencia>of()));
		}).sorted(ORDEN).toList();
	}

	/** Sin categoría al final; apellido y nombre como se escriben en castellano. */
	private static final Comparator<ParticipanteLista> ORDEN = Comparator
			.comparing(ParticipanteLista::categoria, Comparator.nullsLast(Comparator.<CategoriaCompetencia>naturalOrder()))
			.thenComparing(p -> Optional.ofNullable(p.apellido()).orElse(""), intercalador())
			.thenComparing(p -> Optional.ofNullable(p.nombre()).orElse(""), intercalador())
			.thenComparing(ParticipanteLista::convocatoriaId);

	@SuppressWarnings("unchecked")
	private static Comparator<String> intercalador() {
		var collator = java.text.Collator.getInstance(java.util.Locale.of("es", "AR"));
		return (a, b) -> collator.compare(a, b);
	}

	private static List<Faltante> faltantes(Cabecera cabecera, SelectorPlantilla.Elegida plantilla, DatosListaRespuesta propios,
			List<ParticipanteLista> participantes) {
		List<Faltante> faltan = new ArrayList<>();
		if (plantilla == null) {
			faltan.add(new Faltante(Alcance.PLANTILLA, null, "temporada"));
		}
		exigir(faltan, Alcance.CABECERA, null, "institucion", cabecera.institucion());
		exigir(faltan, Alcance.CABECERA, null, "organizador", propios.organizador());
		for (FuncionResponsable funcion : FuncionResponsable.values()) {
			ResponsableRespuesta persona = propios.responsables().stream().filter(r -> r.funcion() == funcion).findFirst()
					.orElse(null);
			String prefijo = funcion.name().toLowerCase(java.util.Locale.ROOT);
			if (persona == null) {
				faltan.add(new Faltante(Alcance.RESPONSABLE, null, prefijo));
				continue;
			}
			exigir(faltan, Alcance.RESPONSABLE, null, prefijo + ".dni", persona.dni());
			exigir(faltan, Alcance.RESPONSABLE, null, prefijo + ".fechaNacimiento", exportable(persona.fechaNacimiento()));
		}
		if (participantes.isEmpty()) {
			faltan.add(new Faltante(Alcance.DEPORTISTA, null, "participantes"));
		}
		for (ParticipanteLista p : participantes) {
			UUID id = p.convocatoriaId();
			exigir(faltan, Alcance.DEPORTISTA, id, "apellido", p.apellido());
			exigir(faltan, Alcance.DEPORTISTA, id, "nombre", p.nombre());
			exigir(faltan, Alcance.DEPORTISTA, id, "dni", p.dni());
			exigir(faltan, Alcance.DEPORTISTA, id, "fechaNacimiento", exportable(p.fechaNacimiento()));
			exigir(faltan, Alcance.DEPORTISTA, id, "categoria", p.categoria());
			exigir(faltan, Alcance.DEPORTISTA, id, "rama", p.rama());
			exigir(faltan, Alcance.DEPORTISTA, id, "divisional", p.divisional());
			// RF-18 exige el número de deportista en APM; RF-19 no lo pide en Nacional.
			if (cabecera.tipo() == TipoCompetencia.APM) {
				exigir(faltan, Alcance.DEPORTISTA, id, "numeroCorredor", p.numeroCorredor());
				// La categoría va abreviada: un valor que no se reconoce se corrige en la ficha, no se adivina.
				if (p.rama() != null) {
					exigir(faltan, Alcance.DEPORTISTA, id, "rama.desconocida", AbreviaturaApm.rama(p.rama()).orElse(null));
				}
				if (p.divisional() != null) {
					exigir(faltan, Alcance.DEPORTISTA, id, "divisional.desconocida", AbreviaturaApm.divisional(p.divisional()).orElse(null));
				}
			}
		}
		return faltan;
	}

	/** Una fecha guardada que Excel no puede mostrar falta: se corrige en la ficha antes de exportar. */
	private static LocalDate exportable(LocalDate nacimiento) {
		return nacimiento == null || nacimiento.isBefore(HojaXlsx.PRIMERA_FECHA) ? null : nacimiento;
	}

	private static void exigir(List<Faltante> faltan, Alcance alcance, UUID id, String campo, Object valor) {
		if (valor == null) {
			faltan.add(new Faltante(alcance, id, campo));
		}
	}

	private static String texto(String valor) {
		return valor == null || valor.isBlank() ? null : valor.strip();
	}

	/** Huella del contenido. Las advertencias no forman parte: no se escriben en la planilla. */
	private static String revision(Cabecera cabecera, SelectorPlantilla.Elegida plantilla, DatosListaRespuesta propios,
			List<ParticipanteLista> participantes) {
		var contenido = new StringBuilder();
		List<Object> partes = new ArrayList<>(java.util.Arrays.asList(plantilla == null ? null : plantilla.huella(), cabecera.tipo(), cabecera.temporada(),
				cabecera.institucion(), cabecera.evento(), cabecera.fecha(), propios.organizador(),
				propios.categoriaEncabezado()));
		propios.responsables().forEach(r -> partes.addAll(java.util.Arrays.asList(r.funcion(), r.apellido(), r.nombre(),
				r.dni(), r.fechaNacimiento())));
		participantes.forEach(p -> partes.addAll(java.util.Arrays.asList(p.convocatoriaId(), p.apellido(), p.nombre(),
				p.dni(), p.fechaNacimiento(), p.rama(), p.divisional(), p.numeroCorredor(), p.categoria())));
		// Cada parte lleva su largo: dos contenidos distintos nunca producen la misma cadena.
		for (Object parte : partes) {
			String valor = String.valueOf(parte);
			contenido.append(parte == null ? -1 : valor.length()).append(':').append(valor);
		}
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(contenido.toString().getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
