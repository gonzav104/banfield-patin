package com.banfieldpatin.backend.configuracion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import com.banfieldpatin.backend.familias.responsables.ResponsablesPropiedades;

/**
 * Every feature flag declared in application*.yml is off when no environment variable is set. Each file is read on its own
 * and its placeholders are resolved against that file alone, so the environment of the machine running the test cannot
 * change the result.
 */
class BanderasApagadasPorDefectoTest {

	private static final List<String> BANDERAS = List.of(
			"banfield.bootstrap-admin.habilitado",
			"banfield.autoservicio.contacto.habilitado",
			"banfield.autoservicio.perfil-habilitado",
			"banfield.autoservicio.tutores-habilitado",
			"banfield.autoservicio.solicitudes.habilitado",
			"banfield.autoservicio.correcciones.habilitado",
			"banfield.autoservicio.responsabilidades.habilitado",
			"banfield.cuentas.gestion-habilitada",
			"banfield.lista-buena-fe.plantillas.habilitado",
			"banfield.documentos.carga.habilitada",
			"banfield.documentos.storage.habilitado");

	@Test
	void todasLasBanderasDeLosYmlSonFalsasSinVariablesDeEntorno() throws Exception {
		var valores = new LinkedHashMap<String, String>();
		var encontradas = new ArrayList<String>();
		var archivos = new PathMatchingResourcePatternResolver().getResources("classpath*:application*.yml");
		assertThat(Arrays.stream(archivos).map(a -> a.getFilename())).contains("application.yml", "application-dev.yml",
				"application-prod.yml");
		for (var archivo : archivos) {
			for (PropertySource<?> documento : new YamlPropertySourceLoader().load(archivo.getFilename(), archivo)) {
				var fuentes = new MutablePropertySources();
				fuentes.addLast(documento);
				var resolutor = new PropertySourcesPropertyResolver(fuentes);
				for (String clave : ((EnumerablePropertySource<?>) documento).getPropertyNames()) {
					if (clave.startsWith("banfield.") && clave.contains("habilitad")) {
						encontradas.add(clave);
						valores.put(archivo.getFilename() + ": " + clave, resolutor.getProperty(clave));
					}
				}
			}
		}
		assertThat(encontradas).containsAll(BANDERAS);
		assertThat(valores).allSatisfy((bandera, valor) -> assertThat(valor).as(bandera).isEqualTo("false"));
	}

	/** This flag is not declared in any yml: its default lives in the properties record. */
	@Test
	void elAltaDeResponsablesEsFalsaSinConfiguracion() {
		assertThat(new Binder(List.of()).bindOrCreate("banfield.responsables", ResponsablesPropiedades.class)
				.altaHabilitada()).isFalse();
	}
}
