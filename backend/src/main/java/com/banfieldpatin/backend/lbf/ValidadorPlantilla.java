package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;
import com.banfieldpatin.backend.lbf.VerificadorLista.Cambios;
import com.banfieldpatin.backend.lbf.VerificadorLista.Impresion;

/**
 * Decide si un archivo sirve como plantilla, sin guardarlo ni modificarlo: primero el paquete, después las celdas y por último un ensayo
 * con datos sintéticos si no hubo rechazos. Junta los motivos para no descubrirlos de a uno. El antivirus es un paso aparte, de quien recibe el archivo.
 */
final class ValidadorPlantilla {

	private static final Logger log = LoggerFactory.getLogger(ValidadorPlantilla.class);
	private static final byte[] ZIP = { 'P', 'K', 3, 4 };
	private static final byte[] FIN_ZIP = { 'P', 'K', 5, 6 };
	/** Lo que ocupa el final del ZIP cuando no lleva comentario. */
	private static final int LARGO_FIN_ZIP = 22;
	/** El contenedor de los libros cifrados y del formato anterior. */
	private static final byte[] OLE = { (byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0 };

	private ValidadorPlantilla() {
	}

	static RevisionPlantilla revisar(byte[] archivo, TipoCompetencia tipo) {
		Set<Hallazgo> rechazos = new LinkedHashSet<>();
		Set<Hallazgo> avisos = new LinkedHashSet<>();
		MapaPlantilla mapa = null;
		try {
			var paquete = InspectorPaquete.revisar(abrir(archivo));
			rechazos.addAll(paquete.rechazos());
			avisos.addAll(paquete.avisos());
			if (paquete.abrible()) {
				var celdas = celdas(archivo, tipo);
				rechazos.addAll(celdas.rechazos());
				avisos.addAll(celdas.avisos());
				mapa = celdas.mapa();
				if (rechazos.isEmpty()) {
					ensayar(archivo, mapa);
				}
			}
		} catch (NoSirve e) {
			// Si ya se sabe qué tiene de más, eso explica que no se pueda abrir.
			if (rechazos.isEmpty() || !e.hallazgo.mensaje().equals(InspectorPaquete.DANIADO)) {
				rechazos.add(e.hallazgo);
			}
		} catch (RuntimeException | StackOverflowError e) {
			// Lo trae alguien de afuera: pase lo que pase, la respuesta es un rechazo.
			registrar(e);
			rechazos.add(new Hallazgo(Motivo.ARCHIVO, InspectorPaquete.DANIADO));
		}
		return new RevisionPlantilla(mapa, List.copyOf(rechazos), List.copyOf(avisos));
	}

	/** Para distinguir un archivo roto de un error propio: qué falló y dónde. Nunca el mensaje, que puede repetir contenido. */
	static void registrar(Throwable e) {
		String propio = ValidadorPlantilla.class.getPackageName();
		Throwable origen = e;
		while (origen.getCause() != null && origen.getCause() != origen) {
			origen = origen.getCause();
		}
		String lugar = Arrays.stream(origen.getStackTrace()).filter(t -> t.getClassName().startsWith(propio)).findFirst()
				.map(t -> t.getFileName() + ":" + t.getLineNumber()).orElse("un lugar desconocido");
		log.warn("Plantilla rechazada por {} en {}", origen.getClass().getSimpleName(), lugar);
	}

	private static final class NoSirve extends Exception {

		private final transient Hallazgo hallazgo;

		NoSirve(Motivo motivo, String mensaje) {
			super(mensaje, null, false, false);
			this.hallazgo = new Hallazgo(motivo, mensaje);
		}
	}

	private static PaqueteXlsx abrir(byte[] archivo) throws NoSirve {
		if (archivo.length > PaqueteXlsx.MAXIMO_COMPRIMIDO) {
			throw new NoSirve(Motivo.ARCHIVO, "El archivo supera los 5 MB.");
		}
		if (empieza(archivo, 0, OLE)) {
			throw new NoSirve(Motivo.ARCHIVO, "El archivo tiene contraseña o usa el formato anterior (.xls). Guardalo sin contraseña como Libro de Excel (.xlsx).");
		}
		if (!empieza(archivo, 0, ZIP)) {
			throw new NoSirve(Motivo.ARCHIVO, InspectorPaquete.NO_ES_UN_LIBRO);
		}
		// Un comentario o cualquier otra cosa después del final no la vería nadie.
		if (!empieza(archivo, archivo.length - LARGO_FIN_ZIP, FIN_ZIP)) {
			throw new NoSirve(Motivo.ARCHIVO, InspectorPaquete.DANIADO);
		}
		try {
			return PaqueteXlsx.leer(archivo);
		} catch (PlantillaNoCompatibleException e) {
			throw new NoSirve(Motivo.ARCHIVO, e.getMessage() + " " + InspectorPaquete.DANIADO);
		}
	}

	private static boolean empieza(byte[] archivo, int desde, byte[] firma) {
		return desde >= 0 && archivo.length >= desde + firma.length && Arrays.equals(archivo, desde, desde + firma.length, firma, 0, firma.length);
	}

	private static InspectorCeldas.Resultado celdas(byte[] archivo, TipoCompetencia tipo) throws NoSirve {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(archivo))) {
			var paquete = PaqueteXlsx.leer(archivo);
			// POI se queda con la última de dos celdas repetidas: la hoja tiene que venir en orden.
			libro.forEach(hoja -> HojaXlsx.abrir(paquete, hoja.getSheetName()));
			return InspectorCeldas.revisar(libro, tipo);
		} catch (IOException | RuntimeException e) {
			// Sin la causa: POI repite en sus mensajes el contenido de las celdas.
			registrar(e);
			throw new NoSirve(Motivo.ARCHIVO, InspectorPaquete.DANIADO);
		}
	}

	/** Completa todas las celdas y agrega una fila con datos inventados, y pasa el resultado por el mismo verificador que una lista real. */
	private static void ensayar(byte[] archivo, MapaPlantilla mapa) throws NoSirve {
		try {
			var cambios = ensayo(mapa);
			VerificadorLista.comprobar(archivo, ListaNacional.aplicar(archivo, cambios), cambios);
		} catch (PlantillaNoCompatibleException | IllegalArgumentException e) {
			String motivo = e.getMessage();
			// El nombre de una parte también es contenido del archivo.
			throw new NoSirve(Motivo.ESTRUCTURA, "La prueba con datos sintéticos no salió bien. "
					+ (motivo == null || motivo.contains(" parte ") ? "El archivo cambia algo que no debería." : motivo));
		} catch (RuntimeException e) {
			registrar(e);
			throw new NoSirve(Motivo.ESTRUCTURA, "La prueba con datos sintéticos no salió bien.");
		}
	}

	private static Cambios ensayo(MapaPlantilla mapa) {
		var fecha = LocalDate.of(2000, 1, 1);
		var c = mapa.columnas();
		Map<String, Object> valores = new LinkedHashMap<>();
		Map<String, String> licencias = new LinkedHashMap<>();
		Map<String, String> fechas = new LinkedHashMap<>();
		valores.put(mapa.emision(), fecha);
		List.of(mapa.institucion(), mapa.evento(), mapa.organizador(), mapa.categoria()).forEach(celda -> valores.put(celda, "Dato de prueba"));
		for (int fila = mapa.primeraFila(); fila <= mapa.finDeTabla() + 1; fila++) {
			long orden = fila - mapa.primeraFila() + 1L;
			if (orden <= mapa.capacidad() + 1) {
				valores.put(c.orden() + fila, orden);
				valores.put(c.numero() + fila, orden);
				valores.put(c.categoria() + fila, "Dato de prueba");
			}
			valores.put(c.nombre() + fila, "Persona de prueba");
			valores.put(c.nacimiento() + fila, fecha);
			valores.put(c.documento() + fila, orden);
			fechas.put(c.nacimiento() + fila, "dd/mm/yyyy");
			licencias.put(c.licencia() + fila, "+" + c.documento() + fila);
		}
		return new Cambios(mapa.hoja(), mapa.ultimaFila(), 1, valores, licencias, fechas, Map.of(), Set.of(),
				new Impresion(0.25, mapa.titulos(), List.of(mapa.primeraFila())));
	}
}
