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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
	private static final String TIPO_DE_PARTE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
	private static final String TIPO_DE_PROPIEDADES = RELACIONES + "/metadata/";
	private static final LocalDateTime SIN_FECHA = LocalDateTime.of(1980, 1, 1, 0, 0);

	/**
	 * {@code tipo} es el último tramo del tipo de relación, y {@code oficial}, si el resto también es el de la norma: con otro, Excel y las
	 * bibliotecas no la reconocen. {@code destino} es nulo si apunta fuera del libro.
	 */
	record Relacion(String id, String tipo, boolean oficial, String destino) {
	}

	private static final int TAMANIOS_DE_64_BITS = 0x0001;
	private static final int FECHAS = 0x5455;
	/** Cuánto ocupan las fechas, los tamaños de 64 bits y la marca de Java. */
	private static final Map<Integer, Integer> CAMPOS = Map.of(FECHAS, 13, TAMANIOS_DE_64_BITS, 28, 0xcafe, 0);
	private static final int RELLENO_DE_EXCEL = 0xa220;
	private static final int FIRMA_PARTE = 0x04034b50;
	private static final int FIRMA_DESCRIPTOR = 0x08074b50;
	private static final int FIRMA_DIRECTORIO = 0x02014b50;
	private static final int FIRMA_FIN = 0x06054b50;
	private static final int LARGO_FIN = 22;
	private static final int FIRMA_ANUNCIO_64 = 0x07064b50;
	private static final int LARGO_ANUNCIO_64 = 20;
	private static final int CON_DESCRIPTOR = 8;
	/** Nivel de compresión, descriptor y nombres en UTF-8. Las demás cambian cómo se lee la parte. */
	private static final int OPCIONES = 0x080e;
	/** El tamaño está en el campo adicional. */
	private static final int EN_64_BITS = -1;
	private static final String NO_COINCIDE = "El directorio del archivo no coincide con su contenido.";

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
				throw new PlantillaNoCompatibleException(NO_COINCIDE);
			}
			var bytes = ByteBuffer.wrap(libro).order(ByteOrder.LITTLE_ENDIAN);
			if (!sinAgregados(bytes, entradas(bytes))) {
				throw new PlantillaNoCompatibleException("El archivo lleva datos agregados por el programa que lo comprimió.");
			}
		}
	}

	/** Una parte según el directorio final. {@code datos} es dónde empieza su contenido. */
	private record Entrada(int central, int local, int opciones, int crc, int comprimido, int entero, int datos) {

		int fin() {
			return datos + comprimido;
		}
	}

	/**
	 * El ZIP repite casi todo: junto a cada parte y en el directorio final. Unos programas leen una copia y otros la otra; si no dicen lo
	 * mismo, se revisaría un contenido y Excel mostraría otro.
	 */
	private static List<Entrada> entradas(ByteBuffer zip) {
		int fin = zip.limit() - LARGO_FIN;
		int directorio = zip.getInt(fin + 16);
		List<Entrada> entradas = new ArrayList<>();
		Set<Integer> locales = new HashSet<>();
		int i = directorio;
		while (i < fin) {
			int local = zip.getInt(i + 42);
			int nombre = corto(zip, i + 28);
			var entrada = new Entrada(i, local, corto(zip, i + 8), zip.getInt(i + 16), zip.getInt(i + 20), zip.getInt(i + 24),
					local + 30 + nombre + corto(zip, local + 28));
			if (!locales.add(local) || !coincide(zip, entrada, nombre)) {
				throw new PlantillaNoCompatibleException(NO_COINCIDE);
			}
			entradas.add(entrada);
			i += 46 + nombre + corto(zip, i + 30) + corto(zip, i + 32);
		}
		// El anuncio de un directorio de 64 bits iría justo antes del final: hay bibliotecas que le creen a ese y no a este.
		boolean cierra = zip.getInt(fin) == FIRMA_FIN && corto(zip, fin + 20) == 0 && zip.getInt(fin - LARGO_ANUNCIO_64) != FIRMA_ANUNCIO_64 && i == fin && zip.getInt(fin + 4) == 0 && corto(zip, fin + 8) == entradas.size()
				&& corto(zip, fin + 10) == entradas.size() && zip.getInt(fin + 12) == fin - directorio;
		if (!cierra) {
			throw new PlantillaNoCompatibleException(NO_COINCIDE);
		}
		entradas.sort(Comparator.comparingInt(Entrada::local));
		return entradas;
	}

	private static boolean coincide(ByteBuffer zip, Entrada e, int nombre) {
		boolean conDescriptor = (e.opciones() & CON_DESCRIPTOR) != 0;
		return zip.getInt(e.central()) == FIRMA_DIRECTORIO && zip.getInt(e.local()) == FIRMA_PARTE && (e.opciones() & ~OPCIONES) == 0
				&& corto(zip, e.local() + 6) == e.opciones() && corto(zip, e.local() + 8) == corto(zip, e.central() + 10)
				&& corto(zip, e.local() + 26) == nombre && zip.slice(e.local() + 30, nombre).equals(zip.slice(e.central() + 46, nombre))
				&& repite(zip.getInt(e.local() + 14), e.crc(), conDescriptor)
				&& (zip.getInt(e.local() + 18) == EN_64_BITS || repite(zip.getInt(e.local() + 18), e.comprimido(), conDescriptor))
				&& (zip.getInt(e.local() + 22) == EN_64_BITS || repite(zip.getInt(e.local() + 22), e.entero(), conDescriptor))
				// Un solo disco, y si es texto o no.
				&& corto(zip, e.central() + 34) == 0 && corto(zip, e.central() + 36) <= 1;
	}

	/** Quien escribe sin conocer todavía el tamaño deja un cero y lo anota después de la parte. */
	private static boolean repite(int valor, int esperado, boolean conDescriptor) {
		return valor == esperado || conDescriptor && valor == 0;
	}

	/**
	 * Un comentario, un campo adicional o unos bytes entre dos partes viajan con el archivo sin que ningún programa los muestre. Se
	 * recorre el ZIP byte por byte porque las bibliotecas rearman los campos que conocen y pierden lo que sobra.
	 */
	private static boolean sinAgregados(ByteBuffer zip, List<Entrada> entradas) {
		int directorio = zip.getInt(zip.limit() - LARGO_FIN + 16);
		int esperado = 0;
		for (int n = 0; n < entradas.size(); n++) {
			var e = entradas.get(n);
			int nombre = corto(zip, e.central() + 28);
			if (e.local() != esperado || corto(zip, e.central() + 32) != 0 || !camposAdmitidos(zip, e.central() + 46 + nombre, corto(zip, e.central() + 30), e)
					|| !camposAdmitidos(zip, e.local() + 30 + nombre, corto(zip, e.local() + 28), e)) {
				return false;
			}
			esperado = n + 1 < entradas.size() ? entradas.get(n + 1).local() : directorio;
			if (e.fin() != esperado && !esDescriptor(zip, e, esperado - e.fin())) {
				return false;
			}
		}
		// Recién con los tramos en orden y sin superponerse: así ningún contenido se descomprime dos veces.
		return !entradas.isEmpty() && entradas.stream().allMatch(e -> sinCola(zip, e.datos(), e.comprimido(), e.entero(), corto(zip, e.central() + 10)));
	}

	/** El CRC y los tamaños, con una firma adelante o sin ella. */
	private static boolean esDescriptor(ByteBuffer zip, Entrada e, int largo) {
		int desde = e.fin() + largo - 12;
		return (e.opciones() & CON_DESCRIPTOR) != 0 && (largo == 12 || largo == 16 && zip.getInt(e.fin()) == FIRMA_DESCRIPTOR) && zip.getInt(desde) == e.crc()
				&& zip.getInt(desde + 4) == e.comprimido() && zip.getInt(desde + 8) == e.entero();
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

	private static boolean camposAdmitidos(ByteBuffer zip, int desde, int largo, Entrada entrada) {
		int i = desde;
		Set<Integer> vistos = new HashSet<>();
		while (i + 4 <= desde + largo) {
			byte[] datos = new byte[corto(zip, i + 2)];
			if (i + 4 + datos.length > desde + largo) {
				return false;
			}
			zip.get(i + 4, datos);
			// Repetir un campo permitido alcanzaría para llevar cualquier texto.
			if (!vistos.add(corto(zip, i)) || !admitido(corto(zip, i), datos, entrada)) {
				return false;
			}
			i += 4 + datos.length;
		}
		return i == desde + largo;
	}

	private static boolean admitido(int campo, byte[] datos, Entrada entrada) {
		if (campo == TAMANIOS_DE_64_BITS && !repiteTamanios(ByteBuffer.wrap(datos).order(ByteOrder.LITTLE_ENDIAN), entrada)) {
			return false;
		}
		// Cuáles de las tres fechas trae, y cuatro bytes por cada una.
		if (campo == FECHAS && (datos.length % 4 != 1 || (datos[0] & ~7) != 0)) {
			return false;
		}
		if (campo != RELLENO_DE_EXCEL) {
			return datos.length <= CAMPOS.getOrDefault(campo, -1);
		}
		// Una firma, el largo pedido y ceros.
		return datos.length >= 4 && datos[0] == 0x28 && datos[1] == (byte) 0xa0 && IntStream.range(4, datos.length).allMatch(i -> datos[i] == 0);
	}

	/** Los tamaños, la posición y el disco otra vez, o ceros. */
	private static boolean repiteTamanios(ByteBuffer datos, Entrada entrada) {
		while (datos.remaining() >= Long.BYTES) {
			long valor = datos.getLong();
			if (valor != 0 && valor != entrada.entero() && valor != entrada.comprimido() && valor != entrada.local()) {
				return false;
			}
		}
		return !datos.hasRemaining() || datos.remaining() == Integer.BYTES && datos.getInt() == 0;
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
			String completo = r.getAttribute("Type");
			String tipo = completo.substring(completo.lastIndexOf('/') + 1);
			boolean externa = r.getAttribute("TargetMode").equals("External");
			return new Relacion(r.getAttribute("Id"), tipo, completo.equals((tipo.equals("core-properties") ? TIPO_DE_PROPIEDADES : TIPO_DE_PARTE) + tipo),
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
		List<Element> hijos = new ArrayList<>();
		for (Node n = padre.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element e && nombre.equals(e.getLocalName()) && espacio.equals(e.getNamespaceURI())) {
				hijos.add(e);
			}
		}
		return hijos;
	}
}
