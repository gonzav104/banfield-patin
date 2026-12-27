package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/**
 * Comprueba que unos bytes son un libro de Excel sano y fiel a su plantilla oficial: primero el paquete OOXML, sin POI, y
 * después el libro abierto con POI. Una firma «PK» no alcanza: la tiene cualquier ZIP, aunque esté truncado.
 */
public final class LibroVerificado {

	private static final String RELACIONES = "http://schemas.openxmlformats.org/package/2006/relationships";
	private static final String TIPOS = "http://schemas.openxmlformats.org/package/2006/content-types";

	private LibroVerificado() {
	}

	public static void comprobar(byte[] bytes, TipoCompetencia tipo, int deportistas) throws Exception {
		paquete(bytes);
		var plantilla = PlantillaAnual.para(2026, tipo);
		int extra = Math.max(0, deportistas - plantilla.mapa.capacidad());
		try (var original = new XSSFWorkbook(new ByteArrayInputStream(plantilla.abrir()));
				var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			assertThat(libro.getNumberOfSheets()).isEqualTo(original.getNumberOfSheets());
			assertThat(libro.getAllPictures()).hasSameSizeAs(original.getAllPictures());
			for (int i = 0; i < original.getAllPictures().size(); i++) {
				assertThat(libro.getAllPictures().get(i).getData()).isEqualTo(original.getAllPictures().get(i).getData());
			}
			for (int i = 0; i < original.getNumberOfSheets(); i++) {
				XSSFSheet antes = original.getSheetAt(i);
				XSSFSheet ahora = libro.getSheetAt(i);
				boolean escrita = antes.getSheetName().equals(plantilla.mapa.hoja());
				assertThat(ahora.getSheetName()).isEqualTo(antes.getSheetName());
				assertThat(libro.getSheetVisibility(i)).isEqualTo(original.getSheetVisibility(i));
				impresion(antes, ahora, escrita && tipo == TipoCompetencia.NACIONAL);
				// Los cortes de APM se comprueban en ListaExcelApmTest: su plantilla ya ocupa más de una página.
				if (!escrita || tipo == TipoCompetencia.NACIONAL) {
					assertThat(ahora.getRowBreaks()).isEqualTo(antes.getRowBreaks());
				}
				assertThat(imagenes(ahora)).isEqualTo(imagenes(antes));
				int primeraDelPie = plantilla.mapa.primeraFila() + plantilla.mapa.capacidad() - 1;
				assertThat(ahora.getMergedRegions()).extracting(CellRangeAddress::formatAsString)
						.containsExactlyInAnyOrderElementsOf(antes.getMergedRegions().stream()
								.map(m -> desplazada(m, escrita && m.getFirstRow() >= primeraDelPie ? extra : 0)).toList());
				formulas(antes, ahora, escrita, escrita && tipo == TipoCompetencia.NACIONAL ? extra : 0);
				celdas(libro, ahora);
			}
			assertThat(libro.getSheetName(libro.getActiveSheetIndex())).isEqualTo(plantilla.mapa.hoja());
			assertThat(libro.getSheet(plantilla.mapa.hoja()).getRow(plantilla.mapa.primeraFila() + deportistas - 2)
					.getCell(tipo == TipoCompetencia.APM ? 3 : 4).getStringCellValue()).isNotBlank();
		}
	}

	private static String desplazada(CellRangeAddress m, int filas) {
		return new CellRangeAddress(m.getFirstRow() + filas, m.getLastRow() + filas, m.getFirstColumn(), m.getLastColumn())
				.formatAsString();
	}

	private static void impresion(XSSFSheet antes, XSSFSheet ahora, boolean ajustada) {
		for (PageMargin margen : PageMargin.values()) {
			boolean lateral = ajustada && (margen == PageMargin.LEFT || margen == PageMargin.RIGHT);
			assertThat(ahora.getMargin(margen)).as("margen %s", margen).isEqualTo(lateral ? 0.25 : antes.getMargin(margen));
		}
		var a = antes.getPrintSetup();
		var b = ahora.getPrintSetup();
		assertThat(List.of(b.getPaperSize(), b.getOrientation(), b.getScale(), b.getFitWidth(), b.getFitHeight()))
				.isEqualTo(List.of(a.getPaperSize(), a.getOrientation(), a.getScale(), a.getFitWidth(), ajustada ? 0 : a.getFitHeight()));
		assertThat(ahora.getFitToPage()).isEqualTo(ajustada || antes.getFitToPage());
		assertThat(ahora.getHorizontallyCenter()).isEqualTo(antes.getHorizontallyCenter());
		assertThat(ahora.getHeader().getCenter()).isEqualTo(antes.getHeader().getCenter());
		assertThat(ahora.getFooter().getCenter()).isEqualTo(antes.getFooter().getCenter());
		for (int columna = 0; columna < 26; columna++) {
			assertThat(ahora.getColumnWidth(columna)).as("ancho de la columna %s", columna)
					.isEqualTo(antes.getColumnWidth(columna));
		}
	}

	/** Dónde está cada imagen: fila, columna y tamaño. */
	private static List<String> imagenes(XSSFSheet hoja) {
		var dibujo = hoja.getDrawingPatriarch();
		return dibujo == null ? List.of() : dibujo.getShapes().stream().map(XSSFPicture.class::cast).map(p -> {
			XSSFClientAnchor ancla = p.getClientAnchor();
			return p.getPictureData().getPackagePart().getPartName().getName() + "@" + ancla.getRow1() + ":" + ancla.getCol1() + "+" + ancla.getDx1()
					+ "," + ancla.getDy1() + " " + p.getImageDimension();
		}).toList();
	}

	/**
	 * Ninguna fórmula da error. En la hoja que se escribe cada una trae guardado el mismo resultado que da recalcularla; las
	 * demás hojas conservan las de la plantilla, que en la auxiliar de APM vienen sin resultado y Excel calcula al abrir.
	 */
	private static void formulas(XSSFSheet antes, XSSFSheet ahora, boolean escrita, int agregadas) {
		var evaluador = ahora.getWorkbook().getCreationHelper().createFormulaEvaluator();
		int cantidad = 0;
		for (var fila : ahora) {
			for (var celda : fila) {
				assertThat(celda.getCellType()).as("%s", celda.getAddress()).isNotEqualTo(CellType.ERROR);
				if (celda.getCellType() != CellType.FORMULA) {
					continue;
				}
				cantidad++;
				var resultado = evaluador.evaluate(celda);
				assertThat(resultado.getCellType()).as("%s", celda.getAddress()).isEqualTo(CellType.NUMERIC);
				if (escrita) {
					assertThat(celda.getNumericCellValue()).isEqualTo(resultado.getNumberValue());
				}
				else {
					assertThat(celda.getCellFormula())
							.isEqualTo(antes.getRow(celda.getRowIndex()).getCell(celda.getColumnIndex()).getCellFormula());
				}
			}
		}
		assertThat(cantidad).as("fórmulas de %s", ahora.getSheetName()).isEqualTo(cantidadDeFormulas(antes) + agregadas);
	}

	/** Lo que Excel rechaza y POI tolera: filas o celdas fuera de orden y textos compartidos que no existen. */
	private static void celdas(XSSFWorkbook libro, XSSFSheet hoja) {
		int textos = libro.getSharedStringSource().getUniqueCount();
		long filaAnterior = 0;
		for (var fila : hoja.getCTWorksheet().getSheetData().getRowList()) {
			assertThat(fila.getR()).as("orden de filas").isGreaterThan(filaAnterior);
			filaAnterior = fila.getR();
			int columnaAnterior = -1;
			for (var celda : fila.getCList()) {
				var referencia = new CellReference(celda.getR());
				assertThat(referencia.getRow() + 1L).isEqualTo(filaAnterior);
				assertThat((int) referencia.getCol()).as("orden de celdas").isGreaterThan(columnaAnterior);
				columnaAnterior = referencia.getCol();
				if (celda.getT() == STCellType.S) {
					assertThat(Integer.parseInt(celda.getV())).as("texto de %s", celda.getR()).isBetween(0, textos - 1);
				}
			}
		}
	}

	private static int cantidadDeFormulas(XSSFSheet hoja) {
		int cantidad = 0;
		for (var fila : hoja) {
			for (var celda : fila) {
				cantidad += celda.getCellType() == CellType.FORMULA ? 1 : 0;
			}
		}
		return cantidad;
	}

	/** Paquete completo: ZIP legible hasta el final, XML bien formado, tipos declarados y relaciones sin destinos ausentes. */
	private static void paquete(byte[] bytes) throws Exception {
		Map<String, byte[]> partes = partes(bytes);
		assertThat(partes).containsKeys("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml");
		Map<String, String> porExtension = new LinkedHashMap<>();
		Map<String, String> porParte = new LinkedHashMap<>();
		for (Element e : hijos(xml(partes.get("[Content_Types].xml")), TIPOS, "Default")) {
			porExtension.put(e.getAttribute("Extension").toLowerCase(), e.getAttribute("ContentType"));
		}
		for (Element e : hijos(xml(partes.get("[Content_Types].xml")), TIPOS, "Override")) {
			porParte.put(e.getAttribute("PartName").substring(1), e.getAttribute("ContentType"));
		}
		assertThat(partes.keySet()).containsAll(porParte.keySet());
		assertThat(porParte.get("xl/workbook.xml")).isEqualTo(ListaVersionService.TIPO_XLSX + ".main+xml");
		for (String nombre : partes.keySet()) {
			if (nombre.endsWith(".xml") || nombre.endsWith(".rels")) {
				xml(partes.get(nombre));
			}
			if (!nombre.equals("[Content_Types].xml")) {
				assertThat(porParte.containsKey(nombre)
						|| porExtension.containsKey(nombre.substring(nombre.lastIndexOf('.') + 1).toLowerCase()))
						.as("tipo declarado de %s", nombre).isTrue();
			}
			if (nombre.endsWith(".rels")) {
				String origen = "/" + nombre.replace("_rels/", "").replaceAll("\\.rels$", "");
				for (Element r : hijos(xml(partes.get(nombre)), RELACIONES, "Relationship")) {
					if (!"External".equals(r.getAttribute("TargetMode"))) {
						assertThat(partes).as("destino de %s", nombre)
								.containsKey(URI.create(origen).resolve(r.getAttribute("Target")).getPath().substring(1));
					}
				}
			}
		}
	}

	/**
	 * {@link ZipInputStream} valida el CRC de cada parte al leerla entera, pero no mira el directorio final, que es el que usa
	 * Excel: se comprueba que cierre el archivo y que declare las mismas partes, con su tamaño y su CRC.
	 */
	private static Map<String, byte[]> partes(byte[] bytes) throws IOException {
		Map<String, byte[]> partes = new LinkedHashMap<>();
		try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
			for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
				assertThat(partes.put(entrada.getName(), zip.readAllBytes())).as("parte repetida").isNull();
			}
		}
		assertThat(bytes.length).isGreaterThan(22);
		assertThat(ByteBuffer.wrap(bytes, bytes.length - 22, 4).getInt()).as("cierre del ZIP").isEqualTo(0x504b0506);
		try (var directorio = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()) {
			var declaradas = Collections.list(directorio.getEntries());
			assertThat(declaradas).extracting(ZipArchiveEntry::getName).containsExactlyInAnyOrderElementsOf(partes.keySet());
			for (var entrada : declaradas) {
				var crc = new CRC32();
				crc.update(partes.get(entrada.getName()));
				assertThat(entrada.getCrc()).as("CRC de %s", entrada.getName()).isEqualTo(crc.getValue());
				assertThat(entrada.getSize()).isEqualTo(partes.get(entrada.getName()).length);
			}
		}
		return partes;
	}

	private static Document xml(byte[] contenido) throws Exception {
		var fabrica = DocumentBuilderFactory.newInstance();
		fabrica.setNamespaceAware(true);
		fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		return fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(contenido));
	}

	private static List<Element> hijos(Document documento, String espacio, String nombre) {
		var nodos = documento.getElementsByTagNameNS(espacio, nombre);
		return java.util.stream.IntStream.range(0, nodos.getLength()).mapToObj(i -> (Element) nodos.item(i)).toList();
	}
}
