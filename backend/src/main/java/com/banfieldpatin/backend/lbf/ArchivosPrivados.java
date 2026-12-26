package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.documentos.almacen.FalloAlmacenDocumentos;

/**
 * Libros de Excel en el almacenamiento privado: listas confirmadas y plantillas. Al guardar los vuelve a leer y al entregar comprueba tamaño
 * y huella contra el registro. Se usa fuera de toda transacción.
 */
final class ArchivosPrivados {

	static final String TIPO_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private final ObjectProvider<AlmacenDocumentos> almacenes;

	ArchivosPrivados(ObjectProvider<AlmacenDocumentos> almacenes) {
		this.almacenes = almacenes;
	}

	DestinoPreparado guardar(byte[] bytes) {
		AlmacenDocumentos almacen = almacen();
		try {
			DestinoPreparado destino = almacen.prepararDestino();
			almacen.crear(destino, new ByteArrayInputStream(bytes), bytes.length, TIPO_XLSX);
			if (!sha256(bytes).equals(sha256(almacen.leer(destino, bytes.length).contenido()))) {
				throw noDisponible();
			}
			return destino;
		}
		catch (FalloAlmacenDocumentos fallo) {
			throw noDisponible();
		}
	}

	/** Los bytes exactos que se guardaron, o nada. */
	byte[] leer(String bucket, UUID objeto, long tamanio, String sha256) {
		return leer(bucket, objeto, tamanio, sha256, tamanio, ArchivosPrivados::noDisponible);
	}

	/**
	 * {@code alterado}: qué se informa si el almacenamiento responde, pero con otro contenido. El almacenamiento no entrega más de
	 * {@code maximo}: tiene que superar a {@code tamanio} para reconocer un archivo que creció.
	 */
	byte[] leer(String bucket, UUID objeto, long tamanio, String sha256, long maximo, Supplier<ExcepcionNegocio> alterado) {
		byte[] bytes;
		try {
			bytes = almacen().leer(DestinoPreparado.desdeRegistro(bucket, objeto), maximo).contenido();
		}
		catch (FalloAlmacenDocumentos fallo) {
			throw noDisponible();
		}
		if (bytes.length != tamanio || !sha256(bytes).equals(sha256)) {
			throw alterado.get();
		}
		return bytes;
	}

	static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	static ExcepcionNegocio noDisponible() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "ALMACEN_NO_DISPONIBLE",
				"El archivo de listas no está disponible.");
	}

	private AlmacenDocumentos almacen() {
		AlmacenDocumentos almacen = almacenes.getIfAvailable();
		if (almacen == null) {
			throw noDisponible();
		}
		return almacen;
	}
}
