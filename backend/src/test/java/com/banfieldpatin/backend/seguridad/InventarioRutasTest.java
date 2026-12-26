package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inventario estatico (sin contexto Spring ni base de datos) de las rutas HTTP de la aplicacion. Fija que
 * /api/auth/registro/invitacion es la unica ruta que crea usuarios y que no hay forma HTTP de crear un ADMIN
 * (REQ-INV-10, REQ-AUTH-13 S6). Una ruta mutante nueva obliga a actualizar este test de forma consciente.
 */
class InventarioRutasTest {

	/** Rutas mutantes esperadas, con el formato "METODO /ruta". */
	// Cancelar una solicitud cambia su estado y su versión; no borra ninguna fila ni un deportista.
	private static final Set<String> CANCELACIONES_LOGICAS = Set.of("DELETE /api/familia/solicitudes/deportistas/{id}", "DELETE /api/familia/solicitudes/responsabilidades/{id}", "DELETE /api/familia/solicitudes/correcciones/{id}");
	private static final Set<String> MUTANTES_ESPERADAS = Set.of("PUT /api/familia/competencias/{id}/deportistas/{deportistaId}/respuesta",
			"POST /api/familia/solicitudes/correcciones", "PUT /api/familia/solicitudes/correcciones/{id}", "DELETE /api/familia/solicitudes/correcciones/{id}",
			"POST /api/familia/solicitudes/deportistas", "PUT /api/familia/solicitudes/deportistas/{id}", "DELETE /api/familia/solicitudes/deportistas/{id}",
			"POST /api/familia/solicitudes/responsabilidades", "PUT /api/familia/solicitudes/responsabilidades/{id}", "DELETE /api/familia/solicitudes/responsabilidades/{id}",
			"POST /api/familia/tutores", "PUT /api/familia/tutores/{id}", "POST /api/admin/tutores/{id}/verificacion", "POST /api/admin/tutores/verificacion-lote", "POST /api/familia/mi-perfil", "PUT /api/familia/mi-perfil", "POST /api/familia/mi-perfil/reclamar-tutor", "POST /api/familia/deportistas/{id}/documentos", "POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo", "POST /api/familia/tutores/{id}/documentos", "POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo",
			// U21-BIS C5-1: contact and address of an athlete that is only theirs.
			"PUT /api/familia/deportistas/{id}/contacto",
			// U22-1: empadronamiento federativo (solo ADMIN).
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento/transicion",
			// U22-4: presentación federativa del apto (solo ADMIN).
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion/transicion",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/resolucion",
			// U22-7b: transferencias a la federación (solo ADMIN, sin borrado; la anulación conserva la marca).
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion/{transferenciaId}/anulacion",
			// U22-3: licencias competitivas (solo ADMIN).
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/cambio",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transicion",
			"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/efectivizar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/cancelar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/pago", "POST /api/admin/deportistas/{id}/comprobantes-pago", "PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}",
			"POST /api/auth/login",
			"POST /api/auth/admin/login",
			"POST /api/auth/logout",
			"POST /api/auth/invitaciones/validar",
			"POST /api/auth/registro/invitacion",
			"POST /api/admin/invitaciones",
			"POST /api/admin/invitaciones/{id}/revocar",
			"POST /api/auth/admin/mfa/enrolar",
			"POST /api/auth/admin/mfa/confirmar",
			"POST /api/auth/admin/mfa/verificar",
			"POST /api/admin/usuarios/{id}/mfa/reiniciar",
			// C3-B: resolver previamente una solicitud de deportista; no administra cuentas.
			"POST /api/admin/solicitudes-familiares/{id}/resolucion",
			// Gestion de familias (slice 2): alta, reemplazo completo y cambio de estado sin cascada.
			"POST /api/admin/familias",
			"PUT /api/admin/familias/{id}",
			"POST /api/admin/familias/{id}/activar",
			"POST /api/admin/familias/{id}/desactivar",
			// Tutores: alta, reemplazo completo y comandos C2-A de estado; sin DELETE ni PATCH.
			"POST /api/admin/familias/{familiaId}/tutores",
			"PUT /api/admin/tutores/{id}",
			"POST /api/admin/tutores/{id}/activar", "POST /api/admin/tutores/{id}/desactivar",
			"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores",
			"PUT /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}",
			"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}/revocar",
			// Deportistas (slice 4): alta, reemplazo completo y cambio de estado; sin DELETE ni PATCH.
			"POST /api/admin/deportistas",
			"PUT /api/admin/deportistas/{id}",
			"POST /api/admin/deportistas/{id}/activar",
			"POST /api/admin/deportistas/{id}/desactivar",
			"POST /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/revision",
			"PUT /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/datos-apto",
			// Revision de un DNI de un tutor (U19).
			"POST /api/admin/tutores/{tutorId}/documentos/{documentoId}/revision",
			// Vinculos (slice 5): lote de vinculacion, revocacion y cambio explicito de principal; sin DELETE ni PATCH.
			"POST /api/admin/familias/{familiaId}/deportistas",
			"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/revocar",
			"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/principal",
			"POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/desactivar", "POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/reactivar",
			// Temporadas (temp-1): alta y activacion; sin PUT, DELETE ni PATCH.
			"POST /api/admin/temporadas", "POST /api/admin/temporadas/{id}/activar",
			// Datos deportivos por temporada (temp-2): alta y reemplazo completo; sin DELETE ni PATCH.
			"POST /api/admin/deportistas/{deportistaId}/temporadas",
			"PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
			// Competencias (F6-1): alta y reemplazo en borrador; sin DELETE ni PATCH.
			"POST /api/admin/competencias", "PUT /api/admin/competencias/{id}",
			// F6-2: convocatoria y estados (solo ADMIN, sin borrado).
			"POST /api/admin/competencias/{id}/convocatorias", "POST /api/admin/competencias/{id}/convocatorias/todos", "POST /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/desconvocar", "POST /api/admin/competencias/{id}/publicar", "POST /api/admin/competencias/{id}/cerrar", "POST /api/admin/competencias/{id}/finalizar", "POST /api/admin/competencias/{id}/cancelar",
			// F6-4: respuesta registrada o corregida por ADMIN.
			"PUT /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/respuesta",
			// F7-2: datos propios de la lista de buena fe (solo ADMIN, sin DELETE expuesto).
			"PUT /api/admin/competencias/{id}/lista-buena-fe/categorias/{convocatoriaId}", "POST /api/admin/lista-buena-fe/plantillas", "POST /api/admin/lista-buena-fe/plantillas/{id}/prueba", "POST /api/admin/lista-buena-fe/plantillas/{id}/activacion", "POST /api/admin/lista-buena-fe/plantillas/{id}/retiro", "POST /api/admin/competencias/{id}/lista-buena-fe/borrador", "POST /api/admin/competencias/{id}/lista-buena-fe/versiones", "PUT /api/admin/lista-buena-fe/responsables/{funcion}", "PUT /api/admin/competencias/{id}/lista-buena-fe/cabecera", "PUT /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}", "POST /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}/restablecer");

	private static final Set<RequestMethod> MUTANTES = Set.of(RequestMethod.POST, RequestMethod.PUT,
			RequestMethod.PATCH, RequestMethod.DELETE);

	private static Set<String> rutas(boolean soloMutantes) throws ClassNotFoundException {
		ClassPathScanningCandidateComponentProvider escaner = new ClassPathScanningCandidateComponentProvider(false);
		escaner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
		Set<String> rutas = new TreeSet<>();
		for (BeanDefinition definicion : escaner.findCandidateComponents("com.banfieldpatin.backend")) {
			Class<?> tipo = Class.forName(definicion.getBeanClassName());
			// Los controladores sonda de src/test no son parte de la aplicacion.
			if (tipo.getSimpleName().startsWith("ControladorSonda")) {
				continue;
			}
			// Ni los controladores sonda anidados en una clase de prueba (p. ej. SesionVigenteHttpDbTest.Sonda).
			if (tipo.getEnclosingClass() != null && tipo.getEnclosingClass().getSimpleName().endsWith("Test")) {
				continue;
			}
			RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(tipo, RequestMapping.class);
			String prefijo = base == null || base.path().length == 0 ? "" : base.path()[0];
			for (Method metodo : tipo.getDeclaredMethods()) {
				RequestMapping mapeo = AnnotatedElementUtils.findMergedAnnotation(metodo, RequestMapping.class);
				if (mapeo == null) {
					continue;
				}
				String sufijo = mapeo.path().length == 0 ? "" : mapeo.path()[0];
				for (RequestMethod verbo : mapeo.method()) {
					if (!soloMutantes || MUTANTES.contains(verbo)) {
						rutas.add(verbo + " " + prefijo + sufijo);
					}
				}
			}
		}
		return rutas;
	}

	@Test
	void lasRutasMutantesSonExactamenteLasEsperadas() throws Exception {
		assertThat(rutas(true)).containsExactlyInAnyOrderElementsOf(MUTANTES_ESPERADAS);
	}

	@Test
	void soloElRegistroPorInvitacionCreaUsuariosYNoExisteRegistroLibre() throws Exception {
		Set<String> todas = rutas(false);

		assertThat(todas).contains("POST /api/auth/registro/invitacion");
		assertThat(todas).noneMatch(r -> r.endsWith(" /api/auth/registro"));
		assertThat(todas.stream().filter(r -> r.contains("registro"))).containsExactly(
				"POST /api/auth/registro/invitacion");
	}

	@Test
	void lasRutasDeSegundoFactorEstanBajoElPrefijoQueExigeTokenPendiente() throws Exception {
		assertThat(rutas(true).stream().filter(r -> r.contains("/mfa/") && !r.contains("{id}")))
				.allMatch(r -> r.startsWith("POST /api/auth/admin/mfa/"));
	}

	@Test
	void ningunaRutaHttpCreaAdministradores() throws Exception {
		Set<String> mutantes = rutas(true);

		// La unica ruta mutante bajo /usuarios es el reinicio de MFA (no crea ni modifica cuentas).
		assertThat(mutantes.stream().filter(r -> r.contains("/usuarios")))
				.containsExactly("POST /api/admin/usuarios/{id}/mfa/reiniciar");
		assertThat(mutantes).noneMatch(r -> r.contains("/administradores") || r.contains("/admins")
				|| r.contains("/bootstrap"));
		// Bajo /api/admin se emiten y revocan invitaciones, se reinicia el MFA de otro ADMIN y se gestionan familias,
		// tutores, deportistas y vinculos (lista ampliada A PROPOSITO en los slices 2 a 5; cada slice siguiente la amplia de
		// forma consciente).
		assertThat(mutantes.stream().filter(r -> r.contains("/api/admin/"))).containsExactlyInAnyOrder(
				"POST /api/admin/competencias", "PUT /api/admin/competencias/{id}",
			// F6-2: convocatoria y estados (solo ADMIN, sin borrado).
			"POST /api/admin/competencias/{id}/convocatorias", "POST /api/admin/competencias/{id}/convocatorias/todos", "POST /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/desconvocar", "POST /api/admin/competencias/{id}/publicar", "POST /api/admin/competencias/{id}/cerrar", "POST /api/admin/competencias/{id}/finalizar", "POST /api/admin/competencias/{id}/cancelar",
			// F6-4: respuesta registrada o corregida por ADMIN.
			"PUT /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/respuesta",
			// F7-2: datos propios de la lista de buena fe (solo ADMIN, sin DELETE expuesto).
			"PUT /api/admin/competencias/{id}/lista-buena-fe/categorias/{convocatoriaId}", "POST /api/admin/lista-buena-fe/plantillas", "POST /api/admin/lista-buena-fe/plantillas/{id}/prueba", "POST /api/admin/lista-buena-fe/plantillas/{id}/activacion", "POST /api/admin/lista-buena-fe/plantillas/{id}/retiro", "POST /api/admin/competencias/{id}/lista-buena-fe/borrador", "POST /api/admin/competencias/{id}/lista-buena-fe/versiones", "PUT /api/admin/lista-buena-fe/responsables/{funcion}", "PUT /api/admin/competencias/{id}/lista-buena-fe/cabecera", "PUT /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}", "POST /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}/restablecer",
				"POST /api/admin/invitaciones", "POST /api/admin/invitaciones/{id}/revocar",
				"POST /api/admin/solicitudes-familiares/{id}/resolucion",
				"POST /api/admin/usuarios/{id}/mfa/reiniciar",
				"POST /api/admin/familias", "PUT /api/admin/familias/{id}",
				"POST /api/admin/familias/{id}/activar", "POST /api/admin/familias/{id}/desactivar",
				"POST /api/admin/familias/{familiaId}/tutores", "PUT /api/admin/tutores/{id}",
				"POST /api/admin/tutores/{id}/activar", "POST /api/admin/tutores/{id}/desactivar",
				"POST /api/admin/deportistas", "PUT /api/admin/deportistas/{id}",
				"POST /api/admin/deportistas/{id}/activar", "POST /api/admin/deportistas/{id}/desactivar",
				"POST /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/revision",
				"PUT /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/datos-apto",
				"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores",
				"PUT /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}",
				"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}/revocar",
				"POST /api/admin/tutores/{tutorId}/documentos/{documentoId}/revision",
				// U21-BIS C2: verificar u observar los datos declarados de un tutor (uno o en lote); no crea cuentas ni permisos.
				"POST /api/admin/tutores/{id}/verificacion", "POST /api/admin/tutores/verificacion-lote",
				"POST /api/admin/familias/{familiaId}/deportistas",
				"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/revocar",
				"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/principal",
			"POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/desactivar", "POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/reactivar",
				"POST /api/admin/temporadas", "POST /api/admin/temporadas/{id}/activar",
				"POST /api/admin/deportistas/{deportistaId}/temporadas",
				"PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
				// U22-1: abrir y transicionar el empadronamiento federativo (solo ADMIN, sin borrado).
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento/transicion",
				// U22-4: abrir y transicionar la presentación del apto (solo ADMIN, sin borrado).
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion/transicion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/resolucion",
				// U22-3: registrar, cambiar, transicionar y hacer efectivo el cambio de licencia (solo ADMIN, sin borrado).
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/cambio",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transicion",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/efectivizar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/cancelar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/pago", "POST /api/admin/deportistas/{id}/comprobantes-pago",
				// U22-7a: aranceles por temporada (alta y cambio de importe, sin borrado).
				"PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}",
				// U22-7b: registrar y anular la transferencia a la federación de una licencia (sin borrado).
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion/{transferenciaId}/anulacion");
	}

	@Test
	void laGestionDeFamiliasSoloTieneLasRutasMutantesPrevistasYNingunaBorra() throws Exception {
		Set<String> mutantes = rutas(true);

		assertThat(mutantes.stream().filter(r -> r.contains("/api/admin/familias"))).containsExactlyInAnyOrder(
				"POST /api/admin/familias", "PUT /api/admin/familias/{id}",
				"POST /api/admin/familias/{id}/activar", "POST /api/admin/familias/{id}/desactivar",
				"POST /api/admin/familias/{familiaId}/tutores", "POST /api/admin/familias/{familiaId}/deportistas",
				"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/revocar",
				"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/principal",
				// U21-BIS C0: quitar y devolver el acceso a una cuenta FAMILIA (no crea ni borra cuentas).
				"POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/desactivar", "POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/reactivar");
		assertThat(mutantes).noneMatch(r -> (r.startsWith("DELETE ") && !CANCELACIONES_LOGICAS.contains(r)) || r.startsWith("PATCH "));
	}

	@Test
	void losTutoresSoloSeCreanBajoUnaFamiliaYSeReemplazanPorIdSinBorradoNiCambioDeFamilia() throws Exception {
		Set<String> mutantes = rutas(true);

		assertThat(mutantes.stream().filter(r -> r.contains("/tutores"))).containsExactlyInAnyOrder(
				"POST /api/admin/familias/{familiaId}/tutores", "PUT /api/admin/tutores/{id}",
				"POST /api/admin/tutores/{id}/activar", "POST /api/admin/tutores/{id}/desactivar",
				// Carga y reemplazo familiar de los DNI de un tutor (U19): no crean, borran ni cambian al tutor.
				"POST /api/familia/tutores/{id}/documentos", "POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo",
				// Revision administrativa de un DNI de un tutor (U19): no crea, borra ni cambia al tutor.
				"POST /api/admin/tutores/{tutorId}/documentos/{documentoId}/revision",
				// U21-BIS C2: la familia carga y edita a otros adultos de SU familia (sin cuenta, sin permisos, sin vínculos) y
				// ADMIN verifica u observa lo declarado. Ninguna borra ni cambia la familia de un tutor.
				"POST /api/familia/tutores", "PUT /api/familia/tutores/{id}",
				"POST /api/admin/tutores/{id}/verificacion", "POST /api/admin/tutores/verificacion-lote");
		assertThat(rutas(false).stream().filter(r -> r.contains("/api/admin/tutores"))).containsExactlyInAnyOrder(
				"GET /api/admin/tutores/{id}", "PUT /api/admin/tutores/{id}", "GET /api/admin/tutores/{id}/documentos",
				"POST /api/admin/tutores/{id}/activar", "POST /api/admin/tutores/{id}/desactivar",
				"POST /api/admin/tutores/{tutorId}/documentos/{documentoId}/revision", "GET /api/admin/tutores/{tutorId}/documentos/{documentoId}/archivo",
				"GET /api/admin/tutores/por-verificar", "POST /api/admin/tutores/{id}/verificacion",
				"POST /api/admin/tutores/verificacion-lote");
		assertThat(mutantes).noneMatch(r -> (r.startsWith("DELETE ") && !CANCELACIONES_LOGICAS.contains(r)) || r.startsWith("PATCH "));
	}

	@Test
	void losDeportistasSoloSeCreanReemplazanYCambianDeEstadoSinBorradoNiPatch() throws Exception {
		Set<String> mutantes = rutas(true);

		assertThat(mutantes.stream().filter(r -> r.contains("/api/admin/deportistas") && !r.contains("/temporadas")))
				.containsExactlyInAnyOrder("POST /api/admin/deportistas", "PUT /api/admin/deportistas/{id}",
						"POST /api/admin/deportistas/{id}/activar", "POST /api/admin/deportistas/{id}/desactivar",
						"POST /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/revision",
						// Corrección administrativa de los datos de un apto físico (U21): reemplazo de datos, sin borrado ni PATCH.
						"PUT /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/datos-apto",
						// Responsables (C2-B): alta idempotente, tipo declarado y revocación individual; sin borrado.
						"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores",
						"PUT /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}",
						"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}/revocar",
						// U22-7a: carga del comprobante de pago de licencia (solo ADMIN, sin reemplazo ni borrado).
						"POST /api/admin/deportistas/{id}/comprobantes-pago");
		assertThat(rutas(false).stream().filter(r -> r.contains("/api/admin/deportistas") && !r.contains("/temporadas")))
				.containsExactlyInAnyOrder("GET /api/admin/deportistas", "POST /api/admin/deportistas",
				"GET /api/admin/deportistas/{id}",
				"PUT /api/admin/deportistas/{id}", "POST /api/admin/deportistas/{id}/activar",
				"POST /api/admin/deportistas/{id}/desactivar", "GET /api/admin/deportistas/{deportistaId}/familias",
				"GET /api/admin/deportistas/{deportistaId}/vinculos", "GET /api/admin/deportistas/{id}/documentos",
				"GET /api/admin/deportistas/{deportistaId}/vinculos-tutores",
				"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores",
				"PUT /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}",
				"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}/revocar",
				// Checklist documental parcial (U20): lectura calculada, sin escritura.
				"GET /api/admin/deportistas/{id}/checklist-documental",
				// Athlete summary (F9-1): read only.
				"GET /api/admin/deportistas/{id}/resumen",
				// Descarga auditada de un documento (U16): lectura, sin escritura del documento.
				"GET /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/archivo",
				"POST /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/revision",
				"PUT /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/datos-apto",
				"POST /api/admin/deportistas/{id}/comprobantes-pago");
		assertThat(mutantes).noneMatch(r -> (r.startsWith("DELETE ") && !CANCELACIONES_LOGICAS.contains(r)) || r.startsWith("PATCH "));
	}

	@Test
	void losVinculosSoloSeCreanRevocanYCambianDePrincipalPorLasTresRutasPrevistasSinBorradoNiPatch() throws Exception {
		Set<String> mutantes = rutas(true);

		assertThat(mutantes.stream().filter(r -> r.contains("/deportistas") && r.contains("/api/admin/familias/")))
				.containsExactlyInAnyOrder("POST /api/admin/familias/{familiaId}/deportistas",
						"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/revocar",
						"POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/principal");
		assertThat(rutas(false).stream().filter(r -> r.startsWith("GET ") && r.contains("/deportistas")
				&& (r.contains("/familias/{familiaId}/") || r.endsWith("/familias"))))
				.containsExactlyInAnyOrder("GET /api/admin/familias/{familiaId}/deportistas",
						"GET /api/admin/deportistas/{deportistaId}/familias");
		// U11-A: la revision de los vinculos de un deportista se lee por una ruta GET propia (sin escritura).
		assertThat(rutas(false).stream().filter(r -> r.endsWith("/vinculos")))
				.containsExactly("GET /api/admin/deportistas/{deportistaId}/vinculos");
		assertThat(mutantes).noneMatch(r -> (r.startsWith("DELETE ") && !CANCELACIONES_LOGICAS.contains(r)) || r.startsWith("PATCH "));
	}

	@Test
	void lasTemporadasSoloSeCreanYSeActivanSinReemplazoBorradoNiPatch() throws Exception {
		assertThat(rutas(true).stream().filter(r -> r.contains("/api/admin/temporadas") && !r.contains("/deportistas")))
				.containsExactlyInAnyOrder("POST /api/admin/temporadas", "POST /api/admin/temporadas/{id}/activar",
						"PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}");
		assertThat(rutas(false).stream().filter(r -> r.contains("/api/admin/temporadas") && !r.contains("/deportistas")))
				.containsExactlyInAnyOrder(
				"GET /api/admin/temporadas", "POST /api/admin/temporadas", "GET /api/admin/temporadas/{id}",
				"POST /api/admin/temporadas/{id}/activar", "GET /api/admin/temporadas/{temporadaId}/aranceles", "PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}",
				"GET /api/admin/temporadas/{temporadaId}/transferencias-federacion",
				"GET /api/admin/temporadas/{temporadaId}/empadronamientos");
	}

	@Test
	void losDatosDeportivosPorTemporadaSoloSeCreanYSeReemplazanSinBorradoNiPatch() throws Exception {
		assertThat(rutas(true).stream().filter(r -> r.contains("/api/admin/") && r.contains("/temporadas") && r.contains("/deportistas")
				&& !r.contains("/empadronamiento") && !r.contains("/licencias") && !r.contains("/apto-presentacion") && !r.contains("/presentacion-federativa")))
				.containsExactlyInAnyOrder("POST /api/admin/deportistas/{deportistaId}/temporadas",
						"PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}");
	}

	@Test
	void lasLicenciasSoloSeRegistranYSeTransicionanSinBorradoNiPatch() throws Exception {
		assertThat(rutas(false).stream().filter(r -> r.contains("/licencias"))).containsExactlyInAnyOrder("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/cambio", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transicion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/efectivizar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/cancelar", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/pago",
				// U22-7b: transferencia a la federación por licencia (consulta, registro y anulación).
				"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion/{transferenciaId}/anulacion");
	}

	@Test
	void elEmpadronamientoSoloSeAbreYSeTransicionaSinBorradoNiPatch() throws Exception {
		assertThat(rutas(false).stream().filter(r -> r.contains("/empadronamiento"))).containsExactlyInAnyOrder(
				// Panel de la temporada (U22-5): lectura.
				"GET /api/admin/temporadas/{temporadaId}/empadronamientos",
				// Portal familiar (U22-6): solo lectura, la FAMILIA nunca abre ni transiciona.
				"GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
				"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento/transicion");
		assertThat(rutas(false).stream().filter(r -> r.contains("/api/admin/") && r.contains("/temporadas") && r.contains("/deportistas")
				&& !r.contains("/empadronamiento") && !r.contains("/licencias")))
				.containsExactlyInAnyOrder("GET /api/admin/deportistas/{deportistaId}/temporadas",
						// Apto físico por temporada (U21): lectura calculada, sin escritura.
						"GET /api/admin/deportistas/{id}/temporadas/{temporadaId}/apto-fisico",
						// Presentación federativa del apto (U22-4): se abre y se transiciona, sin borrado ni PATCH.
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion/transicion",
						// Preparación asistida (U22-8): lectura.
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}",
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/documentos.zip",
						// Entrega a la extensión (T8-4): lectura condicionada a un envío habilitado.
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/entrega",
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/documentos/{documentoId}",
						"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/resolucion",
						// Checklist federativo (U22-2): lectura calculada, sin escritura.
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/checklist-federativo",
						"POST /api/admin/deportistas/{deportistaId}/temporadas",
						"GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
						"PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
						"GET /api/admin/temporadas/{temporadaId}/deportistas");
	}

	@Test
	void lasUnicasRutasMutantesFamiliaresSonLaCargaAutorizadaElPerfilPropioYLosAdultosDeclarados() throws Exception {
		// La carga documental es la única excepción explícita al portal de lectura.
		assertThat(rutas(true).stream().filter(r -> r.contains(" /api/familia/") || r.endsWith(" /api/familia"))).containsExactlyInAnyOrder("POST /api/familia/deportistas/{id}/documentos", "POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo", "POST /api/familia/tutores/{id}/documentos", "POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo",
				// F6-3: la familia responde si participa su deportista convocado (R7: sin texto libre).
				"PUT /api/familia/competencias/{id}/deportistas/{deportistaId}/respuesta",
				// U21-BIS C1: la familia declara su PROPIO perfil de tutor y reclama a una persona de su familia (declaración: no
				// crea cuentas, no concede permisos, no toca vínculos ni responsabilidades).
				"POST /api/familia/mi-perfil", "PUT /api/familia/mi-perfil", "POST /api/familia/mi-perfil/reclamar-tutor",
				// U21-BIS C2: la familia carga y edita a otros adultos de su familia (declaración: sin cuenta ni permisos).
				"POST /api/familia/tutores", "PUT /api/familia/tutores/{id}",
				// U21-BIS C5-1: contact and address of an athlete that is only theirs.
				"PUT /api/familia/deportistas/{id}/contacto",
				"POST /api/familia/solicitudes/deportistas", "PUT /api/familia/solicitudes/deportistas/{id}", "DELETE /api/familia/solicitudes/deportistas/{id}",
			"POST /api/familia/solicitudes/responsabilidades", "PUT /api/familia/solicitudes/responsabilidades/{id}", "DELETE /api/familia/solicitudes/responsabilidades/{id}",
				"POST /api/familia/solicitudes/correcciones", "PUT /api/familia/solicitudes/correcciones/{id}", "DELETE /api/familia/solicitudes/correcciones/{id}");
	}

	@Test
	void elPortalConservaLasLecturasYAgregaLaFichaMinimaYLaCargaDocumental() throws Exception {
		// Slice 6: la lista COMPLETA de rutas bajo /api/familia (de cualquier metodo). Agregar una (aunque sea GET) obliga a
		// actualizar esta prueba, el contrato de docs/FAMILIAS-DEPORTISTAS.md y RutasDocumentadasTest de forma consciente.
		assertThat(rutas(false).stream().filter(r -> r.contains(" /api/familia"))).containsExactlyInAnyOrder(
				// Competencias publicadas con deportistas propios convocados y su respuesta (F6-3).
				"GET /api/familia/competencias", "GET /api/familia/competencias/{id}",
				"PUT /api/familia/competencias/{id}/deportistas/{deportistaId}/respuesta",
				// Home tasks (F9-3): read only.
				"GET /api/familia/pendientes",
				"GET /api/familia/mi-familia", "GET /api/familia/deportistas", "GET /api/familia/deportistas/{id}", "GET /api/familia/deportistas/{id}/documentos", "GET /api/familia/deportistas/{id}/checklist-documental", "GET /api/familia/deportistas/{id}/temporadas/{temporadaId}/apto-fisico", "GET /api/familia/tutores/{id}/documentos",
				// Datos deportivos anuales (temp-3): historial y detalle de un deportista propio.
				"GET /api/familia/deportistas/{deportistaId}/temporadas",
				"GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}",
				// Empadronamiento federativo de un deportista propio (U22-6): solo lectura.
				"GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
				// Disponibilidad de la carga documental (U15): lectura de configuración, no escribe.
				"GET /api/familia/documentos/disponibilidad",
				// Ficha minima de un deportista propio (FE-04): datos generales y temporada vigente, sin datos sensibles.
				"GET /api/familia/deportistas/{deportistaId}/ficha", "GET /api/familia/deportistas/{deportistaId}/responsables", "POST /api/familia/deportistas/{id}/documentos",
				// Reemplazo de un DNI observado (U18): misma carga autorizada, ruta dedicada.
				"POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo",
				// Carga y reemplazo familiar de los DNI de un tutor (U19).
				"POST /api/familia/tutores/{id}/documentos", "POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo",
				// Perfil propio y reclamo de una persona de la familia (U21-BIS C1).
				"GET /api/familia/mi-perfil", "POST /api/familia/mi-perfil", "PUT /api/familia/mi-perfil",
				"POST /api/familia/mi-perfil/reclamar-tutor",
				// Otros adultos de la familia (U21-BIS C2).
				"GET /api/familia/tutores", "POST /api/familia/tutores", "PUT /api/familia/tutores/{id}",
				// U21-BIS C5-1: contact and address of an athlete that is only theirs.
				"GET /api/familia/deportistas/{id}/contacto", "PUT /api/familia/deportistas/{id}/contacto",
				"GET /api/familia/solicitudes/deportistas", "GET /api/familia/solicitudes/deportistas/{id}", "POST /api/familia/solicitudes/deportistas", "PUT /api/familia/solicitudes/deportistas/{id}", "DELETE /api/familia/solicitudes/deportistas/{id}",
				"GET /api/familia/solicitudes/responsabilidades", "GET /api/familia/solicitudes/responsabilidades/{id}", "POST /api/familia/solicitudes/responsabilidades", "PUT /api/familia/solicitudes/responsabilidades/{id}", "DELETE /api/familia/solicitudes/responsabilidades/{id}",
				"GET /api/familia/solicitudes/correcciones", "GET /api/familia/solicitudes/correcciones/{id}", "POST /api/familia/solicitudes/correcciones", "PUT /api/familia/solicitudes/correcciones/{id}", "DELETE /api/familia/solicitudes/correcciones/{id}");
	}
}
