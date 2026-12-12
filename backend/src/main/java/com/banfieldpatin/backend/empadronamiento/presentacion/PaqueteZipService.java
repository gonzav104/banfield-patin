package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService.Pedido;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * ZIP privado de los documentos de un trámite (U22-8 T8-2): se arma en memoria a partir del paquete actual, con las mismas
 * reglas de cada descarga, y no se guarda ni se publica. Los nombres no tienen datos personales.
 */
@Service
public class PaqueteZipService {

	/** Tope de lo que se arma en memoria; alcanza para todos los documentos de un trámite. */
	static final long MAXIMO_BYTES = 60L * 1024 * 1024;

	private final PreparacionFederativaService preparacion;
	private final DescargaDocumentoService descargas;
	private final AuditoriaService auditoria;
	private final TransactionTemplate lectura;
	private final TransactionTemplate auditada;

	/** Destino del ZIP; lo provee la capa HTTP. */
	@FunctionalInterface
	public interface Entrega {
		void escribir(byte[] contenido) throws IOException;
	}

	private final Semaphore unoPorVez = new Semaphore(1);

	public PaqueteZipService(PreparacionFederativaService preparacion, DescargaDocumentoService descargas,
			AuditoriaService auditoria, PlatformTransactionManager tx) {
		this.preparacion = preparacion;
		this.descargas = descargas;
		this.auditoria = auditoria;
		this.lectura = new TransactionTemplate(tx);
		this.lectura.setReadOnly(true);
		this.lectura.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.auditada = new TransactionTemplate(tx);
	}

	/** {@code huella} es la del paquete que ADMIN está revisando: si los datos cambiaron, no se entrega nada. */
	public void entregar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			String huella, DatosSolicitud datos, Entrega entrega) throws IOException {
		// Un paquete a la vez, hasta terminar de enviarlo: acota la memoria, que guarda los documentos completos.
		if (!unoPorVez.tryAcquire()) {
			throw new ExcepcionNegocio(HttpStatus.TOO_MANY_REQUESTS, "DESCARGA_OCUPADA",
					"Hay otras descargas en curso. Reintentá en unos segundos.");
		}
		try {
			entrega.escribir(armar(admin, deportistaId, temporadaId, tramite, huella, datos));
		} finally {
			unoPorVez.release();
		}
	}

	private byte[] armar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite,
			String huella, DatosSolicitud datos) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		PaqueteFederativo paquete = lectura
				.execute(s -> preparacion.armar(admin.escuelaId(), deportistaId, temporadaId, tramite));
		if (!paquete.huella().equals(huella)) {
			throw PreparacionFederativaService.desactualizada();
		}
		var claves = new ArrayList<String>();
		var pedidos = new ArrayList<Pedido>();
		for (var seccion : paquete.secciones()) {
			for (var campo : seccion.campos()) {
				var archivo = campo.archivo();
				if (archivo != null) {
					claves.add(campo.codigo().substring("documento.".length()).toLowerCase(java.util.Locale.ROOT)
							.replace('_', '-'));
					boolean deTutor = archivo.tutorId() != null;
					pedidos.add(new Pedido(deTutor, deTutor ? archivo.tutorId() : archivo.deportistaId(),
							archivo.documentoId()));
				}
			}
		}
		if (pedidos.isEmpty()) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "PAQUETE_SIN_DOCUMENTOS",
					"No hay documentos aprobados para este trámite.");
		}
		var archivos = descargas.leerVerificados(admin, pedidos, MAXIMO_BYTES, datos);
		var salida = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(salida)) {
			for (int i = 0; i < archivos.size(); i++) {
				String nombre = archivos.get(i).nombreArchivo();
				String extension = nombre.substring(nombre.lastIndexOf('.'));
				zip.putNextEntry(new ZipEntry("%02d-%s%s".formatted(i + 1, claves.get(i), extension)));
				zip.write(archivos.get(i).contenido());
				zip.closeEntry();
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		auditada.executeWithoutResult(s -> auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(),
				AccionAuditoria.PRESENTACION_FEDERATIVA_DESCARGADA, "DEPORTISTA", deportistaId, Map.of("temporadaId",
						temporadaId.toString(), "tramite", tramite.name(), "documentos", archivos.size()),
				datos)));
		return salida.toByteArray();
	}
}
