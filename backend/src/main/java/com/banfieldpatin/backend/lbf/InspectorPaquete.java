package com.banfieldpatin.backend.lbf;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/**
 * Revisa las partes del XLSX antes de abrirlo con otra biblioteca. Trabaja con listas cerradas: lo que no está previsto se rechaza,
 * aunque sea inofensivo. Nunca sigue un vínculo ni ejecuta una fórmula.
 */
final class InspectorPaquete {

	private static final String TIPOS = "http://schemas.openxmlformats.org/package/2006/content-types";
	private static final String RELACION = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
	private static final String FORMATO = "application/vnd.openxmlformats-officedocument.";
	private static final String PARTE_TIPOS = "[Content_Types].xml";
	/** Alcanzan para varias veces la plantilla oficial; cada elemento de XML ocupa en memoria mucho más que en el archivo. */
	private static final int MAXIMO_XML = 4 * 1024 * 1024;
	/** Las plantillas oficiales tienen unas 23.000 etiquetas, 2.200 caracteres en total, textos de 105 y fórmulas de 5. */
	private static final int MAXIMO_ETIQUETAS = 150_000;
	/** Caracteres de todas las celdas juntas. */
	private static final int MAXIMO_LEIDO = 100_000;
	private static final int MAXIMO_TEXTO = 4_000;
	private static final int MAXIMO_FORMULA = 200;
	private static final int MAXIMO_NOMBRE = 100;
	private static final int MAXIMO_HOJAS = 20;
	private static final int MAXIMO_COLUMNAS = 200;
	private static final int MAXIMO_COMBINADAS = 500;
	private static final int MAXIMO_IMPRESORA = 64 * 1024;

	private static final Set<String> IMAGENES = Set.of("image/png", "image/jpeg", "image/jpg");
	/** Desde cada tipo de parte, a cuáles se puede llegar y con qué contenido. */
	private static final Map<String, Map<String, Set<String>>> ADMITIDAS = Map.of(
			"", Map.of("officeDocument", Set.of(FORMATO + "spreadsheetml.sheet.main+xml"),
					"core-properties", Set.of("application/vnd.openxmlformats-package.core-properties+xml"),
					"extended-properties", Set.of(FORMATO + "extended-properties+xml")),
			"officeDocument", Map.of("worksheet", Set.of(FORMATO + "spreadsheetml.worksheet+xml"), "styles", Set.of(FORMATO + "spreadsheetml.styles+xml"),
					"sharedStrings", Set.of(FORMATO + "spreadsheetml.sharedStrings+xml"), "calcChain", Set.of(FORMATO + "spreadsheetml.calcChain+xml"),
					"theme", Set.of(FORMATO + "theme+xml")),
			"worksheet", Map.of("drawing", Set.of(FORMATO + "drawing+xml"), "printerSettings", Set.of(FORMATO + "spreadsheetml.printerSettings")),
			"drawing", Map.of("image", IMAGENES));
	private static final Set<String> UNICAS = Set.of("officeDocument", "core-properties", "extended-properties", "styles", "sharedStrings", "calcChain", "theme");

	/** Cómo se nombra lo que no se admite, por el comienzo del tipo de relación. */
	private static final Map<String, String> CONTENIDOS = ordenado("vbaProject", "macros", "xlMacrosheet", "macros", "xlIntlMacrosheet", "macros",
			"dialogsheet", "macros", "externalLink", "vínculos a otros archivos", "hyperlink", "vínculos a otros archivos", "connections", "conexiones de datos",
			"queryTable", "conexiones de datos", "xmlMaps", "conexiones de datos", "comments", "comentarios", "threadedComment", "comentarios", "person",
			"comentarios", "vmlDrawing", "comentarios o imágenes en el encabezado o pie de página", "oleObject", "objetos incrustados", "package", "objetos incrustados", "ctrlProp", "controles",
			"control", "controles", "activeX", "controles", "chart", "gráficos", "diagram", "gráficos", "pivot", "tablas dinámicas", "slicer", "tablas dinámicas",
			"timeline", "tablas dinámicas", "table", "tablas de Excel", "custom-properties", "propiedades personalizadas",
			"custom", "datos XML adjuntos", "thumbnail", "una vista previa de su contenido", "classificationlabels", "una etiqueta de confidencialidad", "workbookmetadata", "datos internos de Google Sheets");

	/** La parte de {@link GramaticaXlsx} que describe a cada tipo. */
	private static final Map<String, String> GRAMATICAS = Map.of("officeDocument", "libro", "worksheet", "hoja", "styles", "estilos", "sharedStrings", "textos",
			"calcChain", "calculo", "theme", "tema", "drawing", "dibujo", "core-properties", "nucleo", "extended-properties", "aplicacion");
	private static final Map<String, String> ELEMENTOS = ordenado("hyperlink", "hipervínculos", "hlink", "hipervínculos", "conditionalFormatting",
			"formato condicional", "dataValidation", "listas o validaciones de datos", "autoFilter", "filtros", "tablePart", "tablas de Excel", "ole", "objetos incrustados",
			"control", "controles", "customWorkbookView", "vistas personalizadas", "protectedRanges", "rangos con permisos propios", "legacyDrawingHF", "imágenes en el encabezado o pie de página", "legacyDrawing", "comentarios", "ignoredErrors", "avisos de error omitidos", "scenario", "escenarios", "customSheetView", "vistas personalizadas", "externalReference",
			"vínculos a otros archivos", "pivotCache", "tablas dinámicas", "sparkline", "minigráficos", "sp", "formas o cuadros de texto", "grpSp", "formas o cuadros de texto", "cxnSp",
			"formas o cuadros de texto", "txBody", "formas o cuadros de texto", "graphicFrame", "gráficos");
	/** Cómo se quita, cuando no alcanza con borrarlo. */
	private static final Map<String, String> REMEDIOS = ordenado("comentarios o imágenes en el encabezado o pie de página",
			" En Excel: Revisar, Eliminar comentario; o Configurar página, Encabezado y pie de página.", "vistas personalizadas", " En Excel: Vista, Vistas personalizadas.",
			"rangos con permisos propios", " En Excel: Revisar, Permitir editar rangos.", "comentarios", " @", "propiedades personalizadas", " @", "datos XML adjuntos", " @",
			"filtros", " En Excel: Datos, Filtro.", "avisos de error omitidos", " En Excel: Archivo, Opciones, Fórmulas, Restablecer errores omitidos.",
			"una vista previa de su contenido", " En Excel: Archivo, Información, Propiedades avanzadas, desmarcá Guardar miniaturas.",
			"una etiqueta de confidencialidad", " En Excel: Inicio, Confidencialidad.", "nombres definidos", " En Excel: Fórmulas, Administrador de nombres.",
			"datos internos de Google Sheets", " #");
	private static final Map<String, String> NOMBRES = Map.of("fuente", "una fuente", "estilo", "un estilo", "tema", "un tema de colores", "formato", "un formato de número",
			"interno", "un nombre interno de hoja o de libro");

	/** De las propiedades del documento, las que no dicen nada de nadie, y con qué forma. */
	private static final Map<String, Pattern> PROPIEDADES = Map.of("fecha", Pattern.compile("[0-9T:.Z+-]{10,35}"), "numero", Pattern.compile("[0-9.]{1,20}|true|false"),
			"idioma", Pattern.compile("[a-z]{2}(-[A-Z]{2})?"), "programa", Pattern.compile("Microsoft (Macintosh )?Excel( Online)?|Apache POI"));
	private static final Map<String, String> PROPIEDAD = Map.ofEntries(Map.entry("created", "fecha"), Map.entry("modified", "fecha"), Map.entry("lastPrinted", "fecha"),
			Map.entry("revision", "numero"), Map.entry("version", "numero"), Map.entry("language", "idioma"), Map.entry("Application", "programa"),
			Map.entry("AppVersion", "numero"), Map.entry("DocSecurity", "numero"), Map.entry("ScaleCrop", "numero"), Map.entry("LinksUpToDate", "numero"),
			Map.entry("SharedDoc", "numero"), Map.entry("HyperlinksChanged", "numero"), Map.entry("TotalTime", "numero"));
	private static final Set<String> TITULOS = Set.of("Worksheets", "Hojas de cálculo", "Named Ranges", "Rangos con nombre");
	private static final Pattern RANGO_DE_IMPRESION = Pattern.compile("!(Print_Area|Print_Titles|Área_de_impresión|Títulos_a_imprimir|_FilterDatabase)$");
	private static final Set<String> NOMBRES_DEFINIDOS = Set.of("_xlnm.Print_Area", "_xlnm.Print_Titles", "_xlnm._FilterDatabase");
	private static final Pattern REFERENCIA = Pattern.compile("('(?:[^']++|'')++'|[^'!,\"()]++)!\\$?[A-Z]{0,3}\\$?[0-9]{0,7}(:\\$?[A-Z]{0,3}\\$?[0-9]{0,7})?(,|$)");
	/** Los nombres que ponen Excel, POI y Google. Otro podría decir algo, y nadie lo ve. */
	private static final Pattern NOMBRE_DE_PARTE = Pattern.compile("(xl/|docProps/|worksheets/|theme/|drawings/|media/|printerSettings/){0,3}"
			+ "(workbook|sheet|styles|theme|sharedStrings|calcChain|drawing|image|printerSettings|core|app)[0-9]{0,4}\\.(xml|bin|png|jpg|jpeg)");

	private static final Set<String> ERRORES = Set.of("#NULL!", "#DIV/0!", "#VALUE!", "#REF!", "#NAME?", "#NUM!", "#N/A");
	private static final Pattern CELDA = Pattern.compile("[A-Z]{1,3}[1-9][0-9]{0,6}");
	private static final Pattern NOMBRE_DE_IMAGEN = Pattern.compile("(?i)(logo|imagen|image|picture|gr[aá]fico|graphic)? ?[0-9]*(\\.(png|jpe?g))?");

	static final String REMEDIO = "Abrilo en Excel y guardalo de nuevo como Libro de Excel (.xlsx).";
	static final String DANIADO = "El archivo está dañado o incompleto. " + REMEDIO;
	static final String NO_ES_UN_LIBRO = "El archivo no es un libro de Excel (.xlsx).";
	private static final String DEMASIADO = "El contenido del archivo supera el máximo de una plantilla.";
	/** Con una hoja oculta, el inspector ofrece quitarla junto con lo demás. */
	private static final String CONSERVAR_OCULTAS = " No quites la hoja oculta si es parte de la plantilla oficial.";
	static final String INSPECCIONAR = "En Excel: Archivo, Información, Comprobar si hay problemas, Inspeccionar documento. Quitá lo que encuentre y guardalo.";

	private final PaqueteXlsx paquete;
	private final Set<Hallazgo> rechazos = new LinkedHashSet<>();
	private final Set<Hallazgo> avisos = new LinkedHashSet<>();
	private final Map<String, String> tipos = new HashMap<>();
	/** Cada parte alcanzada, con su tipo de relación. */
	private final Map<String, String> partes = new LinkedHashMap<>();
	private final Map<String, Document> documentos = new HashMap<>();
	private final Map<String, String> lugares = new HashMap<>();
	/** Cuántas celdas usan cada texto compartido. */
	private final Map<Integer, Integer> usos = new HashMap<>();
	private long caracteres;
	/** Celdas que toman la fórmula de otra, y la más larga que pueden tomar. */
	private long compartidas;
	private int formulaMasLarga;
	private int textoMasLargo;
	private final Set<String> hojas = new HashSet<>();
	private int estilos;
	private boolean abrible = true;

	private InspectorPaquete(PaqueteXlsx paquete) {
		this.paquete = paquete;
	}

	/** @param abrible si el contenido está completo y dentro de la lista cerrada, y por lo tanto se puede abrir para mirar las celdas */
	record Resultado(boolean abrible, Set<Hallazgo> rechazos, Set<Hallazgo> avisos) {
	}

	static Resultado revisar(PaqueteXlsx paquete) {
		var inspector = new InspectorPaquete(paquete);
		try {
			inspector.revisar();
		} catch (PlantillaNoCompatibleException e) {
			// Sin su mensaje: nombra partes, y el nombre de una parte también es contenido del archivo.
			ValidadorPlantilla.registrar(e);
			inspector.daniado();
		}
		return new Resultado(inspector.abrible, inspector.conHojasOcultas() ? inspector.advertidos() : inspector.rechazos, inspector.avisos);
	}

	/** Se mira aparte: un rechazo puede cortar la revisión antes de llegar a las hojas. */
	private boolean conHojasOcultas() {
		if (rechazos.stream().noneMatch(h -> h.mensaje().endsWith(INSPECCIONAR))) {
			return false;
		}
		try {
			return partes.entrySet().stream().filter(p -> p.getValue().equals("officeDocument")).map(p -> paquete.xml(p.getKey()))
					.anyMatch(libro -> libro != null && !GramaticaXlsx.desmedido(libro)
							&& elementos(libro, "sheet").stream().anyMatch(hoja -> hoja.getAttribute("state").equals("hidden")));
		} catch (PlantillaNoCompatibleException e) {
			ValidadorPlantilla.registrar(e);
			return false;
		}
	}

	private Set<Hallazgo> advertidos() {
		return rechazos.stream().map(h -> h.mensaje().endsWith(INSPECCIONAR) ? new Hallazgo(h.motivo(), h.mensaje() + CONSERVAR_OCULTAS) : h)
				.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	private void revisar() {
		if (esDemasiado()) {
			rechazar(Motivo.ARCHIVO, DEMASIADO);
			return;
		}
		if (paquete.contenido(PARTE_TIPOS) == null || paquete.relaciones("").stream().noneMatch(r -> r.tipo().equals("officeDocument"))) {
			rechazar(Motivo.ARCHIVO, NO_ES_UN_LIBRO);
			return;
		}
		tiposDeContenido();
		alcanzar("", "");
		partes.forEach((parte, tipo) -> {
			if (UNICAS.contains(tipo) && partes.values().stream().filter(tipo::equals).count() > 1) {
				daniado();
			}
		});
		sueltas();
		if (!abrible) {
			return;
		}
		for (String parte : paquete.nombres()) {
			String tipo = partes.get(parte);
			if (tipo == null && !esXml(parte)) {
				// Ya se informó como suelta.
				continue;
			}
			if (tipo == null || !Set.of("image", "printerSettings").contains(tipo)) {
				var documento = esXml(parte) ? paquete.xml(parte) : null;
				if (documento == null || GramaticaXlsx.desmedido(documento)) {
					daniado();
					return;
				}
				documentos.put(parte, documento);
			}
			if (tipo != null && !NOMBRE_DE_PARTE.matcher(parte).matches()) {
				noSeVe();
			}
		}
		hojas();
		if (!abrible) {
			return;
		}
		estilos = unica("styles").stream().flatMap(d -> elementos(d, "cellXfs").stream())
				.mapToInt(x -> PaqueteXlsx.hijos(x, x.getNamespaceURI(), "xf").size()).sum();
		documentos.forEach(this::contenido);
		textosCompartidos();
		partes.forEach((parte, tipo) -> {
			if (tipo.equals("image")) {
				imagen(paquete.contenido(parte));
			}
			else if (tipo.equals("printerSettings")) {
				impresora(paquete.contenido(parte));
			}
		});
	}

	// Partes

	/** Antes de interpretar nada: cuenta las etiquetas en los bytes. */
	private boolean esDemasiado() {
		long bytes = 0;
		int etiquetas = 0;
		for (String parte : paquete.nombres()) {
			if (parte.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|bin)")) {
				continue;
			}
			bytes += paquete.contenido(parte).length;
			for (byte b : paquete.contenido(parte)) {
				etiquetas += b == '<' ? 1 : 0;
			}
		}
		return bytes > MAXIMO_XML || etiquetas > MAXIMO_ETIQUETAS || paquete.nombres().stream().anyMatch(n -> n.length() > MAXIMO_NOMBRE);
	}

	private void tiposDeContenido() {
		var raiz = paquete.xml(PARTE_TIPOS).getDocumentElement();
		PaqueteXlsx.hijos(raiz, TIPOS, "Default").forEach(d -> tipos.put("." + d.getAttribute("Extension").toLowerCase(Locale.ROOT), d.getAttribute("ContentType")));
		PaqueteXlsx.hijos(raiz, TIPOS, "Override").forEach(o -> tipos.put(o.getAttribute("PartName").toLowerCase(Locale.ROOT), o.getAttribute("ContentType")));
	}

	private String tipoDeContenido(String parte) {
		String nombre = "/" + parte.toLowerCase(Locale.ROOT);
		return tipos.getOrDefault(nombre, tipos.getOrDefault(nombre.substring(Math.max(0, nombre.lastIndexOf('.'))), ""));
	}

	private void alcanzar(String parte, String tipo) {
		var destinos = ADMITIDAS.getOrDefault(tipo, Map.of());
		var relaciones = paquete.relaciones(parte);
		boolean comentada = relaciones.stream().anyMatch(r -> r.tipo().toLowerCase(Locale.ROOT).contains("comment"));
		for (var relacion : relaciones) {
			if (comentada && relacion.tipo().equals("vmlDrawing")) {
				// Los recuadros de los comentarios, que ya se informan.
				continue;
			}
			var admitidos = relacion.oficial() ? destinos.get(relacion.tipo()) : null;
			if (relacion.destino() == null || admitidos == null) {
				noAdmitido(relacion.destino() == null ? "vínculos a otros archivos" : nombrar(CONTENIDOS, relacion.tipo(), "una parte que el sistema no reconoce"));
				continue;
			}
			String destino = relacion.destino();
			if (paquete.contenido(destino) == null) {
				daniado();
				continue;
			}
			String contenido = tipoDeContenido(destino);
			if (!admitidos.contains(contenido)) {
				if (contenido.contains("macroEnabled")) {
					noAdmitido("macros");
				}
				else if (relacion.tipo().equals("officeDocument")) {
					rechazar(Motivo.ARCHIVO, NO_ES_UN_LIBRO);
				}
				else {
					noAdmitido("una parte que el sistema no reconoce");
				}
				continue;
			}
			String anterior = partes.putIfAbsent(destino, relacion.tipo());
			if (anterior == null) {
				alcanzar(destino, relacion.tipo());
			}
			else if (!anterior.equals(relacion.tipo())) {
				daniado();
			}
		}
	}

	/** Excel no muestra ni conserva una parte a la que no se llega desde el libro. */
	private void sueltas() {
		Set<String> esperadas = new HashSet<>(partes.keySet());
		esperadas.add(PARTE_TIPOS);
		esperadas.add("_rels/.rels");
		partes.keySet().forEach(p -> esperadas.add(p.substring(0, p.lastIndexOf('/') + 1) + "_rels/" + p.substring(p.lastIndexOf('/') + 1) + ".rels"));
		long sueltas = paquete.nombres().stream().filter(p -> !esperadas.contains(p)).count();
		// Con partes no admitidas, lo que cuelga de ellas ya está rechazado.
		if (sueltas > 0 && abrible) {
			rechazar(Motivo.CONTENIDO_OCULTO, "El archivo tiene partes sueltas que Excel no muestra (" + sueltas + "). " + REMEDIO);
		}
	}

	private void hojas() {
		String libro = partes.entrySet().stream().filter(p -> p.getValue().equals("officeDocument")).findFirst().orElseThrow().getKey();
		Map<String, String> destinos = new HashMap<>();
		paquete.relaciones(libro).forEach(r -> destinos.put(r.id(), r.destino()));
		int numero = 0;
		for (Element hoja : elementos(documentos.get(libro), "sheet")) {
			numero++;
			hojas.add(hoja.getAttribute("name"));
			String parte = destinos.get(hoja.getAttributeNS(RELACION, "id"));
			if (!"worksheet".equals(partes.get(parte)) || lugares.put(parte, lugar(numero, hoja.getAttribute("name"))) != null) {
				daniado();
			}
		}
		if (partes.values().stream().filter("worksheet"::equals).count() != numero || numero == 0) {
			daniado();
		}
		boolean demasiadas = numero > MAXIMO_HOJAS || lugares.keySet().stream().map(documentos::get)
				.anyMatch(h -> h != null && (elementos(h, "col").size() > MAXIMO_COLUMNAS || elementos(h, "mergeCell").size() > MAXIMO_COMBINADAS));
		if (demasiadas) {
			rechazar(Motivo.ARCHIVO, "El archivo supera lo que puede tener una plantilla: " + MAXIMO_HOJAS + " hojas, y en cada una " + MAXIMO_COMBINADAS
					+ " celdas combinadas y " + MAXIMO_COLUMNAS + " anchos de columna.");
		}
	}

	/** El nombre de una hoja lo escribe cualquiera: se repite solo si es el de una plantilla aprobada. */
	static String lugar(int numero, String nombre) {
		return Conocido.hoja(nombre) ? "Hoja «" + nombre + "»" : "Hoja " + numero;
	}

	// Contenido de cada XML

	private void contenido(String parte, Document documento) {
		String tipo = partes.getOrDefault(parte, "");
		if (tipo.endsWith("-properties")) {
			propiedades(GRAMATICAS.get(tipo), documento);
			return;
		}
		String gramatica = GRAMATICAS.getOrDefault(tipo, parte.equals(PARTE_TIPOS) ? "tipos" : "relaciones");
		GramaticaXlsx.recorrer(gramatica, documento, new GramaticaXlsx.Visita() {

			@Override
			public void elemento(Element e) {
				switch (tipo) {
					case "worksheet" -> elementoDeHoja(parte, e);
					case "sharedStrings" -> textoRepartido(e);
					case "officeDocument" -> elementoDeLibro(e);
					case "" -> {
						String nombre = e.getAttribute("PartName");
						if (!nombre.isEmpty() && paquete.contenido(nombre.substring(1)) == null) {
							noSeVe();
						}
					}
					default -> { }
				}
			}

			@Override
			public void noPrevisto(Element e) {
				if (GramaticaXlsx.nombre(e).startsWith("?") || e.getLocalName().equals("rPh")) {
					noSeVe();
				}
				else {
					noAdmitido(nombrar(ELEMENTOS, e.getLocalName(), "un elemento que el sistema no reconoce"));
				}
			}

			@Override
			public void sobrante() {
				noSeVe();
			}

			@Override
			public void nombre(String clase, String valor) {
				interno(clase, valor);
			}
		});
	}

	private void interno(String clase, String valor) {
		boolean imagen = clase.equals("imagen");
		if (valor.isBlank() || (imagen ? NOMBRE_DE_IMAGEN.matcher(valor).matches() : Conocido.interno(valor))) {
			return;
		}
		String que = imagen ? "una imagen" : NOMBRES.get(clase);
		if (DatoPersonal.enTexto(valor)) {
			rechazar(Motivo.DATOS_PERSONALES, "El nombre de " + que + " parece tener un documento, un teléfono, un correo o una carpeta. Cambialo.");
		}
		else {
			avisar(Motivo.DATOS_PERSONALES, imagen ? "Una imagen tiene un nombre o un texto alternativo propio. Comprobá que no nombre a una persona."
					: "El archivo usa " + que + " que no está en las plantillas aprobadas. Comprobá que su nombre no sea el de una persona.");
		}
	}

	/** Un texto está entero o en tramos con formato: con las dos formas, Excel muestra una sola. */
	private void textoRepartido(Element e) {
		if (Set.of("si", "is").contains(e.getLocalName()) && !hijos(e, "t").isEmpty() && !hijos(e, "r").isEmpty()) {
			noSeVe();
		}
	}

	private void elementoDeHoja(String parte, Element e) {
		textoRepartido(e);
		switch (e.getLocalName()) {
			case "sheetFormatPr" -> {
				if (Set.of("1", "true").contains(e.getAttribute("zeroHeight")) || e.getAttribute("defaultRowHeight").matches("0+(\\.0*)?")) {
					rechazar(Motivo.CONTENIDO_OCULTO, lugares.get(parte) + ": oculta todas las filas sin alto propio. Seleccioná toda la hoja y mostralas.");
				}
			}
			case "oddHeader", "oddFooter", "evenHeader", "evenFooter", "firstHeader", "firstFooter" -> leer(e.getTextContent());
			case "row" -> estilo(e, "s");
			case "col" -> estilo(e, "style");
			case "c" -> {
				estilo(e, "s");
				celda(e);
			}
			case "f" -> {
				int largo = e.getTextContent().length();
				formulaMasLarga = Math.max(formulaMasLarga, largo);
				compartidas += largo == 0 || e.getAttribute("t").equals("shared") && !e.hasAttribute("ref") ? 1 : 0;
				caracteres += largo;
				if (!FormulaXlsx.admitida(e.getTextContent())) {
					String celda = ((Element) e.getParentNode()).getAttribute("r");
					rechazar(Motivo.CONTENIDO_NO_ADMITIDO, lugares.get(parte) + ": la fórmula de " + (CELDA.matcher(celda).matches() ? celda : "una celda")
							+ " no se admite. Solo puede hacer cuentas con celdas del mismo libro.");
					abrible = false;
				}
				// Las demás celdas de una fórmula compartida toman la de la primera: Excel ignora lo que digan.
				if (e.getAttribute("t").equals("shared") && !e.hasAttribute("ref") && !e.getTextContent().isBlank()) {
					noSeVe();
				}
			}
			default -> { }
		}
	}

	private void celda(Element c) {
		if (!CELDA.matcher(c.getAttribute("r")).matches()) {
			daniado();
		}
		boolean enLaCelda = c.getAttribute("t").equals("inlineStr");
		boolean conTexto = !hijos(c, "is").isEmpty();
		var valores = hijos(c, "v");
		if (conTexto && !enLaCelda || enLaCelda && (!valores.isEmpty() || !hijos(c, "f").isEmpty())) {
			noSeVe();
		}
		leer(conTexto ? c.getTextContent() : "");
		if (valores.isEmpty()) {
			return;
		}
		String valor = valores.getFirst().getTextContent();
		leer(valor);
		boolean valido = switch (c.getAttribute("t")) {
			case "s" -> {
				usos.merge(entero(valor), 1, Integer::sum);
				yield true;
			}
			case "b" -> valor.equals("0") || valor.equals("1");
			case "e" -> ERRORES.contains(valor);
			case "", "n" -> valor.isEmpty() || GramaticaXlsx.NUMERO.matcher(valor).matches();
			default -> true;
		};
		if (!valido) {
			daniado();
		}
	}

	private void leer(String texto) {
		caracteres += texto.length();
		textoMasLargo = Math.max(textoMasLargo, texto.length());
	}

	private void estilo(Element e, String atributo) {
		if (e.hasAttribute(atributo)) {
			if (entero(e.getAttribute(atributo)) >= estilos) {
				daniado();
			}
		}
	}

	private void elementoDeLibro(Element e) {
		switch (e.getLocalName()) {
			case "absPath" -> rechazar(Motivo.DATOS_PERSONALES, "El archivo guarda la carpeta donde se creó, que puede tener el nombre de una persona. " + INSPECCIONAR);
			case "fileSharing" -> rechazar(Motivo.DATOS_PERSONALES, "El archivo guarda el usuario que lo reservó. Quitá la protección de escritura y guardalo.");
			case "definedName" -> {
				if (!NOMBRES_DEFINIDOS.contains(e.getAttribute("name")) || !apuntaAHojas(e.getTextContent())) {
					noAdmitido("nombres definidos");
				}
			}
			default -> { }
		}
	}

	private boolean apuntaAHojas(String texto) {
		var referencia = REFERENCIA.matcher(texto);
		int fin = 0;
		while (fin < texto.length() && referencia.region(fin, texto.length()).lookingAt()) {
			String hoja = referencia.group(1);
			if (!hojas.contains(hoja.startsWith("'") ? hoja.substring(1, hoja.length() - 1).replace("''", "'") : hoja)) {
				return false;
			}
			fin = referencia.end();
		}
		return fin > 0 && fin == texto.length();
	}

	private void propiedades(String gramatica, Document documento) {
		GramaticaXlsx.recorrer(gramatica, documento, new GramaticaXlsx.Visita() {

			@Override
			public void elemento(Element e) {
				if (!propiedadAdmitida(e)) {
					sobrante();
				}
			}

			@Override
			public void noPrevisto(Element e) {
				sobrante();
			}

			@Override
			public void sobrante() {
				rechazar(Motivo.DATOS_PERSONALES, "Las propiedades del archivo tienen autor, título, empresa u otros datos. " + INSPECCIONAR);
			}
		});
	}

	private boolean propiedadAdmitida(Element e) {
		if (tieneElementos(e)) {
			return true;
		}
		String texto = e.getTextContent();
		if (e.getLocalName().equals("lpstr")) {
			Node lista = e.getParentNode();
			while (lista != null && !Set.of("HeadingPairs", "TitlesOfParts").contains(lista.getLocalName())) {
				lista = lista.getParentNode();
			}
			return lista != null && (lista.getLocalName().equals("HeadingPairs") ? TITULOS.contains(texto) : nombraHoja(texto));
		}
		var forma = PROPIEDAD.get(e.getLocalName());
		return texto.isBlank() || e.getLocalName().equals("i4") && texto.matches("[0-9]{1,4}") || forma != null && PROPIEDADES.get(forma).matcher(texto).matches();
	}

	private static boolean tieneElementos(Element e) {
		for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element) {
				return true;
			}
		}
		return false;
	}

	private boolean nombraHoja(String titulo) {
		var rango = RANGO_DE_IMPRESION.matcher(titulo);
		String hoja = rango.find() ? titulo.substring(0, rango.start()) : titulo;
		return hojas.contains(hoja) || hoja.startsWith("'") && hoja.endsWith("'") && hoja.length() > 2
				&& hojas.contains(hoja.substring(1, hoja.length() - 1).replace("''", "'"));
	}

	/** Vaciar una celda no siempre borra su texto de la tabla compartida. */
	private void textosCompartidos() {
		var textos = unica("sharedStrings").stream().flatMap(d -> elementos(d, "si").stream()).toList();
		if (usos.keySet().stream().anyMatch(i -> i >= textos.size())) {
			daniado();
		}
		for (int i = 0; i < textos.size(); i++) {
			int largo = textos.get(i).getTextContent().length();
			caracteres += (long) usos.getOrDefault(i, 0) * largo;
			textoMasLargo = Math.max(textoMasLargo, largo);
		}
		// Un texto se guarda una vez y se lee en cada celda: un archivo chico puede obligar a leer gigabytes.
		caracteres += compartidas * formulaMasLarga;
		if (caracteres > MAXIMO_LEIDO || textoMasLargo > MAXIMO_TEXTO || formulaMasLarga > MAXIMO_FORMULA) {
			rechazar(Motivo.ARCHIVO, DEMASIADO);
			return;
		}
		int sueltos = 0;
		for (int i = 0; i < textos.size(); i++) {
			sueltos += usos.containsKey(i) || textos.get(i).getTextContent().isBlank() ? 0 : 1;
		}
		if (sueltos > 0) {
			rechazar(Motivo.CONTENIDO_OCULTO, "El archivo conserva " + (sueltos == 1 ? "1 texto borrado" : sueltos + " textos borrados")
					+ " que ya no usa ninguna celda. " + REMEDIO);
		}
	}

	// Lo que no es XML

	private void imagen(byte[] contenido) {
		switch (ImagenIncrustada.revisar(contenido)) {
			case INVALIDA -> noAdmitido("una imagen que no es PNG ni JPG");
			case CON_METADATOS -> rechazar(Motivo.DATOS_PERSONALES,
					"Una imagen guarda datos propios, como autor, fecha o lugar. Reemplazala por una copia guardada sin esos datos.");
			case CON_SOBRANTE -> rechazar(Motivo.CONTENIDO_OCULTO,
					"Una imagen trae datos después de su final. Reemplazala por una copia guardada de nuevo con un editor de imágenes.");
			case LIMPIA -> {
				if (!Conocido.imagen(contenido)) {
					avisar(Motivo.DATOS_PERSONALES, "Hay una imagen que no está en las plantillas aprobadas. Comprobá que no muestre datos de una persona.");
				}
			}
		}
	}

	/** Lo agrega Excel al configurar la página, y el inspector de documentos no lo quita: rechazarlo no dejaría salida. */
	private void impresora(byte[] contenido) {
		if (contenido.length > MAXIMO_IMPRESORA) {
			noAdmitido("una configuración de impresora demasiado grande");
		}
		else if (DatoPersonal.esUsuario(new String(contenido, StandardCharsets.UTF_16LE)) || DatoPersonal.esUsuario(new String(contenido, StandardCharsets.ISO_8859_1))) {
			rechazar(Motivo.DATOS_PERSONALES, "La configuración de impresora guarda la carpeta de un usuario o un correo. Elegí otra impresora en Configurar página y guardalo.");
		}
		else {
			avisar(Motivo.CONTENIDO_OCULTO, "El archivo guarda el nombre de la impresora con la que se configuró la página. Las listas también lo llevarían.");
		}
	}

	// Hallazgos

	private void noSeVe() {
		rechazar(Motivo.CONTENIDO_OCULTO, "El archivo tiene datos que Excel no muestra. " + REMEDIO);
	}

	private void noAdmitido(String contenido) {
		rechazar(Motivo.CONTENIDO_NO_ADMITIDO, "El archivo tiene " + contenido + ", que una plantilla no puede llevar."
				+ REMEDIOS.getOrDefault(contenido, "").replace("@", INSPECCIONAR).replace("#", REMEDIO));
		abrible = false;
	}

	private void daniado() {
		rechazar(Motivo.ARCHIVO, DANIADO);
	}

	private void rechazar(Motivo motivo, String mensaje) {
		rechazos.add(new Hallazgo(motivo, mensaje));
		abrible &= motivo != Motivo.ARCHIVO;
	}

	private void avisar(Motivo motivo, String mensaje) {
		avisos.add(new Hallazgo(motivo, mensaje));
	}

	// Utilidades

	/** El documento de una de las partes que no se repiten, si está. */
	private Optional<Document> unica(String tipo) {
		return partes.entrySet().stream().filter(p -> p.getValue().equals(tipo)).map(p -> documentos.get(p.getKey())).findFirst();
	}

	private static int entero(String valor) {
		if (!valor.strip().matches("[0-9]{1,9}")) {
			throw new PlantillaNoCompatibleException("Un índice no es un número.");
		}
		return Integer.parseInt(valor.strip());
	}

	private static boolean esXml(String parte) {
		String nombre = parte.toLowerCase(Locale.ROOT);
		return nombre.endsWith(".xml") || nombre.endsWith(".rels");
	}

	private static List<Element> elementos(Node raiz, String nombre) {
		var nodos = raiz instanceof Document d ? d.getElementsByTagNameNS("*", nombre) : ((Element) raiz).getElementsByTagNameNS("*", nombre);
		List<Element> elementos = new ArrayList<>();
		for (int i = 0; i < nodos.getLength(); i++) {
			elementos.add((Element) nodos.item(i));
		}
		return elementos;
	}

	private static List<Element> hijos(Element padre, String nombre) {
		return PaqueteXlsx.hijos(padre, padre.getNamespaceURI(), nombre);
	}

	private static String nombrar(Map<String, String> nombres, String tipo, String otro) {
		return nombres.entrySet().stream().filter(n -> tipo.startsWith(n.getKey())).map(Map.Entry::getValue).findFirst().orElse(otro);
	}

	private static Map<String, String> ordenado(String... pares) {
		Map<String, String> mapa = new LinkedHashMap<>();
		for (int i = 0; i < pares.length; i += 2) {
			mapa.put(pares[i], pares[i + 1]);
		}
		return mapa;
	}
}
