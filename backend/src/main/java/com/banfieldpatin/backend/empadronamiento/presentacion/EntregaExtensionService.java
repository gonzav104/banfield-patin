package com.banfieldpatin.backend.empadronamiento.presentacion;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService.Pedido;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService.Verificado;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Entrega a la extensión los datos y documentos de un envío habilitado (U22-8 T8-4). Cada entrega vuelve a validar el
 * envío, la huella revisada y los requisitos, y queda auditada: entregar un archivo es transmitirlo a la federación.
 */
@Service
@EnableConfigurationProperties(FormulariosFederativosPropiedades.class)
public class EntregaExtensionService {

	private final PreparacionFederativaService preparacion;
	private final DescargaDocumentoService descargas;
	private final AuditoriaService auditoria;
	private final EmpadronamientoPropiedades propiedades;
	private final FormulariosFederativosPropiedades formularios;
	private final TransactionTemplate lectura;
	private final TransactionTemplate auditada;
	private final Semaphore unoPorVez = new Semaphore(1);

	/** Destino de un documento; lo provee la capa HTTP. */
	@FunctionalInterface
	public interface Destino {
		void escribir(Verificado documento) throws IOException;
	}

	public EntregaExtensionService(PreparacionFederativaService preparacion, DescargaDocumentoService descargas,
			AuditoriaService auditoria, EmpadronamientoPropiedades propiedades,
			FormulariosFederativosPropiedades formularios, PlatformTransactionManager tx) {
		this.preparacion = preparacion;
		this.descargas = descargas;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.formularios = formularios;
		this.lectura = new TransactionTemplate(tx);
		this.lectura.setReadOnly(true);
		this.lectura.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.auditada = new TransactionTemplate(tx);
	}

	public EntregaExtension datos(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			UUID envioId, DatosSolicitud solicitud) {
		PaqueteFederativo paquete = habilitado(admin, deportistaId, temporadaId, tramite, envioId);
		PerfilFormulario perfil = PerfilFormulario.de(tramite, paquete.anio())
				.orElseThrow(PreparacionFederativaService::sinPerfil);
		Map<String, String> tipos = perfil.secciones().stream().flatMap(s -> s.campos().stream())
				.collect(Collectors.toMap(PerfilFormulario.Campo::clave, PerfilFormulario.Campo::tipo));
		var valores = new LinkedHashMap<String, String>();
		var paginas = paquete.secciones().stream().map(s -> new EntregaExtension.Pagina(s.titulo(),
				s.campos().stream().map(c -> {
					if (c.valor() != null) {
						valores.put(c.codigo(), c.valor());
					}
					return new EntregaExtension.Pregunta(c.rotulo(), tipos.get(c.codigo()), c.valor(), c.obligatorio(),
							c.archivo() == null ? null : c.archivo().documentoId());
				}).toList())).toList();
		String id = formularios.id(tramite, perfil.idFormulario());
		auditar(admin, envioId, deportistaId, temporadaId, tramite, null, solicitud);
		return new EntregaExtension(envioId, paquete.huella(), tramite,
				valores.getOrDefault("deportista.apellidos", "") + ", " + valores.getOrDefault("deportista.nombres", ""),
				new EntregaExtension.Formulario(id, perfil.formulario(), FormulariosFederativosPropiedades.enlace(id),
						formularios.reemplazado(tramite)),
				paginas);
	}

	/**
	 * Entrega un documento del envío con las verificaciones de su descarga. Uno por vez hasta terminar de escribirlo: acota
	 * la memoria, que guarda el archivo completo.
	 */
	public void entregarDocumento(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			UUID envioId, UUID documentoId, DatosSolicitud solicitud, Destino destino) throws IOException {
		if (!unoPorVez.tryAcquire()) {
			throw new ExcepcionNegocio(HttpStatus.TOO_MANY_REQUESTS, "DESCARGA_OCUPADA",
					"Hay otras descargas en curso. Reintentá en unos segundos.");
		}
		try {
			destino.escribir(documento(admin, deportistaId, temporadaId, tramite, envioId, documentoId, solicitud));
		} finally {
			unoPorVez.release();
		}
	}

	private Verificado documento(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			UUID envioId, UUID documentoId, DatosSolicitud solicitud) {
		PaqueteFederativo paquete = habilitado(admin, deportistaId, temporadaId, tramite, envioId);
		var archivo = paquete.secciones().stream().flatMap(s -> s.campos().stream()).map(PaqueteFederativo.Campo::archivo)
				.filter(a -> a != null && a.documentoId().equals(documentoId)).findFirst()
				.orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "DOCUMENTO_NO_ENCONTRADO",
						"El documento no existe."));
		boolean deTutor = archivo.tutorId() != null;
		Verificado verificado = descargas.leerVerificados(admin,
				List.of(new Pedido(deTutor, deTutor ? archivo.tutorId() : archivo.deportistaId(), documentoId)),
				PaqueteZipService.MAXIMO_BYTES, solicitud).getFirst();
		auditar(admin, envioId, deportistaId, temporadaId, tramite, documentoId, solicitud);
		return verificado;
	}

	private PaqueteFederativo habilitado(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, UUID envioId) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		PaqueteFederativo paquete = lectura
				.execute(s -> preparacion.armar(admin.escuelaId(), deportistaId, temporadaId, tramite));
		var envio = paquete.envio();
		// Un resultado incierto, confirmado o anulado no entrega nada: así no se completa dos veces el mismo trámite.
		if (envio == null || !envio.id().equals(envioId) || !"EN_ENVIO".equals(envio.estado())) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "ENVIO_NO_HABILITADO",
					"Este envío no está habilitado para completar el formulario.");
		}
		if (envio.datosCambiados()) {
			throw PreparacionFederativaService.desactualizada();
		}
		if (!paquete.listo()) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "PREPARACION_INCOMPLETA",
					"Faltan requisitos o datos del formulario.");
		}
		return paquete;
	}

	private void auditar(UsuarioAutenticado admin, UUID envioId, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, UUID documentoId, DatosSolicitud solicitud) {
		var detalle = new LinkedHashMap<String, Object>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		detalle.put("tramite", tramite.name());
		detalle.put("copiaDePrueba", formularios.reemplazado(tramite));
		if (documentoId != null) {
			detalle.put("documentoId", documentoId.toString());
		}
		auditada.executeWithoutResult(s -> auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(),
				AccionAuditoria.PRESENTACION_FEDERATIVA_ENTREGADA, "ENVIO_FEDERATIVO", envioId, detalle, solicitud)));
	}
}
