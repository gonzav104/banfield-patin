package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.checklist.ChecklistFederativoService;
import com.banfieldpatin.backend.empadronamiento.checklist.CorreoFederativoPropiedades;
import com.banfieldpatin.backend.empadronamiento.presentacion.PaqueteFederativo.Archivo;
import com.banfieldpatin.backend.empadronamiento.presentacion.PaqueteFederativo.Campo;
import com.banfieldpatin.backend.empadronamiento.presentacion.PaqueteFederativo.Responsable;
import com.banfieldpatin.backend.empadronamiento.presentacion.PaqueteFederativo.Seccion;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Preparación asistida de un trámite federativo (U22-8 T8-2): arma, a partir de los datos actuales, lo que ADMIN va a cargar
 * en el formulario del año. No envía nada y no persiste el paquete.
 *
 * <p>Responsables de menores: solo vínculos reales, abiertos y verificados. Un único progenitor no se repite en el otro campo
 * (la federación no lo confirmó) y un tutor legal no se convierte en madre ni padre: ambos quedan como casos a resolver.
 */
@Service
public class PreparacionFederativaService {

	/** Casos que exigen resolución administrativa: no se completan solos. */
	static final String PROGENITOR_UNICO = "PROGENITOR_UNICO";
	static final String SOLO_TUTOR_LEGAL = "SOLO_TUTOR_LEGAL";
	static final String SIN_PROGENITORES = "SIN_PROGENITORES";
	static final String PROGENITOR_AMBIGUO = "PROGENITOR_AMBIGUO";

	private final JdbcClient jdbc;
	private final Clock reloj;
	private final CorreoFederativoPropiedades correo;
	private final ChecklistFederativoService checklist;
	private final AuditoriaService auditoria;
	private final FormulariosFederativosPropiedades formularios;

	public PreparacionFederativaService(JdbcClient jdbc, Clock reloj, CorreoFederativoPropiedades correo,
			ChecklistFederativoService checklist, AuditoriaService auditoria,
			FormulariosFederativosPropiedades formularios) {
		this.formularios = formularios;
		this.jdbc = jdbc;
		this.reloj = reloj;
		this.correo = correo;
		this.checklist = checklist;
		this.auditoria = auditoria;
	}

	static ExcepcionNegocio sinPerfil() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "FORMULARIO_SIN_PERFIL",
				"No hay un formulario federativo configurado para esta temporada.");
	}

	static ExcepcionNegocio desactualizada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PREPARACION_DESACTUALIZADA",
				"Los datos o documentos cambiaron desde que se prepararon; revisalos de nuevo.");
	}

	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public PaqueteFederativo preparar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, DatosSolicitud datos) {
		exigirAdmin(admin);
		return consultado(admin, deportistaId, temporadaId, tramite, datos);
	}

	/** Arma el paquete y deja registrada la lectura de sus datos; toda respuesta que los entrega pasa por acá. */
	PaqueteFederativo consultado(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			DatosSolicitud datos) {
		PaqueteFederativo paquete = armar(admin.escuelaId(), deportistaId, temporadaId, tramite);
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(),
				AccionAuditoria.PRESENTACION_FEDERATIVA_CONSULTADA, "DEPORTISTA", deportistaId,
				Map.of("temporadaId", temporadaId.toString(), "tramite", tramite.name()), datos));
		return paquete;
	}

	/** El paquete con los datos actuales, sin auditar: lo reutilizan la descarga y el envío dentro de su transacción. */
	PaqueteFederativo armar(UUID escuela, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite) {
		var persona = jdbc.sql("""
				SELECT apellido, nombre, dni, cuil, fecha_nacimiento, nacionalidad, domicilio, otros_datos_domicilio, localidad,
				       partido, codigo_postal, telefono_contacto, activo
				FROM gestion_patin.deportista WHERE id = :d AND escuela_id = :e
				""").param("d", deportistaId).param("e", escuela).query(PreparacionFederativaService::persona).optional()
				.orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
		int anio = jdbc.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :t AND escuela_id = :e")
				.param("t", temporadaId).param("e", escuela).query(Integer.class).optional()
				.orElseThrow(TemporadaAdminService::temporadaNoEncontrada);
		PerfilFormulario perfil = PerfilFormulario.de(tramite, anio).orElseThrow(PreparacionFederativaService::sinPerfil);
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		boolean menor = persona.nacimiento() != null && Period.between(persona.nacimiento(), hoy).getYears() < 18;

		var documentos = documentos(escuela, deportistaId, temporadaId, hoy);
		var valores = new HashMap<String, String>(perfil.constantes());
		valores.putAll(persona.valores());
		poner(valores, "deportista.email", correo.correoInstitucional());
		jdbc.sql("""
				SELECT tipo FROM gestion_patin.licencia
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t AND situacion = 'VIGENTE'
				  AND tipo IN ('FEDERATIVA', 'NACIONAL')
				""").param("e", escuela).param("d", deportistaId).param("t", temporadaId).query(String.class).optional()
				.ifPresent(tipo -> poner(valores, "licencia.tipo", perfil.licencias().get(tipo)));

		var apto = documentos.get("documento.APTO_FISICO");
		if (apto != null) {
			poner(valores, "apto.fechaEmision", apto.emision());
			poner(valores, "apto.medicoNombre", apto.medicoNombre());
			poner(valores, "apto.medicoMatricula", apto.medicoMatricula());
		}
		var wada = documentos.get("documento.CERTIFICADO_WADA");
		if (wada != null) {
			poner(valores, "wada.fechaEmision", wada.emision());
		}
		valores.putIfAbsent("apto.tiene", apto == null ? "No" : "Sí");
		valores.putIfAbsent("wada.tiene", wada == null ? "No" : "Sí");
		if (persona.nacimiento() != null) {
			valores.put("deportista.esMenor", menor ? "Sí" : "No");
		}

		var casos = new ArrayList<String>();
		List<Responsable> responsables = List.of();
		// Tipos de progenitor que tienen su propio vínculo y por lo tanto sus datos son obligatorios.
		Set<String> vinculados = Set.of();
		if (tramite == TramiteFederativo.EMPADRONAMIENTO && menor) {
			responsables = responsables(escuela, deportistaId);
			vinculados = progenitores(escuela, responsables, valores, documentos, casos);
		}

		var secciones = new ArrayList<Seccion>();
		var faltantes = new ArrayList<String>();
		for (var seccion : perfil.secciones()) {
			boolean visible = seccion.cuando() == null || switch (seccion.cuando()) {
				case "apto" -> apto != null;
				case "wada" -> wada != null;
				case "menor" -> menor;
				default -> throw new IllegalStateException("Condición de sección desconocida en el perfil");
			};
			if (!visible) {
				continue;
			}
			var campos = new ArrayList<Campo>();
			for (var campo : seccion.campos()) {
				boolean esArchivo = campo.clave().startsWith("documento.");
				Documento documento = esArchivo ? documentos.get(campo.clave()) : null;
				String valor = esArchivo ? null : valores.get(campo.clave());
				if (campo.obligatorio() && valor == null && documento == null) {
					faltantes.add(campo.clave());
				}
				campos.add(new Campo(campo.clave(), campo.rotulo(), valor, campo.obligatorio(),
						documento == null ? null : documento.archivo()));
			}
			secciones.add(new Seccion(seccion.titulo(), campos));
		}

		var evaluacion = checklist.requisitosDe(escuela, deportistaId, temporadaId);
		String estado = estadoTramite(escuela, deportistaId, temporadaId, tramite);
		List<String> incumplidos = tramite == TramiteFederativo.EMPADRONAMIENTO ? evaluacion.incumplidos()
				: requisitosDeApto(persona.activo(), escuela, deportistaId, temporadaId, evaluacion.incumplidos());
		// Solo quedan para resolver los campos del progenitor sin vínculo propio; cualquier otro faltante impide el envío.
		var presentes = vinculados;
		boolean bloqueado = faltantes.stream().anyMatch(c -> casos.isEmpty() || !esDeProgenitorSinVinculo(c, presentes));
		boolean listo = "LISTO_PARA_PRESENTAR".equals(estado) && incumplidos.isEmpty() && !bloqueado;

		String huella = huella(tramite, anio, perfil, secciones, casos);
		// Con un formulario de prueba configurado, el enlace manual lleva a la copia y nunca al oficial.
		String enlace = formularios.reemplazado(tramite)
				? FormulariosFederativosPropiedades.enlace(formularios.id(tramite, perfil.idFormulario())) : perfil.url();
		return new PaqueteFederativo(tramite, anio, perfil.formulario(), enlace, estado, secciones, incumplidos,
				faltantes, casos, responsables, evaluacion.avisos(),
				huella, listo, ultimoEnvio(escuela, deportistaId, temporadaId, tramite, huella));
	}

	private EnvioFederativo ultimoEnvio(UUID escuela, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			String huellaActual) {
		return jdbc.sql("""
				SELECT id, estado, version, iniciado_en, actualizado_en, observacion_inicio, observacion_resolucion, huella
				FROM gestion_patin.envio_federativo
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t AND tramite = :tramite
				ORDER BY iniciado_en DESC, id LIMIT 1
				""").param("e", escuela).param("d", deportistaId).param("t", temporadaId).param("tramite", tramite.name())
				.query((rs, n) -> new EnvioFederativo(rs.getObject("id", UUID.class), rs.getString("estado"),
						Long.toString(rs.getLong("version")), rs.getObject("iniciado_en", OffsetDateTime.class).toInstant(),
						rs.getObject("actualizado_en", OffsetDateTime.class).toInstant(), rs.getString("observacion_inicio"),
						rs.getString("observacion_resolucion"), !rs.getString("huella").equals(huellaActual)))
				.optional().orElse(null);
	}

	private static boolean esDeProgenitorSinVinculo(String clave, Set<String> vinculados) {
		for (String tipo : List.of("MADRE", "PADRE")) {
			if (clave.startsWith("tutor." + tipo.toLowerCase(java.util.Locale.ROOT) + ".")
					|| clave.startsWith("documento.DNI_TUTOR_" + tipo + "_")) {
				return !vinculados.contains(tipo);
			}
		}
		return false;
	}

	private String estadoTramite(UUID escuela, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite) {
		String tabla = tramite == TramiteFederativo.EMPADRONAMIENTO ? "empadronamiento" : "apto_fisico";
		return jdbc.sql("SELECT estado FROM gestion_patin." + tabla
				+ " WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t").param("e", escuela)
				.param("d", deportistaId).param("t", temporadaId).query(String.class).optional().orElse(null);
	}

	/** Condiciones de la presentación del apto (U22-4): deportista activo, empadronado y apto cumplido. */
	private List<String> requisitosDeApto(boolean activo, UUID escuela, UUID deportistaId, UUID temporadaId,
			List<String> incumplidosDelChecklist) {
		var incumplidos = new ArrayList<String>();
		if (!activo) {
			incumplidos.add("DEPORTISTA_ACTIVO");
		}
		if (!"EMPADRONADO".equals(estadoTramite(escuela, deportistaId, temporadaId, TramiteFederativo.EMPADRONAMIENTO))) {
			incumplidos.add("EMPADRONAMIENTO_NO_CONFIRMADO");
		}
		if (incumplidosDelChecklist.contains("APTO_FISICO")) {
			incumplidos.add("APTO_FISICO");
		}
		return incumplidos;
	}

	private List<Responsable> responsables(UUID escuela, UUID deportistaId) {
		return jdbc.sql("""
				SELECT t.id, td.tipo, t.apellido, t.nombre, t.dni, t.verificacion FROM gestion_patin.tutor_deportista td
				JOIN gestion_patin.tutor t ON t.id = td.tutor_id AND t.escuela_id = td.escuela_id
				WHERE td.escuela_id = :e AND td.deportista_id = :d AND td.cerrado_en IS NULL AND t.activo
				ORDER BY td.tipo, t.id
				""").param("e", escuela).param("d", deportistaId)
				.query((rs, n) -> new Responsable(rs.getObject("id", UUID.class), rs.getString("tipo"),
						rs.getString("apellido") + ", " + rs.getString("nombre"), rs.getString("dni"),
						rs.getString("verificacion")))
				.list();
	}

	/** Completa madre y padre solo desde su propio vínculo verificado; lo demás queda señalado. */
	private Set<String> progenitores(UUID escuela, List<Responsable> responsables, Map<String, String> valores,
			Map<String, Documento> documentos, List<String> casos) {
		var verificados = responsables.stream().filter(r -> "VERIFICADO".equals(r.verificacion())).toList();
		var presentes = new java.util.HashSet<String>();
		boolean ambiguo = false;
		for (String tipo : List.of("MADRE", "PADRE")) {
			var propios = verificados.stream().filter(r -> tipo.equals(r.tipo())).toList();
			if (propios.size() > 1) {
				ambiguo = true;
			}
			if (propios.size() != 1) {
				continue;
			}
			presentes.add(tipo);
			Responsable r = propios.get(0);
			String campo = tipo.toLowerCase(java.util.Locale.ROOT);
			poner(valores, "tutor." + campo + ".nombreCompleto", r.nombreCompleto());
			poner(valores, "tutor." + campo + ".dni", r.dni());
			jdbc.sql("""
					SELECT tipo, id, version FROM gestion_patin.documento
					WHERE escuela_id = :e AND tutor_id = :tutor AND vigente AND estado = 'APROBADO'
					  AND tipo IN ('DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO')
					""").param("e", escuela).param("tutor", r.tutorId()).query((rs, n) -> {
						String cara = rs.getString("tipo").equals("DNI_TUTOR_FRENTE") ? "FRENTE" : "DORSO";
						return Map.entry("documento.DNI_TUTOR_" + tipo + "_" + cara, new Documento(new Archivo(
								rs.getObject("id", UUID.class), null, r.tutorId(), Long.toString(rs.getLong("version"))),
								null, null, null));
					}).list().forEach(d -> documentos.put(d.getKey(), d.getValue()));
		}
		if (ambiguo) {
			casos.add(PROGENITOR_AMBIGUO);
		}
		if (presentes.size() == 1 && !ambiguo) {
			casos.add(PROGENITOR_UNICO);
		} else if (presentes.isEmpty() && !ambiguo) {
			casos.add(verificados.stream().anyMatch(r -> "TUTOR_LEGAL".equals(r.tipo())) ? SOLO_TUTOR_LEGAL
					: SIN_PROGENITORES);
		}
		return presentes;
	}

	/** Documentos vigentes, aprobados y no vencidos del deportista, por clave de campo. */
	private Map<String, Documento> documentos(UUID escuela, UUID deportistaId, UUID temporadaId, LocalDate hoy) {
		var porClave = new HashMap<String, Documento>();
		jdbc.sql("""
				SELECT tipo, id, version, fecha_emision, medico_nombre, medico_matricula, fecha_emision_wada
				FROM gestion_patin.documento
				WHERE escuela_id = :e AND deportista_id = :d AND vigente AND estado = 'APROBADO'
				  AND (fecha_vencimiento IS NULL OR fecha_vencimiento >= :hoy)
				  AND (tipo IN ('DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA', 'CERTIFICADO_WADA')
				       OR (tipo = 'APTO_FISICO' AND temporada_id = :t))
				ORDER BY creado_en, id
				""").param("e", escuela).param("d", deportistaId).param("t", temporadaId).param("hoy", hoy)
				.query((rs, n) -> {
					String tipo = rs.getString("tipo");
					return porClave.put("documento." + tipo, new Documento(
							new Archivo(rs.getObject("id", UUID.class), deportistaId, null, Long.toString(rs.getLong("version"))),
							fecha(rs, tipo.equals("APTO_FISICO") ? "fecha_emision" : "fecha_emision_wada"),
							rs.getString("medico_nombre"), rs.getString("medico_matricula")));
				}).list();
		return porClave;
	}

	private static String huella(TramiteFederativo tramite, int anio, PerfilFormulario perfil, List<Seccion> secciones,
			List<String> casos) {
		var texto = new StringBuilder(tramite.name()).append('\n').append(anio).append('\n').append(perfil.formulario());
		for (var seccion : secciones) {
			for (var campo : seccion.campos()) {
				texto.append('\n').append(campo.codigo()).append('\u0000').append(campo.valor()).append('\u0000')
						.append(campo.archivo() == null ? "" : campo.archivo().documentoId() + ":" + campo.archivo().version());
			}
		}
		texto.append('\n').append(casos);
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(texto.toString().getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 no disponible", ex);
		}
	}

	private static Persona persona(ResultSet rs, int n) throws SQLException {
		var valores = new HashMap<String, String>();
		poner(valores, "deportista.apellidos", rs.getString("apellido"));
		poner(valores, "deportista.nombres", rs.getString("nombre"));
		poner(valores, "deportista.dni", rs.getString("dni"));
		poner(valores, "deportista.cuil", rs.getString("cuil"));
		poner(valores, "deportista.fechaNacimiento", fecha(rs, "fecha_nacimiento"));
		poner(valores, "deportista.nacionalidad", rs.getString("nacionalidad"));
		poner(valores, "deportista.domicilio", rs.getString("domicilio"));
		poner(valores, "deportista.otrosDatosDomicilio", rs.getString("otros_datos_domicilio"));
		poner(valores, "deportista.localidad", rs.getString("localidad"));
		poner(valores, "deportista.partido", rs.getString("partido"));
		poner(valores, "deportista.codigoPostal", rs.getString("codigo_postal"));
		// El formulario solo admite dígitos.
		String telefono = rs.getString("telefono_contacto");
		poner(valores, "deportista.telefono", telefono == null ? null : telefono.replaceAll("[^0-9]", ""));
		return new Persona(valores, rs.getObject("fecha_nacimiento", LocalDate.class), rs.getBoolean("activo"));
	}

	private static String fecha(ResultSet rs, String columna) throws SQLException {
		LocalDate fecha = rs.getObject(columna, LocalDate.class);
		return fecha == null ? null : fecha.toString();
	}

	private static void poner(Map<String, String> valores, String clave, String valor) {
		if (valor != null && !valor.isBlank()) {
			valores.put(clave, valor.strip());
		}
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
	}

	private record Persona(Map<String, String> valores, LocalDate nacimiento, boolean activo) {
	}

	private record Documento(Archivo archivo, String emision, String medicoNombre, String medicoMatricula) {
	}
}
