package com.banfieldpatin.backend.familias.dto;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.familias.Familia;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Fila del listado administrativo; las cantidades y los integrantes se obtienen con consultas agrupadas (sin N+1).
 * {@code tutores} y {@code deportistas} viajan solo si se pidieron ({@code incluirIntegrantes}); si no, no figuran en el JSON.
 */
public record FamiliaAdminResumen(UUID id, String nombreReferencia, boolean activa, long cantidadTutores,
		long cantidadDeportistasActivos,
		@JsonInclude(JsonInclude.Include.NON_NULL) @Schema(description = "Tutores activos; solo con incluirIntegrantes") List<IntegranteFamilia> tutores,
		@JsonInclude(JsonInclude.Include.NON_NULL) @Schema(description = "Deportistas activos con vínculo activo; solo con incluirIntegrantes") List<IntegranteFamilia> deportistas) {

	/** {@code cantidadDeportistasActivos}: vinculos ACTIVOS cuyo deportista esta activo (los demas no cuentan). */
	public static FamiliaAdminResumen de(Familia f, long cantidadTutores, long cantidadDeportistasActivos) {
		return new FamiliaAdminResumen(f.getId(), f.getNombreReferencia(), f.isActiva(), cantidadTutores,
				cantidadDeportistasActivos, null, null);
	}

	/** {@code tutores}: solo los activos; {@code cantidadTutores} sigue contando los de cualquier estado. */
	public static FamiliaAdminResumen conIntegrantes(Familia f, long cantidadTutores, List<IntegranteFamilia> tutores,
			List<IntegranteFamilia> deportistas) {
		return new FamiliaAdminResumen(f.getId(), f.getNombreReferencia(), f.isActiva(), cantidadTutores,
				deportistas.size(), List.copyOf(tutores), List.copyOf(deportistas));
	}

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "FamiliaAdminResumen[id=" + id + "]";
	}
}
