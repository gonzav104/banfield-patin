package com.banfieldpatin.backend.ficha;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.deportistas.dto.DeportistaResumen;

/**
 * Pagina del listado administrativo de deportistas. Conserva {@code contenido}, {@code pagina}, {@code tamanio} y
 * {@code totalElementos}. Solo si se piden los estados agrega (si no, van nulos) la temporada aplicada ({@code null} si la escuela no tiene ninguna activa), las
 * categorias y divisionales que tienen en ella los deportistas del estado elegido (opciones de los filtros) y que modulos estan habilitados, para que un
 * estado ausente por modulo apagado no se confunda con uno inexistente o pendiente.
 */
public record ListadoDeportistas(List<DeportistaResumen> contenido, int pagina, int tamanio, long totalElementos,
		UUID temporadaId, List<String> categorias, List<String> divisionales, Modulos modulos) {

	public record Modulos(boolean documentos, boolean empadronamiento) {
	}
}
