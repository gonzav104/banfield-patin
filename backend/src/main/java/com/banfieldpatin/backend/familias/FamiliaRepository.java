package com.banfieldpatin.backend.familias;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FamiliaRepository extends JpaRepository<Familia, UUID> {

	/** Familia activa tomada FOR SHARE hasta el fin de la transacción: una desactivación concurrente espera (login, V20). */
	@Query(value = "select f.id from gestion_patin.familia f where f.id = :id and f.escuela_id = :escuelaId and f.activa for share",
			nativeQuery = true)
	java.util.Optional<UUID> bloquearActivaParaCompartir(@Param("id") UUID id, @Param("escuelaId") UUID escuelaId);

	Optional<Familia> findByIdAndEscuelaId(UUID id, UUID escuelaId);

	/**
	 * Familias activas de la escuela cuyo nombre contiene {@code busqueda} (sin distinguir mayusculas).
	 * {@code busqueda} llega con los comodines de LIKE ya escapados con '!' ("" = sin filtro).
	 */
	@Query("""
			select f from Familia f
			where f.escuelaId = :escuelaId and f.activa = true
			  and (:busqueda = '' or lower(f.nombreReferencia) like lower(concat('%', :busqueda, '%')) escape '!')
			order by lower(f.nombreReferencia), f.id
			""")
	Page<Familia> buscarActivas(@Param("escuelaId") UUID escuelaId, @Param("busqueda") String busqueda,
			Pageable pageable);

	/**
	 * Listado administrativo de la escuela. {@code estado} es el nombre de un {@code FiltroEstado}
	 * (TODOS, ACTIVOS o INACTIVOS; centinela en lugar de un parametro nulo) y {@code busqueda} llega con los comodines
	 * de LIKE escapados con '!' ("" = sin filtro).
	 */
	@Query(value = """
			select f from Familia f
			where f.escuelaId = :escuelaId
			  and (:estado = 'TODOS' or (:estado = 'ACTIVOS' and f.activa = true)
			    or (:estado = 'INACTIVOS' and f.activa = false))
			  and (:busqueda = '' or lower(f.nombreReferencia) like lower(concat('%', :busqueda, '%')) escape '!')
			order by lower(f.nombreReferencia), f.id
			""",
			countQuery = """
			select count(f) from Familia f
			where f.escuelaId = :escuelaId
			  and (:estado = 'TODOS' or (:estado = 'ACTIVOS' and f.activa = true)
			    or (:estado = 'INACTIVOS' and f.activa = false))
			  and (:busqueda = '' or lower(f.nombreReferencia) like lower(concat('%', :busqueda, '%')) escape '!')
			""")
	Page<Familia> buscar(@Param("escuelaId") UUID escuelaId, @Param("estado") String estado,
			@Param("busqueda") String busqueda, Pageable pageable);

	/** Minusculas, sin signos diacriticos y con un solo espacio entre palabras, como la busqueda, sobre {@code (texto)}: se abre con esta constante y se cierra con la siguiente. */
	String SIN_ACENTOS = "lower(regexp_replace(regexp_replace(normalize(";
	String FIN_SIN_ACENTOS = ", NFD), '[\\u0300-\\u036f]', '', 'g'), '\\s+', ' ', 'g')) like '%' || :busqueda || '%' escape '!'";

	/**
	 * La busqueda mira el nombre de la familia y el de los integrantes que el listado muestra: tutores activos y deportistas
	 * activos con vinculo ACTIVO. "nombre apellido nombre" cubre los dos ordenes. Las familias se eligen por pertenencia a un
	 * conjunto ({@code in}), asi que varias coincidencias no repiten la familia ni alteran la pagina o el total.
	 */
	String CON_INTEGRANTES = """
			from gestion_patin.familia f
			where f.escuela_id = :escuelaId
			  and (:estado = 'TODOS' or f.activa = (:estado = 'ACTIVOS'))
			  and (:busqueda = '' or """ + " " + SIN_ACENTOS + "f.nombre_referencia" + FIN_SIN_ACENTOS + """

			    or f.id in (
			      select t.familia_id from gestion_patin.tutor t
			      where t.escuela_id = :escuelaId and t.activo
			        and """ + " " + SIN_ACENTOS + "t.nombre || ' ' || t.apellido || ' ' || t.nombre" + FIN_SIN_ACENTOS + """

			      union all
			      select fd.familia_id from gestion_patin.familia_deportista fd
			      join gestion_patin.deportista d on d.id = fd.deportista_id and d.escuela_id = fd.escuela_id
			      where fd.escuela_id = :escuelaId and fd.estado = 'ACTIVO' and d.activo
			        and """ + " " + SIN_ACENTOS + "d.nombre || ' ' || d.apellido || ' ' || d.nombre" + FIN_SIN_ACENTOS + "))\n";

	/**
	 * {@link #buscar} con busqueda tambien por integrante y sin distinguir acentos. {@code busqueda} llega de
	 * {@code Busqueda.patronLikeSinAcentos} ("" = sin filtro).
	 */
	@Query(value = "select f.* " + CON_INTEGRANTES + "order by lower(f.nombre_referencia), f.id",
			countQuery = "select count(*) " + CON_INTEGRANTES, nativeQuery = true)
	Page<Familia> buscarConIntegrantes(@Param("escuelaId") UUID escuelaId, @Param("estado") String estado,
			@Param("busqueda") String busqueda, Pageable pageable);

	/**
	 * Portal de FAMILIA: la familia del propio usuario en UNA sentencia con el predicado de escuela y {@code activa = true}.
	 * Una familia inactiva ya no llega aqui (la revalidacion central de la sesion corta antes con 401); el predicado se
	 * conserva como defensa en profundidad. No hay predicado sobre usuarios: lo cubre esa revalidacion (R2).
	 */
	@Query("""
			select f from Familia f
			where f.id = :familiaId and f.escuelaId = :escuelaId and f.activa = true
			""")
	Optional<Familia> buscarDelPortal(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId);
}
