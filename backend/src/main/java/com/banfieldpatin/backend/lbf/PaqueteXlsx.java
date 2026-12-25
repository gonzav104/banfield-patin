package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/**
 * Las partes de un XLSX tal como están en el ZIP. Solo se reescriben las que se reemplazan: las demás salen con su contenido
 * original y en el mismo orden.
 */
final class PaqueteXlsx {

	static final int MAXIMO_COMPRIMIDO = 5 * 1024 * 1024;
	static final int MAXIMO_EXPANDIDO = 20 * 1024 * 1024;
	static final int MAXIMO_PARTES = 200;

	private static final String RELACIONES = "http://schemas.openxmlformats.org/package/2006/relationships";
	private static final LocalDateTime SIN_FECHA = LocalDateTime.of(1980, 1, 1, 0, 0);

	/** {@code tipo} es el último tramo del tipo de relación; {@code destino} es nulo si apunta fuera del libro. */
	record Relacion(String id, String tipo, String destino) {
	}

	/** Cuánto ocupan las fechas, los tamaños de 64 bits y la marca de Java. */
	private static final Map<Integer, Integer> CAMPOS = Map.of(0x5455, 13, 0x0001, 28, 0xcafe, 0);
	private static final int RELLENO_DE_EXCEL = 0xa220;
	private static final int FIRMA_PARTE = 0x04034b50;
	private static final int FIRMA_DESCRIPTOR = 0x08074b50;
	private static final int FIRMA_DIRECTORIO = 0x02014b50;
	private static final int FIRMA_FIN = 0x06054b50;
	private static final int LARGO_FIN = 22;
	private static final int CON_DESCRIPTOR = 8;

	private final Map<String, byte[]> partes;

	private PaqueteXlsx(Map<String, byte[]> partes) {
		this.partes = partes;
	}

	static PaqueteXlsx leer(byte[] libro) {
		if (libro.length > MAXIMO_COMPRIMIDO) {
			throw new PlantillaNoCompatibleException("El archivo supera el tamaño máximo.");
		}
		try {
			Map<String, byte[]> partes = descomprimir(libro);
			comprobarDirectorio(libro, partes);
			return new PaqueteXlsx(partes);
		} catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
			throw new PlantillaNoCompatibleException("El archivo no es un XLSX íntegro.", e);
		}
	}

	private static Map<String, byte[]> descomprimir(byte[] libro) throws IOException {
		Map<String, byte[]> partes = new LinkedHashMap<>();
		Set<String> vistas = new HashSet<>();
		int disponible = MAXIMO_EXPANDIDO;
		try (var zip = new ZipInputStream(new ByteArrayInputStream(libro))) {
			for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
				String nombre = entrada.getName();
				// Los nombres de parte no distinguen mayúsculas.
				if (!nombreValido(nombre) || !vistas.add(nombre.toLowerCase(Locale.ROOT))) {
					throw new PlantillaNoCompatibleException("El archivo tiene partes con nombres inválidos o repetidos.");
				}
				byte[] contenido = zip.readNBytes(disponible + 1);
				disponible -= contenido.length;
				if (disponible < 0 || vistas.size() > MAXIMO_PARTES) {
					throw new PlantillaNoCompatibleException("El contenido del archivo supera el máximo.");
				}
				partes.put(nombre, contenido);
			}
		}
		return partes;
	}

	private static boolean nombreValido(String nombre) {
		return nombre.chars().noneMatch(c -> c < ' ' || c == '\\' || c == ':')
				&& Arrays.stream(nombre.split("/", -1)).noneMatch(t -> t.isEmpty() || t.equals(".") || t.equals(".."));
	}

	/** Excel abre el libro por el directorio final: tiene que describir exactamente las partes que se leyeron. */
	private static void comprobarDirectorio(byte[] libro, Map<String, byte[]> partes) throws IOException {
		try (var zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(libro)).get()) {
			var entradas = Collections.list(zip.getEntries());
			boolean coincide = entradas.size() == partes.size() && entradas.stream().allMatch(entrada -> {
				byte[] contenido = partes.get(entrada.getName());
				return contenido != null && entrada.getSize() == contenido.length && entrada.getCrc() == crc(contenido);
			});
			if (!coincide) {
				throw new PlantillaNoCompatibleException("El directorio del archivo no coincide con su contenido.");
			}
			if (!sinAgregados(ByteBuffer.wrap(libro).order(ByteOrder.LITTLE_ENDIAN))) {
				throw new PlantillaNoCompatibleException("El archivo lleva datos agregados por el programa que lo comprimió.");
			}
		}
	}

	/**
	 * Un comentario, un campo adicional o unos bytes entre dos partes viajan con el archivo sin que ningún programa los muestre. Se
	 * recorre el ZIP byte por byte porque las bibliotecas rearman los campos que conocen y pierden lo que sobra.
	 */
	private static boolean sinAgregados(ByteBuffer zip) {
		int fin = zip.limit() - LARGO_FIN;
		if (zip.getInt(fin) != FIRMA_FIN) {
			return false;
		}
		int directorio = zip.getInt(fin + 16);
		// Dónde empieza cada parte y dónde termina lo que ocupa, sin contar su descriptor.
		NavigableMap<Integer, Integer> tramos = new TreeMap<>();
		Set<Integer> conDescriptor = new HashSet<>();
		int i = directorio;
		while (i < fin) {
			int nombre = corto(zip, i + 28);
			int campos = corto(zip, i + 30);
			int parte = zip.getInt(i + 42);
			int nombreLocal = corto(zip, parte + 26);
			int camposLocales = corto(zip, parte + 28);
			if (zip.getInt(i) != FIRMA_DIRECTORIO || zip.getInt(parte) != FIRMA_PARTE || nombre != nombreLocal || corto(zip, i + 32) != 0
					|| !sinCola(zip, parte + 30 + nombre + camposLocales, zip.getInt(i + 20), zip.getInt(i + 24), corto(zip, i + 10))
					|| !camposAdmitidos(zip, i + 46 + nombre, campos) || !camposAdmitidos(zip, parte + 30 + nombre, camposLocales)) {
				return false;
			}
			tramos.put(parte, parte + 30 + nombre + camposLocales + zip.getInt(i + 20));
			if ((corto(zip, i + 8) & CON_DESCRIPTOR) != 0) {
				conDescriptor.add(parte);
			}
			i += 46 + nombre + campos;
		}
		if (i != fin || tramos.isEmpty() || tramos.firstKey() != 0) {
			return false;
		}
		return tramos.entrySet().stream().allMatch(t -> {
			Integer siguiente = tramos.higherKey(t.getKey());
			int sobra = (siguiente == null ? directorio : siguiente) - t.getValue();
			return sobra == 0 || conDescriptor.contains(t.getKey()) && (sobra == 12 || sobra == 16 && zip.getInt(t.getValue()) == FIRMA_DESCRIPTOR);
		});
	}

	/** El tamaño comprimido que declara el directorio tiene que ser justo el que hace falta para obtener la parte. */
	private static boolean sinCola(ByteBuffer zip, int desde, int comprimido, int entero, int metodo) {
		if (metodo == ZipEntry.STORED) {
			return comprimido == entero;
		}
		var descompresor = new Inflater(true);
		try {
			descompresor.setInput(zip.array(), desde, comprimido);
			byte[] tramo = new byte[8192];
			while (!descompresor.finished()) {
				if (descompresor.inflate(tramo) == 0 && !descompresor.finished() || descompresor.getBytesWritten() > entero) {
					return false;
				}
			}
			return descompresor.getBytesRead() == comprimido;
		} catch (DataFormatException e) {
			return false;
		} finally {
			descompresor.end();
		}
	}

	/** Los largos del ZIP no tienen signo: con signo, uno enorme haría retroceder el recorrido. */
	private static int corto(ByteBuffer zip, int desde) {
		return Short.toUnsignedInt(zip.getShort(desde));
	}

	private static boolean camposAdmitidos(ByteBuffer zip, int desde, int largo) {
		int i = desde;
		Set<Integer> vistos = new HashSet<>();
		while (i + 4 <= desde + largo) {
			byte[] datos = new byte[corto(zip, i + 2)];
			if (i + 4 + datos.length > desde + largo) {
				return false;
			}
			zip.get(i + 4, datos);
			// Repetir un campo permitido alcanzaría para llevar cualquier texto.
			if (!vistos.add(corto(zip, i)) || !admitido(corto(zip, i), datos)) {
				return false;
			}
			i += 4 + datos.length;
		}
		return i == desde + largo;
	}

	private static boolean admitido(int campo, byte[] datos) {
		if (campo != RELLENO_DE_EXCEL) {
			return datos.length <= CAMPOS.getOrDefault(campo, -1);
		}
		// Una firma, el largo pedido y ceros.
		return datos.length >= 4 && datos[0] == 0x28 && datos[1] == (byte) 0xa0 && IntStream.range(4, datos.length).allMatch(i -> datos[i] == 0);
	}

	private static long crc(byte[] contenido) {
		var crc = new CRC32();
		crc.update(contenido);
		return crc.getValue();
	}

	/** El mismo contenido produce siempre los mismos bytes. */
	byte[] escribir() {
		var salida = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(salida)) {
			for (var parte : partes.entrySet()) {
				var entrada = new ZipEntry(parte.getKey());
				entrada.setTimeLocal(SIN_FECHA);
				zip.putNextEntry(entrada);
				zip.write(parte.getValue());
				zip.closeEntry();
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return salida.toByteArray();
	}

	PaqueteXlsx con(Map<String, Document> cambios) {
		var nuevas = new LinkedHashMap<>(partes);
		cambios.forEach((nombre, documento) -> nuevas.put(nombre, serializar(documento)));
		return new PaqueteXlsx(nuevas);
	}

	Set<String> nombres() {
		return Collections.unmodifiableSet(partes.keySet());
	}

	/** Nulo si no está. */
	byte[] contenido(String parte) {
		return partes.get(parte);
	}

	Document xml(String parte) {
		byte[] contenido = partes.get(parte);
		if (contenido == null) {
			throw new PlantillaNoCompatibleException("Falta la parte " + parte + ".");
		}
		try {
			var fabrica = DocumentBuilderFactory.newDefaultNSInstance();
			fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			fabrica.setXIncludeAware(false);
			var lector = fabrica.newDocumentBuilder();
			// Sin esto el JDK escribe el error en la salida estándar.
			lector.setErrorHandler(null);
			return lector.parse(new ByteArrayInputStream(contenido));
		} catch (SAXException | IOException | ParserConfigurationException e) {
			throw new PlantillaNoCompatibleException("La parte " + parte + " no es un XML admitido.", e);
		}
	}

	private static byte[] serializar(Document documento) {
		var salida = new ByteArrayOutputStream();
		salida.writeBytes("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n".getBytes(StandardCharsets.UTF_8));
		try {
			var transformador = TransformerFactory.newDefaultInstance().newTransformer();
			transformador.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
			transformador.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
			transformador.transform(new DOMSource(documento), new StreamResult(salida));
		} catch (TransformerException e) {
			throw new IllegalStateException(e);
		}
		return salida.toByteArray();
	}

	/** Relaciones de una parte; con {@code ""}, las del libro. Una parte puede no tener ninguna. */
	List<Relacion> relaciones(String parte) {
		int corte = parte.lastIndexOf('/') + 1;
		String nombre = parte.substring(0, corte) + "_rels/" + parte.substring(corte) + ".rels";
		if (!partes.containsKey(nombre)) {
			return List.of();
		}
		return hijos(xml(nombre).getDocumentElement(), RELACIONES, "Relationship").stream().map(r -> {
			String tipo = r.getAttribute("Type");
			boolean externa = r.getAttribute("TargetMode").equals("External");
			return new Relacion(r.getAttribute("Id"), tipo.substring(tipo.lastIndexOf('/') + 1),
					externa ? null : destino(parte, r.getAttribute("Target")));
		}).toList();
	}

	private static String destino(String parte, String destino) {
		try {
			return URI.create("/" + parte).resolve(destino).getPath().substring(1);
		} catch (IllegalArgumentException | NullPointerException | StringIndexOutOfBoundsException e) {
			throw new PlantillaNoCompatibleException("Una relación de " + parte + " no es válida.", e);
		}
	}

	static List<Element> hijos(Element padre, String espacio, String nombre) {
		List<Element> hijos = new java.util.ArrayList<>();
		for (Node n = padre.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element e && nombre.equals(e.getLocalName()) && espacio.equals(e.getNamespaceURI())) {
				hijos.add(e);
			}
		}
		return hijos;
	}
}
