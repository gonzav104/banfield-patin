package com.banfieldpatin.backend.ficha;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.FiltroEstado;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.deportistas.dto.DeportistaResumen;
import com.banfieldpatin.backend.documentos.CatalogoRequisitosDocumentales;
import com.banfieldpatin.backend.documentos.DocumentoMetadatos;
import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.TipoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Listado administrativo con los datos de UNA temporada. La pagina (filtros incluidos) la resuelve
 * {@link DeportistaAdminService}; aqui se completan sus filas con una cantidad fija de consultas, todas acotadas a la
 * escuela y a los ids de la pagina, y con las mismas reglas que la ficha ({@link ResumenDeportistaService}):
 * {@link CatalogoRequisitosDocumentales} para el DNI, {@link CalculadoraEstadoApto} para el apto y SIN_TRAMITE cuando no
 * hay empadronamiento. Esas consultas solo se hacen si se piden los estados: quien necesita encontrar deportistas (vincular,
 * comprobar un alta) paga solo la pagina.
 */
@Service
public class ListadoDeportistasService {

	private final JdbcClient jdbc;
	private final DeportistaAdminService deportistas;
	private final EmpadronamientoPropiedades empadronamiento;
	private final boolean documentos;
	private final Clock reloj;

	public ListadoDeportistasService(JdbcClient jdbc, DeportistaAdminService deportistas,
			EmpadronamientoPropiedades empadronamiento,
			@Value("${banfield.documentos.storage.habilitado:false}") boolean documentos, Clock reloj) {
		this.jdbc = jdbc;
		this.deportistas = deportistas;
		this.empadronamiento = empadronamiento;
		this.documentos = documentos;
		this.reloj = reloj;
	}

	private record Temporada(UUID id, int anio) {
	}

	private record Fila<T>(UUID deportista, T valor) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ListadoDeportistas listar(UsuarioAutenticado admin, FiltroEstado estado, String busqueda,
			FiltroDeportivo filtro, boolean incluirEstados, Pageable pageable) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		UUID escuela = admin.escuelaId();
		Temporada temporada = incluirEstados || filtro.necesitaTemporada() ? temporada(escuela, filtro.temporadaId()) : null;
		Pagina<DeportistaResumen> pagina = deportistas.listar(admin, estado, busqueda,
				temporada == null ? null : temporada.id(), filtro.categoria(), filtro.divisional(), pageable);
		if (!incluirEstados) {
			return new ListadoDeportistas(pagina.contenido(), pagina.pagina(), pagina.tamanio(), pagina.totalElementos(), null,
					null, null, null);
		}
		List<String> categorias = temporada == null ? List.of() : opciones("categoria", escuela, temporada.id(), estado);
		List<String> divisionales = temporada == null ? List.of() : opciones("divisional", escuela, temporada.id(), estado);

		List<UUID> ids = pagina.contenido().stream().map(DeportistaResumen::id).toList();
		boolean tramites = empadronamiento.habilitado();
		Map<UUID, DeportistaResumen.DeporteDeTemporada> deporte = ids.isEmpty() || temporada == null ? Map.of()
				: deportivo(escuela, temporada.id(), ids);
		Map<UUID, List<DocumentoMetadatos>> dni = ids.isEmpty() || !documentos ? Map.of() : dni(escuela, ids);
		Map<UUID, EstadoDocumento> aptos = ids.isEmpty() || !documentos || temporada == null ? Map.of()
				: aptos(escuela, temporada.id(), ids);
		Map<UUID, String> empadronados = ids.isEmpty() || !tramites || temporada == null ? Map.of()
				: empadronamientos(escuela, temporada.id(), ids);

		ReglaVigenciaApto.Vigencia vigencia = temporada == null ? null : ReglaVigenciaApto.paraTemporada(temporada.anio());
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		List<DeportistaResumen> filas = pagina.contenido().stream().map(fila -> fila.conEstados(deporte.get(fila.id()),
				documentos
						? CatalogoRequisitosDocumentales.peor(CatalogoRequisitosDocumentales
								.calcular(fila.id(), dni.getOrDefault(fila.id(), List.of())).requisitos()).name()
						: null,
				documentos && temporada != null
						? CalculadoraEstadoApto.calcular(aptos.get(fila.id()), vigencia, hoy).name()
						: null,
				tramites && temporada != null ? empadronados.getOrDefault(fila.id(), "SIN_TRAMITE") : null)).toList();
		return new ListadoDeportistas(filas, pagina.pagina(), pagina.tamanio(), pagina.totalElementos(),
				temporada == null ? null : temporada.id(), categorias, divisionales,
				new ListadoDeportistas.Modulos(documentos, tramites));
	}

	/** La temporada pedida (404 si no es de la escuela) o, sin pedir ninguna, la activa; {@code null} si no la hay. */
	private Temporada temporada(UUID escuela, UUID pedida) {
		var consulta = pedida == null
				? jdbc.sql("SELECT id, anio FROM gestion_patin.temporada WHERE escuela_id = :e AND activa")
				: jdbc.sql("SELECT id, anio FROM gestion_patin.temporada WHERE escuela_id = :e AND id = :t").param("t", pedida);
		Temporada temporada = consulta.param("e", escuela)
				.query((rs, n) -> new Temporada(rs.getObject("id", UUID.class), rs.getInt("anio"))).optional().orElse(null);
		if (temporada == null && pedida != null) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
		return temporada;
	}

	/**
	 * Los valores que tiene la temporada entre los deportistas del estado elegido: un filtro nunca ofrece uno que solo tienen
	 * los que ese estado excluye. {@code columna} es un literal de esta clase, nunca un dato de la solicitud.
	 */
	private List<String> opciones(String columna, UUID escuela, UUID temporada, FiltroEstado estado) {
		return jdbc.sql("""
				SELECT DISTINCT ON (lower(t.%1$s)) t.%1$s
				FROM gestion_patin.deportista_temporada t
				JOIN gestion_patin.deportista d ON d.id = t.deportista_id AND d.escuela_id = t.escuela_id
				WHERE t.escuela_id = :e AND t.temporada_id = :t AND t.%1$s IS NOT NULL AND t.%1$s <> ''
				  AND (:todos OR d.activo = :activo)
				ORDER BY lower(t.%1$s), t.%1$s
				""".formatted(columna)).param("e", escuela).param("t", temporada)
				.param("todos", estado == FiltroEstado.TODOS).param("activo", estado == FiltroEstado.ACTIVOS)
				.query(String.class).list();
	}

	private Map<UUID, DeportistaResumen.DeporteDeTemporada> deportivo(UUID escuela, UUID temporada, List<UUID> ids) {
		return jdbc.sql("""
				SELECT deportista_id, categoria, rama, divisional, numero_corredor
				FROM gestion_patin.deportista_temporada
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids)
				""").param("e", escuela).param("t", temporada).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						new DeportistaResumen.DeporteDeTemporada(rs.getString("categoria"), rs.getString("rama"),
								rs.getString("divisional"), rs.getString("numero_corredor"))))
				.list().stream().collect(Collectors.toMap(Fila::deportista, Fila::valor));
	}

	private Map<UUID, List<DocumentoMetadatos>> dni(UUID escuela, List<UUID> ids) {
		List<String> tipos = CatalogoRequisitosDocumentales.DNI_DEPORTISTA.stream().map(Enum::name).toList();
		return jdbc.sql("""
				SELECT id, deportista_id, tipo, estado, creado_en
				FROM gestion_patin.documento
				WHERE escuela_id = :e AND deportista_id IN (:ids) AND vigente AND tipo::text IN (:tipos)
				""").param("e", escuela).param("ids", ids).param("tipos", tipos)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						new DocumentoMetadatos(rs.getObject("id", UUID.class), TipoDocumento.valueOf(rs.getString("tipo")),
								EstadoDocumento.valueOf(rs.getString("estado")), null,
								rs.getObject("creado_en", java.time.OffsetDateTime.class).toInstant(), true, null, null)))
				.list().stream()
				.collect(Collectors.groupingBy(Fila::deportista, Collectors.mapping(Fila::valor, Collectors.toList())));
	}

	private Map<UUID, EstadoDocumento> aptos(UUID escuela, UUID temporada, List<UUID> ids) {
		return jdbc.sql("""
				SELECT deportista_id, estado FROM gestion_patin.documento
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids) AND tipo = 'APTO_FISICO' AND vigente
				""").param("e", escuela).param("t", temporada).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						EstadoDocumento.valueOf(rs.getString("estado"))))
				.list().stream().collect(Collectors.toMap(Fila::deportista, Fila::valor));
	}

	private Map<UUID, String> empadronamientos(UUID escuela, UUID temporada, List<UUID> ids) {
		return jdbc.sql("""
				SELECT deportista_id, estado FROM gestion_patin.empadronamiento
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids)
				""").param("e", escuela).param("t", temporada).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class), rs.getString("estado"))).list()
				.stream().collect(Collectors.toMap(Fila::deportista, Fila::valor));
	}
}
