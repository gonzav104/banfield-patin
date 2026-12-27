package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.lbf.PlantillaAlterada.PERSONA;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.cambiar;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.rechaza;
import static com.banfieldpatin.backend.lbf.PlantillaSintetica.celda;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/** Carga de plantillas APM: la oficial, otras inventadas con los mismos rótulos y lo que impide usarlas. Sin datos de personas. */
class ValidadorPlantillaApmTest {

	/** Títulos en la fila 11, deportistas de la 13 a la 19, DELEG en la 20, SUB DELEG en la 21 y TECN en la 22; el orden en la columna B. */
	private static final PlantillaApmSintetica CORRIDA = new PlantillaApmSintetica(2, 1, 7);
	private static final String DIBUJO = "xl/drawings/drawing1.xml";
	private static final String TEXTOS = "xl/sharedStrings.xml";
	private static final String TITULO = "LISTA DE BUENA FE  ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS";

	private static RevisionPlantilla apm(byte[] archivo) {
		return ValidadorPlantilla.revisar(archivo, TipoCompetencia.APM);
	}

	private static Map<String, byte[]> partes() throws Exception {
		return LibroSintetico.abrir(PlantillaAnual.APM_2026.abrir());
	}

	private static byte[] conArea(String area) {
		return CORRIDA.bytes((hoja, libro) -> libro.setPrintArea(0, area));
	}

	@Test
	void admiteLaPlantillaOficialYUbicaCadaDato() throws Exception {
		var revision = apm(PlantillaAnual.APM_2026.abrir());
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa()).isEqualTo(PlantillaAnual.APM_2026.mapa);
		// Solo la hoja oculta, que es parte de la plantilla: borrarla se llevaría sus fórmulas.
		assertThat(revision.avisos()).singleElement().satisfies(aviso -> {
			assertThat(aviso.motivo()).isEqualTo(Motivo.CONTENIDO_OCULTO);
			assertThat(aviso.mensaje()).contains("hoja oculta", "no la borres");
			assertThat(aviso.detalle()).isEqualTo("Hoja «Hoja1»");
		});
	}

	@Test
	void ubicaLosDatosAunqueLaPlantillaEsteCorrida() {
		var revision = apm(CORRIDA.bytes());
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa()).isEqualTo(new MapaPlantilla(PlantillaApmSintetica.HOJA, "E8", null, "E9", "E10", null, 11, 13, 7, 22, 20,
				new Columnas("B", "C", "D", "F", "E", "H", "I", "F", "G")));
	}

	/** Lo que escribió Excel 16 al convertir la copia sanitizada desde .xls: la imagen lleva dos rellenos que no se ven. */
	@Test
	void admiteLaImagenComoLaDejaExcelAlConvertirDesdeXls() throws Exception {
		var partes = partes();
		cambiar(partes, DIBUJO, "</xdr:spPr>", """
				<a:ln><a:noFill/></a:ln><a:extLst><a:ext uri="{909E8E84-426E-40DD-AFC4-6F175D3DCCD1}"><a14:hiddenFill xmlns:a14="http://schemas.microsoft.com/office/drawing/2010/main">\
				<a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill></a14:hiddenFill></a:ext><a:ext uri="{91240B29-F687-4F45-9708-019B960494DF}">\
				<a14:hiddenLine xmlns:a14="http://schemas.microsoft.com/office/drawing/2010/main" w="9525"><a:solidFill><a:srgbClr val="000000"/></a:solidFill>\
				<a:miter lim="800000"/><a:headEnd/><a:tailEnd/></a14:hiddenLine></a:ext></a:extLst></xdr:spPr>""");
		assertThat(apm(LibroSintetico.zip(partes)).rechazos()).isEmpty();
		// Esos dos rellenos y nada más: la gramática sigue cerrada.
		cambiar(partes, DIBUJO, "<a:srgbClr val=\"FFFFFF\"/>", "<a:srgbClr val=\"FFFFFF\"/><a:nota>" + PERSONA + "</a:nota>");
		rechaza(apm(LibroSintetico.zip(partes)), Motivo.CONTENIDO_NO_ADMITIDO, "un elemento que el sistema no reconoce");
	}

	/** Excel redondea a píxeles: 38,63 vuelve como 38,57. */
	@Test
	void admiteLosAnchosComoLosGuardaExcel() throws Exception {
		assertThat(apm(PlantillaApmSintetica.oficial((hoja, libro) -> hoja.setColumnWidth(3, (int) Math.round(38.5703125 * 256)))).rechazos()).isEmpty();
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = { "falta el evento|C9||Falta el rótulo «EVENTO Y FECHA»", "falta el club|G11||Falta la columna «CLUB»",
			"columna desconocida|J11|TALLE|columnas que el sistema no conoce en J11", "columna repetida|I11|FECHA NAC|la columna «FECHA NAC» está repetida",
			"rótulo desconocido|C10|ENTIDAD|rótulos que el sistema no conoce en C10" })
	void rechazaRotulosQueFaltanSobranOSeRepiten(String caso, String referencia, String texto, String mensaje) {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, referencia).setCellValue(texto))), Motivo.ESTRUCTURA, mensaje);
	}

	// La tabla, por sus recuadros

	@Test
	void rechazaUnaTablaSinRecuadros() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> {
			for (int fila = 13; fila <= 22; fila++) {
				sinRecuadro(libro, hoja, fila);
			}
		})), Motivo.ESTRUCTURA, "no se encuentran las filas de la tabla");
	}

	/** Una fila sin recuadro en el medio dejaría a la mitad de los deportistas afuera de la tabla. */
	@Test
	void rechazaUnaTablaCortada() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> sinRecuadro(libro, hoja, 18))), Motivo.ESTRUCTURA, "la tabla se corta en la fila 18");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> {
			sinRecuadro(libro, hoja, 18);
			sinRecuadro(libro, hoja, 19);
		})), Motivo.ESTRUCTURA, "la tabla se corta en la fila 18");
	}

	/** Con una línea de menos en una punta, la tabla quedaría más corta sin que nadie lo note. */
	@Test
	void rechazaUnaFilaConElRecuadroIncompleto() {
		for (int fila : List.of(13, 22)) {
			rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "F" + fila).setCellStyle(libro.getCellStyleAt(0)))), Motivo.ESTRUCTURA,
					"el recuadro de la fila " + fila + " está incompleto");
		}
	}

	/** Con una línea de menos en toda la fila, la tabla también quedaría más corta. */
	@ParameterizedTest(name = "{0}")
	@CsvSource({ "sin la línea de abajo en la última,22,22,ABAJO,22", "sin las verticales en la última,22,22,VERTICALES,22", "sin las verticales en las dos últimas,21,22,VERTICALES,21",
			"sin la línea de arriba en la primera,13,13,ARRIBA,13", "sin las verticales en la primera,13,13,VERTICALES,13" })
	void rechazaUnaFilaSinUnaDeSusLineas(String caso, int desde, int hasta, String linea, int fila) {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> IntStream.rangeClosed(desde, hasta).forEach(f -> sinLinea(libro, hoja, f, linea)))), Motivo.ESTRUCTURA,
				"el recuadro de la fila " + fila + " está incompleto");
	}

	@Test
	void rechazaUnaFilaDelMedioSinSuLineaDeAbajo() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> sinLinea(libro, hoja, 17, "ABAJO"))), Motivo.ESTRUCTURA, "la tabla se corta en la fila 17");
	}

	/** Entre dos filas la línea es una sola: también se quita de la de al lado. */
	private static void sinLinea(XSSFWorkbook libro, XSSFSheet hoja, int fila, String linea) {
		quitar(libro, hoja, fila, linea);
		if (linea.equals("ABAJO")) {
			quitar(libro, hoja, fila + 1, "ARRIBA");
		}
	}

	private static void quitar(XSSFWorkbook libro, XSSFSheet hoja, int fila, String linea) {
		if (hoja.getRow(fila - 1) == null) {
			return;
		}
		hoja.getRow(fila - 1).forEach(c -> {
			var estilo = libro.createCellStyle();
			estilo.cloneStyleFrom(c.getCellStyle());
			switch (linea) {
				case "ABAJO" -> estilo.setBorderBottom(BorderStyle.NONE);
				case "ARRIBA" -> estilo.setBorderTop(BorderStyle.NONE);
				default -> {
					estilo.setBorderLeft(BorderStyle.NONE);
					estilo.setBorderRight(BorderStyle.NONE);
				}
			}
			c.setCellStyle(estilo);
		});
	}

	/** Lo que sigue a la tabla puede tener su propia línea, como la de una firma. */
	@Test
	void admiteUnaLineaSueltaDespuesDeLaTabla() {
		var revision = apm(CORRIDA.bytes((hoja, libro) -> {
			var firma = libro.createCellStyle();
			firma.setBorderBottom(BorderStyle.THIN);
			celda(hoja, "E23").setCellStyle(firma);
		}));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa().capacidad()).isEqualTo(7);
	}

	private static void sinRecuadro(XSSFWorkbook libro, XSSFSheet hoja, int fila) {
		hoja.getRow(fila - 1).forEach(c -> c.setCellStyle(libro.getCellStyleAt(0)));
	}

	/** Una celda sin su propia línea la muestra igual si la tiene la de al lado, como guarda Google Sheets. */
	@Test
	void unaLineaPuedeSerDeLaCeldaDeAlLado() {
		var revision = apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "F15").setCellStyle(libro.getCellStyleAt(0))));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa().capacidad()).isEqualTo(7);
	}

	@Test
	void rechazaUnaTablaConPocasFilas() {
		rechaza(apm(new PlantillaApmSintetica(0, 0, 2).bytes()), Motivo.ESTRUCTURA, "al menos tres filas de deportistas, además de las tres de los responsables");
	}

	@Test
	void rechazaCeldasCombinadasEnLaTabla() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.addMergedRegion(CellRangeAddress.valueOf("F15:G15")))), Motivo.ESTRUCTURA, "celdas combinadas en F15:G15");
	}

	@Test
	void rechazaUnaTablaSinLugarParaElOrden() {
		rechaza(apm(new PlantillaApmSintetica(0, 0, 7).bytes((hoja, libro) -> {
			for (int fila = 9; fila <= 20; fila++) {
				celda(hoja, "A" + fila).setCellStyle(celda(hoja, "B" + fila).getCellStyle());
			}
			celda(hoja, "A9").setCellValue("LIC / SEG");
			celda(hoja, "B9").setBlank();
		})), Motivo.ESTRUCTURA, "falta una columna sin rótulo a la izquierda de «LIC / SEG»");
	}

	/** La oficial no los trae; si vienen, tienen que estar donde los escribe el sistema. */
	@Test
	void admiteLosResponsablesYaRotuladosEnSuOrden() {
		var revision = apm(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "F20").setCellValue("Deleg.");
			celda(hoja, "F21").setCellValue("SUB DELEG");
			celda(hoja, "F22").setCellValue("TECN");
		}));
		assertThat(revision.rechazos()).isEmpty();
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "F20").setCellValue("TECN"))), Motivo.ESTRUCTURA,
				"los rótulos DELEG, SUB DELEG y TECN tienen que ir, en ese orden, en las tres últimas filas de la tabla");
	}

	@Test
	void admiteFilasNumeradasSoloEnLosDeportistas() {
		assertThat(apm(CORRIDA.bytes((hoja, libro) -> numerar(hoja, 7))).rechazos()).isEmpty();
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> numerar(hoja, 8))), Motivo.DATOS_PERSONALES, "vaciá B20");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "B15").setCellValue(30123456))), Motivo.DATOS_PERSONALES, "vaciá B15");
	}

	private static void numerar(XSSFSheet hoja, int hasta) {
		for (int i = 1; i <= hasta; i++) {
			celda(hoja, "B" + (12 + i)).setCellValue(i);
		}
	}

	// Datos de personas

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "nombre de un deportista,E15", "club,G15", "licencia,C15", "categoría,F15", "nombre del entrenador,E22", "fecha de emisión,E8", "evento,E9",
			"en la fila que separa los títulos,E12", "al costado de la tabla,L16" })
	void rechazaDatosEnLasCeldasQueSeCompletan(String caso, String celda) {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, celda).setCellValue("Persona " + PERSONA))), Motivo.DATOS_PERSONALES, celda);
	}

	@Test
	void rechazaUnaFormulaEnLaTabla() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "C15").setCellFormula("+I15"))), Motivo.DATOS_PERSONALES, "vaciá C15");
	}

	/** La exportación de Google trae en una celda del encabezado los correos de la asociación. */
	@Test
	void rechazaUnCorreoEnElEncabezado() throws Exception {
		rechaza(apm(PlantillaApmSintetica.oficial((hoja, libro) -> celda(hoja, "D3").setCellValue("inventada@example.com"))), Motivo.DATOS_PERSONALES, "un correo o una carpeta en D3");
	}

	// Lo que la plantilla oficial trae y no puede perderse

	@Test
	void avisaSiFaltaLaHojaOcultaOElLogo() throws Exception {
		for (byte[] archivo : new byte[][] { CORRIDA.sinHojaOculta(), CORRIDA.bytes((hoja, libro) -> libro.setSheetVisibility(1, SheetVisibility.VISIBLE)) }) {
			var sinHoja = apm(archivo);
			assertThat(sinHoja.rechazos()).isEmpty();
			assertThat(sinHoja.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("no tiene la hoja oculta con fórmulas", "volvé a ocultarla",
					"Inspeccionar documento");
		}
		var sinLogo = partes();
		cambiar(sinLogo, DIBUJO, texto(sinLogo).substring(texto(sinLogo).indexOf("<xdr:oneCellAnchor"), texto(sinLogo).indexOf("</xdr:wsDr>")), "");
		sinLogo.remove("xl/media/image1.jpg");
		sinLogo.remove("xl/drawings/_rels/drawing1.xml.rels");
		var revision = apm(LibroSintetico.zip(sinLogo));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).extracting(Hallazgo::mensaje).anyMatch(m -> m.contains("no tiene ninguna imagen"));
	}

	private static String texto(Map<String, byte[]> partes) {
		return new String(partes.get(DIBUJO), StandardCharsets.UTF_8);
	}

	/** El inspector de Excel ofrece quitar las hojas ocultas, y con ellas se irían las 90 fórmulas. */
	@Test
	void alMandarAInspeccionarElDocumentoAdvierteQueNoSeQuiteLaHojaOculta() throws Exception {
		String advertencia = "No quites la hoja oculta";
		var partes = partes();
		PlantillaAlterada.propiedades(partes, "<dc:creator>" + PERSONA + "</dc:creator>", "");
		rechaza(apm(LibroSintetico.zip(partes)), Motivo.DATOS_PERSONALES, advertencia);
		// Con comentarios no se llega a mirar las hojas: la advertencia no puede depender de eso.
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> {
			var ancla = libro.getCreationHelper().createClientAnchor();
			celda(hoja, "E15").setCellComment(hoja.createDrawingPatriarch().createCellComment(ancla));
		})), Motivo.CONTENIDO_NO_ADMITIDO, advertencia);
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> libro.getProperties().getCustomProperties().addProperty("Clave", PERSONA))), Motivo.CONTENIDO_NO_ADMITIDO, advertencia);
		var nacional = PlantillaAlterada.oficial();
		PlantillaAlterada.propiedades(nacional, "<dc:creator>" + PERSONA + "</dc:creator>", "");
		assertThat(ValidadorPlantilla.revisar(LibroSintetico.zip(nacional), TipoCompetencia.NACIONAL).toString()).contains("Inspeccionar documento").doesNotContain(advertencia);
	}

	@Test
	void unaHojaQueExcelNoMuestraSeRechaza() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> libro.setSheetVisibility(1, SheetVisibility.VERY_HIDDEN))), Motivo.CONTENIDO_OCULTO, "Excel no permite mostrarla");
	}

	// El tipo equivocado

	@Test
	void reconoceUnaPlantillaDelOtroTipo() throws Exception {
		var nacional = apm(PlantillaAnual.NACIONAL_2026.abrir());
		soloDice(nacional, "Este archivo es la plantilla Nacional. Elegí Nacional en el tipo de lista y volvé a cargarlo.");
		var apm = ValidadorPlantilla.revisar(PlantillaAnual.APM_2026.abrir(), TipoCompetencia.NACIONAL);
		soloDice(apm, "Este archivo es la plantilla APM. Elegí APM en el tipo de lista y volvé a cargarlo.");
	}

	/** Lo que tenga mal se explica al cargarla en su tipo: acá solo confundiría. */
	@Test
	void reconoceLaDelOtroTipoAunqueTengaProblemas() throws Exception {
		soloDice(ValidadorPlantilla.revisar(CORRIDA.bytes((hoja, libro) -> sinRecuadro(libro, hoja, 18)), TipoCompetencia.NACIONAL), "es la plantilla APM");
		soloDice(apm(PlantillasDePrueba.conDatos()), "es la plantilla Nacional");
	}

	/** Con el título de las dos, manda la que se puede completar. */
	@Test
	void unaNacionalConElTituloDeTodasSigueSiendoNacional() throws Exception {
		var partes = LibroSintetico.abrir(new PlantillaSintetica(0, 0, 5).bytes());
		cambiar(partes, TEXTOS, "FE - INTERMEDIA", "FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS");
		var revision = ValidadorPlantilla.revisar(LibroSintetico.zip(partes), TipoCompetencia.NACIONAL);
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa()).isNotNull();
	}

	/** «INTERMEDIA» está en el título de los dos tipos: si a la de APM le falta una parte, hay que corregir el título, no elegir Nacional. */
	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = { "LISTA DE BUENA FE TRANSICION-INTERMEDIA-FEDERADOS", "LISTA DE BUENA FE ESCUELA-INTERMEDIA-FEDERADOS",
			"LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA", "LISTA DE BUENA FE ESCUELA-TRANSICION-FEDERADOS", "LISTA DE BUENA FE - INTERMEDIA", "LISTA DE BUENA FE" })
	void unaApmConElTituloIncompletoNoEsNacional(String titulo) throws Exception {
		var partes = LibroSintetico.abrir(CORRIDA.bytes());
		cambiar(partes, TEXTOS, TITULO, titulo);
		byte[] archivo = LibroSintetico.zip(partes);
		var revision = apm(archivo);
		rechaza(revision, Motivo.ESTRUCTURA, "titulada «LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS»");
		assertThat(revision.rechazos()).extracting(Hallazgo::motivo).doesNotContain(Motivo.OTRO_TIPO);
		soloDice(ValidadorPlantilla.revisar(archivo, TipoCompetencia.NACIONAL), "es la plantilla APM");
	}

	/** Si además falta la columna que ubica la tabla, no hay cómo saber el tipo: se dice qué falta y no se sugiere ninguno. */
	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = { "LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS", "LISTA DE BUENA FE ESCUELA-INTERMEDIA-FEDERADOS",
			"LISTA DE BUENA FE - INTERMEDIA", "LISTA DE BUENA FE - FEDERADOS", "LISTA DE BUENA FE ESCUELA", "LISTA DE BUENA FE" })
	void sinLaColumnaDelNombreNoSeSugiereOtroTipo(String titulo) throws Exception {
		var deApm = LibroSintetico.abrir(CORRIDA.bytes());
		cambiar(deApm, TEXTOS, TITULO, titulo);
		var deNacional = LibroSintetico.abrir(new PlantillaSintetica(0, 0, 5).bytes());
		cambiar(deNacional, TEXTOS, "FE - INTERMEDIA", titulo.substring("LISTA DE BUENA ".length()));
		for (var partes : List.of(deApm, deNacional)) {
			cambiar(partes, TEXTOS, "APELLIDO Y NOMBRE", "NOMBRE Y APELLIDO");
			noSugiereOtroTipo(LibroSintetico.zip(partes));
		}
	}

	/** Lo mismo si solo quedan las columnas que los dos tipos comparten. */
	@Test
	void conLasColumnasDeLosDosTiposNoSeSugiereOtro() throws Exception {
		var propias = List.of("LIC / SEG", "Nº DEP", "CLUB", "FECHA NAC", "NUM DNI").stream().map(Conocido::normalizar).toList();
		var renombradas = new AtomicInteger();
		var partes = LibroSintetico.abrir(CORRIDA.bytes((hoja, libro) -> hoja.forEach(fila -> fila.forEach(celda -> {
			if (celda.getCellType() == CellType.STRING && propias.contains(Conocido.normalizar(celda.getStringCellValue()))) {
				celda.setCellValue("OTRA " + renombradas.incrementAndGet());
			}
		}))));
		assertThat(renombradas).hasValue(5);
		cambiar(partes, TEXTOS, TITULO, "LISTA DE BUENA FE - INTERMEDIA");
		noSugiereOtroTipo(LibroSintetico.zip(partes));
	}

	private static void noSugiereOtroTipo(byte[] archivo) {
		for (TipoCompetencia tipo : TipoCompetencia.values()) {
			assertThat(ValidadorPlantilla.revisar(archivo, tipo).rechazos()).extracting(Hallazgo::motivo).isNotEmpty().doesNotContain(Motivo.OTRO_TIPO);
		}
	}

	/** Al revés: una Nacional no pasa por APM aunque su título nombre a todas. */
	@Test
	void unaNacionalConElTituloDeTodasSeReconoceAlCargarlaComoApm() throws Exception {
		var partes = LibroSintetico.abrir(new PlantillaSintetica(0, 0, 5).bytes());
		cambiar(partes, TEXTOS, "FE - INTERMEDIA", "FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS");
		soloDice(apm(LibroSintetico.zip(partes)), "es la plantilla Nacional");
	}

	private static void soloDice(RevisionPlantilla revision, String mensaje) {
		assertThat(revision.mapa()).isNull();
		assertThat(revision.rechazos()).singleElement().satisfies(h -> {
			assertThat(h.motivo()).isEqualTo(Motivo.OTRO_TIPO);
			assertThat(h.mensaje()).contains(mensaje);
		});
	}

	@Test
	void rechazaUnLibroSinLaHojaDeCargaOConDos() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> celda(hoja, "E7").setCellValue("LISTA"))), Motivo.ESTRUCTURA,
				"No se encontró la hoja de carga. Tiene que estar visible y titulada «LISTA DE BUENA FE ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS»");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> libro.cloneSheet(0, "Copia"))), Motivo.ESTRUCTURA, "más de una hoja de carga");
	}

	// Medidas e impresión

	/** ADMIN no puede medir nada: se le dice qué dejar como estaba, y a quién avisar si la LBF cambió el modelo. */
	@Test
	void unaMedidaDistintaDiceQueHacer() {
		for (PlantillaSintetica.Cambio cambio : List.<PlantillaSintetica.Cambio>of((hoja, libro) -> hoja.setColumnWidth(4, 30 * 256),
				(hoja, libro) -> letra(libro, hoja, "E16", "Verdana"), (hoja, libro) -> hoja.setColumnWidth(6, 30 * 256),
				(hoja, libro) -> letra(libro, hoja, "G16", "Verdana"), (hoja, libro) -> libro.getFontAt(0).setFontHeightInPoints((short) 11))) {
			assertThat(apm(CORRIDA.bytes(cambio)).rechazos()).extracting(Hallazgo::mensaje)
					.anySatisfy(m -> assertThat(m).contains("de la plantilla oficial.", "Si la LBF cambió el modelo, avisá a quien administra el sistema."));
		}
	}

	@ParameterizedTest(name = "columna {0}")
	@CsvSource({ "4,nombres", "6,del club" })
	void rechazaOtroAnchoEnLasColumnasQueSeParten(int columna, String cual) {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setColumnWidth(columna, 30 * 256))), Motivo.ESTRUCTURA, "la columna " + (columna == 4 ? "de " : "") + cual + " tiene otro ancho");
	}

	@Test
	void rechazaOtraLetraParaLosNombres() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> letra(libro, hoja, "E16", "Verdana"))), Motivo.ESTRUCTURA, "la columna de nombres usa otra letra");
		// Los responsables pueden ir en Arial, como en la oficial; un deportista no: es más ancha y se contarían menos renglones.
		assertThat(apm(CORRIDA.bytes((hoja, libro) -> letra(libro, hoja, "E22", "Arial"))).rechazos()).isEmpty();
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> letra(libro, hoja, "E16", "Arial"))), Motivo.ESTRUCTURA, "la columna de nombres usa otra letra");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> letra(libro, hoja, "G16", "Verdana"))), Motivo.ESTRUCTURA, "la columna del club usa otra letra");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> libro.getFontAt(0).setFontHeightInPoints((short) 11))), Motivo.ESTRUCTURA, "otra letra de base");
	}

	private static void letra(XSSFWorkbook libro, XSSFSheet hoja, String celda, String nombre) {
		var letra = libro.createFont();
		letra.setFontName(nombre);
		letra.setFontHeightInPoints((short) 10);
		var estilo = libro.createCellStyle();
		estilo.cloneStyleFrom(celda(hoja, celda).getCellStyle());
		estilo.setFont(letra);
		celda(hoja, celda).setCellStyle(estilo);
	}

	/** APM se imprime como la plantilla: si reparte las columnas en varias hojas o la achica entera, no se podría leer. */
	@Test
	void rechazaUnaImpresionQueNoSePodriaLeer() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setFitToPage(true))), Motivo.ESTRUCTURA, "ajusta la hoja a una cantidad de páginas");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.getPrintSetup().setLandscape(false))), Motivo.ESTRUCTURA, "no entra a lo ancho");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.getPrintSetup().setPaperSize(PrintSetup.A5_PAPERSIZE))), Motivo.ESTRUCTURA, "no entra a lo ancho");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.getPrintSetup().setScale((short) 150))), Motivo.ESTRUCTURA, "no entra a lo ancho");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setMargin(PageMargin.LEFT, 4))), Motivo.ESTRUCTURA, "no entra a lo ancho");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setColumnBreak(5))), Motivo.ESTRUCTURA, "saltos de página");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setRowBreak(15))), Motivo.ESTRUCTURA, "saltos de página");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setRepeatingRows(CellRangeAddress.valueOf("11:11")))), Motivo.ESTRUCTURA, "ya repite títulos");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = { "$A$1:$I$23|las firmas y la certificación médica", "$A$1:$I$21|los responsables", "$A$1:$H$30|el encabezado",
			"$C$1:$I$30|columnas de la tabla", "$A$8:$I$30|el título" })
	void rechazaUnAreaDeImpresionQueDejaAlgoAfuera(String area, String afuera) {
		rechaza(apm(conArea(area)), Motivo.ESTRUCTURA, afuera);
	}

	@ParameterizedTest
	@ValueSource(strings = { "$A$1:$I$30", "$B$1:$J$27" })
	void admiteUnAreaDeImpresionCompleta(String area) {
		assertThat(apm(conArea(area)).rechazos()).isEmpty();
	}

	@Test
	void rechazaFilasOColumnasOcultas() {
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.setColumnHidden(8, true))), Motivo.ESTRUCTURA, "tiene ocultas columnas que se completan: I");
		rechaza(apm(CORRIDA.bytes((hoja, libro) -> hoja.getRow(15).setZeroHeight(true))), Motivo.ESTRUCTURA, "tiene ocultas filas que se completan: 16");
	}

	/** El mensaje dice cuántos son, nunca qué dicen. */
	@Test
	void unTextoBorradoSeRechazaSinRepetirlo() throws Exception {
		var partes = partes();
		cambiar(partes, TEXTOS, "</sst>", "<si><t>" + PERSONA + "</t></si></sst>");
		rechaza(apm(LibroSintetico.zip(partes)), Motivo.CONTENIDO_OCULTO, "1 texto borrado");
	}
}
