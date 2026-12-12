package com.banfieldpatin.backend.empadronamiento.checklist;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.RequisitosEmpadronamiento;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

import static com.banfieldpatin.backend.empadronamiento.checklist.EstadoRequisitoFederativo.*;

/**
 * Checklist federativo automático (RF-12, U22-2), por deportista y temporada, según los requisitos aprobados en
 * docs/U22-EMPADRONAMIENTO.md §4 y §5. Solo lee: lo consultan ADMIN y, como puerto de U22-1, marcar listo y registrar la
 * presentación dentro de su transacción (así se revalida con datos actuales en cada transición).
 *
 * <p>Decisiones S19: {@code OTRO_RESPONSABLE} no alcanza por sí solo (se informa); el correo federativo es el institucional
 * configurable; se exige deportista activo; el {@code estado_deportivo} de la temporada no se evalúa (no hay regla aprobada). La temporada es el año calendario de su
 * {@code anio}, igual que la vigencia del apto.
 */
@Service
@org.springframework.boot.context.properties.EnableConfigurationProperties(CorreoFederativoPropiedades.class)
public class ChecklistFederativoService implements RequisitosEmpadronamiento {

	/** Tipos de responsable que acreditan a un menor (§5); {@code OTRO_RESPONSABLE} no alcanza por sí solo (decisión 2026-12-10). */
	private static final Set<String> RESPONSABLES = Set.of("MADRE", "PADRE", "TUTOR_LEGAL");
	static final String OTRO_RESPONSABLE_NO_ALCANZA = "OTRO_RESPONSABLE_NO_ALCANZA";
	static final String CORREO_NO_CONFIGURADO = "CORREO_INSTITUCIONAL_NO_CONFIGURADO";
	static final String SIN_FECHA_NACIMIENTO = "FECHA_NACIMIENTO_REQUERIDA";
	static final String COMPROBANTE_INVALIDO = "COMPROBANTE_INVALIDO";
	static final String SIN_LICENCIA = "LICENCIA_COMPETITIVA_REQUERIDA";

	private final JdbcClient jdbc;
	private final Clock reloj;
	private final CorreoFederativoPropiedades correo;

	public ChecklistFederativoService(JdbcClient jdbc, Clock reloj, CorreoFederativoPropiedades correo) {
		this.jdbc = jdbc;
		this.reloj = reloj;
		this.correo = correo;
	}

	@Transactional(readOnly = true)
	public ChecklistFederativo consultar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		return evaluar(admin.escuelaId(), deportistaId, temporadaId);
	}

	/**
	 * Los requisitos de un deportista y una temporada para el portal de la FAMILIA. NO autoriza: quien lo llama debe haber
	 * probado el alcance de la familia (vínculo ACTIVO y temporada visible) en la misma transacción. Devuelve la evaluación
	 * completa; el portal la reduce a código y estado y descarta el detalle y los avisos del club.
	 */
	@Transactional(readOnly = true)
	public List<RequisitoFederativo> requisitosParaFamilia(UUID escuelaId, UUID deportistaId, UUID temporadaId) {
		return evaluar(escuelaId, deportistaId, temporadaId).requisitos();
	}

	/** Requisitos incumplidos y avisos, para preparar la presentación (U22-8) dentro de su transacción; NO autoriza. */
	public Evaluacion requisitosDe(UUID escuelaId, UUID deportistaId, UUID temporadaId) {
		var evaluacion = evaluar(escuelaId, deportistaId, temporadaId);
		return new Evaluacion(evaluacion.requisitos().stream().filter(RequisitoFederativo::incumplido)
				.map(r -> r.codigo().name()).toList(), evaluacion.avisos());
	}

	public record Evaluacion(List<String> incumplidos, List<String> avisos) {
	}

	@Override
	public List<String> incumplidos(UUID escuelaId, UUID deportistaId, UUID temporadaId) {
		return evaluar(escuelaId, deportistaId, temporadaId).requisitos().stream().filter(RequisitoFederativo::incumplido)
				.map(r -> r.codigo().name()).toList();
	}

	ChecklistFederativo evaluar(UUID escuela, UUID deportista, UUID temporada) {
		var datos = jdbc.sql("""
				SELECT apellido, nombre, dni, cuil, fecha_nacimiento, nacionalidad, domicilio, localidad, partido, codigo_postal,
				       telefono_contacto, activo
				FROM gestion_patin.deportista WHERE id = :d AND escuela_id = :e
				""").param("d", deportista).param("e", escuela).query((rs, n) -> {
					var faltan = new ArrayList<String>();
					LocalDate nacimiento = rs.getObject("fecha_nacimiento", LocalDate.class);
					// Orden de RF-06; la fecha de nacimiento va después del CUIL.
					String[][] campos = {{"apellido", "apellido"}, {"nombre", "nombre"}, {"dni", "dni"}, {"cuil", "cuil"},
							{null, "fechaNacimiento"}, {"nacionalidad", "nacionalidad"}, {"domicilio", "domicilio"},
							{"localidad", "localidad"}, {"partido", "partido"}, {"codigo_postal", "codigoPostal"},
							{"telefono_contacto", "telefono"}};
					for (String[] c : campos) {
						boolean falta = c[0] == null ? nacimiento == null : rs.getString(c[0]) == null || rs.getString(c[0]).isBlank();
						if (falta) {
							faltan.add(c[1]);
						}
					}
					return new Personales(nacimiento, faltan, rs.getBoolean("activo"));
				}).optional().orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
		int anio = jdbc.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :t AND escuela_id = :e")
				.param("t", temporada).param("e", escuela).query(Integer.class).optional()
				.orElseThrow(TemporadaAdminService::temporadaNoEncontrada);
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		var avisos = new ArrayList<String>();
		var requisitos = new ArrayList<RequisitoFederativo>();

		// Deportista activo (S19): un inactivo no se presenta aunque cumpla lo demás.
		requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.DEPORTISTA_ACTIVO, datos.activo() ? CUMPLIDO : FALTA,
				List.of()));
		requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.DATOS_PERSONALES,
				datos.faltan().isEmpty() ? CUMPLIDO : FALTA, datos.faltan()));

		// Documentos vigentes del deportista (DNI, solicitud y WADA se reutilizan entre temporadas mientras sigan válidos).
		List<Documento> documentos = jdbc.sql("""
				SELECT tipo, estado, fecha_vencimiento FROM gestion_patin.documento
				WHERE escuela_id = :e AND deportista_id = :d AND vigente
				  AND tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA', 'CERTIFICADO_WADA')
				""").param("e", escuela).param("d", deportista)
				.query((rs, n) -> new Documento(rs.getString(1), EstadoDocumento.valueOf(rs.getString(2)),
						rs.getObject(3, LocalDate.class)))
				.list();
		requisitos.add(documental(CodigoRequisitoFederativo.DNI_DEPORTISTA_FRENTE, documentos, hoy));
		requisitos.add(documental(CodigoRequisitoFederativo.DNI_DEPORTISTA_DORSO, documentos, hoy));

		// Licencia competitiva vigente y su pago completo, con un comprobante que siga siendo válido (U22-7a, cierre).
		var licencia = jdbc.sql("""
				SELECT l.tipo, p.id IS NOT NULL AS pagada,
				       COALESCE(c.vigente AND c.estado IN ('CARGADO', 'APROBADO'), false) AS comprobante_valido
				FROM gestion_patin.licencia l
				LEFT JOIN gestion_patin.pago_licencia p ON p.licencia_id = l.id AND p.escuela_id = l.escuela_id
				LEFT JOIN gestion_patin.documento c ON c.id = p.comprobante_id AND c.escuela_id = p.escuela_id
				WHERE l.escuela_id = :e AND l.deportista_id = :d AND l.temporada_id = :t AND l.situacion = 'VIGENTE'
				  AND l.tipo IN ('FEDERATIVA', 'NACIONAL')
				""").param("e", escuela).param("d", deportista).param("t", temporada)
				.query((rs, n) -> new Licencia(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3))).optional().orElse(null);
		requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.LICENCIA_COMPETITIVA,
				licencia == null ? FALTA : CUMPLIDO, licencia == null ? List.of() : List.of(licencia.tipo())));
		requisitos.add(pago(licencia));
		requisitos.add(documental(CodigoRequisitoFederativo.SOLICITUD_LICENCIA, documentos, hoy));

		// Apto físico de la temporada, con la regla de vigencia de esa temporada (provisional si no está confirmada).
		var regla = ReglaVigenciaApto.paraTemporada(anio);
		if (!regla.confirmada()) {
			avisos.add(ChecklistFederativo.AVISO_REGLA_APTO_PROVISIONAL);
		}
		var apto = jdbc.sql("""
				SELECT estado, medico_matricula FROM gestion_patin.documento
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t AND tipo = 'APTO_FISICO' AND vigente
				""").param("e", escuela).param("d", deportista).param("t", temporada)
				.query((rs, n) -> new String[] {rs.getString(1), rs.getString(2)}).optional().orElse(null);
		var estadoApto = CalculadoraEstadoApto.calcular(apto == null ? null : EstadoDocumento.valueOf(apto[0]), regla, hoy);
		requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.APTO_FISICO,
				EstadoRequisitoFederativo.valueOf(estadoApto.name()), List.of()));
		if (apto != null && apto[1] != null && !apto[1].matches("[0-9]+")) {
			avisos.add(ChecklistFederativo.AVISO_MATRICULA_NO_NUMERICA);
		}

		requisitos.add(wada(datos.nacimiento(), anio, documentos, hoy));
		requisitos.add(responsables(escuela, deportista, datos.nacimiento(), hoy));

		// Correo institucional configurable (§6, S19): el mismo para todos, lo que el formulario no prevé («uno por persona»).
		if (correo.configurado()) {
			requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.CORREO_FEDERATIVO, CUMPLIDO, List.of()));
			avisos.add(ChecklistFederativo.AVISO_CORREO_COMPARTIDO);
		} else {
			requisitos.add(new RequisitoFederativo(CodigoRequisitoFederativo.CORREO_FEDERATIVO, FALTA,
					List.of(CORREO_NO_CONFIGURADO)));
		}

		var tramite = jdbc.sql("""
				SELECT estado FROM gestion_patin.empadronamiento
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t
				""").param("e", escuela).param("d", deportista).param("t", temporada)
				.query((rs, n) -> EstadoEmpadronamiento.valueOf(rs.getString(1))).optional().orElse(null);
		boolean completo = requisitos.stream().noneMatch(RequisitoFederativo::incumplido);
		return new ChecklistFederativo(deportista, temporada, anio, completo, tramite,
				!completo && tramite == EstadoEmpadronamiento.LISTO_PARA_PRESENTAR,
				!completo && (tramite == EstadoEmpadronamiento.PRESENTADO || tramite == EstadoEmpadronamiento.EMPADRONADO),
				avisos, requisitos);
	}

	/** Documento del tipo: el mejor estado entre sus versiones vigentes (un tipo puede tener varias series). */
	private static RequisitoFederativo documental(CodigoRequisitoFederativo codigo, List<Documento> documentos, LocalDate hoy) {
		var estado = documentos.stream().filter(d -> d.tipo().equals(codigo.name())).map(d -> estado(d, hoy))
				.min(Comparator.comparingInt(ChecklistFederativoService::prioridad)).orElse(FALTA);
		return new RequisitoFederativo(codigo, estado, List.of());
	}

	/** Un WADA aprobado vence el día siguiente a su {@code fecha_vencimiento}; los demás tipos no tienen vencimiento propio. */
	private static EstadoRequisitoFederativo estado(Documento d, LocalDate hoy) {
		return switch (d.estado()) {
			case APROBADO -> d.vencimiento() != null && hoy.isAfter(d.vencimiento()) ? VENCIDO : CUMPLIDO;
			case CARGADO -> EN_REVISION;
			case OBSERVADO -> OBSERVADO;
			case VENCIDO -> VENCIDO;
			case PENDIENTE -> FALTA;
		};
	}

	private static int prioridad(EstadoRequisitoFederativo estado) {
		return switch (estado) {
			case CUMPLIDO -> 0;
			case EN_REVISION -> 1;
			case VENCIDO -> 2;
			case OBSERVADO -> 3;
			default -> 4;
		};
	}

	private static RequisitoFederativo pago(Licencia licencia) {
		if (licencia == null) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.PAGO_LICENCIA, FALTA, List.of(SIN_LICENCIA));
		}
		if (!licencia.pagada()) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.PAGO_LICENCIA, FALTA, List.of());
		}
		// Política de U22-7a: un comprobante que dejó de ser válido no satisface el requisito; el pago se conserva.
		return licencia.comprobanteValido()
				? new RequisitoFederativo(CodigoRequisitoFederativo.PAGO_LICENCIA, CUMPLIDO, List.of())
				: new RequisitoFederativo(CodigoRequisitoFederativo.PAGO_LICENCIA, OBSERVADO, List.of(COMPROBANTE_INVALIDO));
	}

	/** WADA: se exige a quien tenga 17 años o más en algún momento de la temporada (cumplidos a más tardar el 31/12). */
	private static RequisitoFederativo wada(LocalDate nacimiento, int anio, List<Documento> documentos, LocalDate hoy) {
		if (nacimiento == null) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.CERTIFICADO_WADA, FALTA, List.of(SIN_FECHA_NACIMIENTO));
		}
		if (Period.between(nacimiento, LocalDate.of(anio, 12, 31)).getYears() < 17) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.CERTIFICADO_WADA, NO_APLICA, List.of());
		}
		return documental(CodigoRequisitoFederativo.CERTIFICADO_WADA, documentos, hoy);
	}

	/**
	 * Menores («hasta los 17 años», a la fecha de evaluación): al menos un responsable con vigencia abierta (confirmada por
	 * ADMIN), de tipo MADRE, PADRE o TUTOR_LEGAL, y con identidad VERIFICADO. DECLARADO queda en revisión.
	 */
	private RequisitoFederativo responsables(UUID escuela, UUID deportista, LocalDate nacimiento, LocalDate hoy) {
		if (nacimiento == null) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.RESPONSABLES, FALTA, List.of(SIN_FECHA_NACIMIENTO));
		}
		if (Period.between(nacimiento, hoy).getYears() > 17) {
			return new RequisitoFederativo(CodigoRequisitoFederativo.RESPONSABLES, NO_APLICA, List.of());
		}
		var vigencias = jdbc.sql("""
				SELECT td.tipo, t.verificacion FROM gestion_patin.tutor_deportista td
				JOIN gestion_patin.tutor t ON t.id = td.tutor_id AND t.escuela_id = td.escuela_id
				WHERE td.escuela_id = :e AND td.deportista_id = :d AND td.cerrado_en IS NULL AND t.activo
				""").param("e", escuela).param("d", deportista)
				.query((rs, n) -> new String[] {rs.getString(1), rs.getString(2)}).list();
		var estado = vigencias.stream().filter(v -> RESPONSABLES.contains(v[0])).map(v -> switch (v[1]) {
			case "VERIFICADO" -> CUMPLIDO;
			case "DECLARADO" -> EN_REVISION;
			default -> OBSERVADO;
		}).min(Comparator.comparingInt(ChecklistFederativoService::prioridad)).orElse(FALTA);
		List<String> detalle = estado == FALTA && vigencias.stream().anyMatch(v -> "OTRO_RESPONSABLE".equals(v[0]))
				? List.of(OTRO_RESPONSABLE_NO_ALCANZA) : List.of();
		return new RequisitoFederativo(CodigoRequisitoFederativo.RESPONSABLES, estado, detalle);
	}

	private record Personales(LocalDate nacimiento, List<String> faltan, boolean activo) {}

	private record Documento(String tipo, EstadoDocumento estado, LocalDate vencimiento) {}

	private record Licencia(String tipo, boolean pagada, boolean comprobanteValido) {}
}
