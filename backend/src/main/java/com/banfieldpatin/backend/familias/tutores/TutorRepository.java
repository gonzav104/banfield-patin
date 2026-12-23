package com.banfieldpatin.backend.familias.tutores;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Toda consulta lleva el predicado de escuela: un id de otra escuela es indistinguible de uno inexistente. */
public interface TutorRepository extends JpaRepository<Tutor, UUID> {

 /** Alcance de tutor independiente del vinculo familia-deportista. */
 String ALCANCE_FAMILIA = """
 from Tutor t join Familia f on f.id = t.familiaId and f.escuelaId = t.escuelaId
 where t.escuelaId = :escuelaId and t.familiaId = :familiaId
 and t.activo = true and f.activa = true
 """;

 boolean existsByIdAndEscuelaId(UUID id, UUID escuelaId);

 @Query("select t.id " + ALCANCE_FAMILIA + " and t.id = :tutorId")
 Optional<UUID> tutorEnAlcance(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
         @Param("tutorId") UUID tutorId);

	Optional<Tutor> findByIdAndEscuelaId(UUID id, UUID escuelaId);

	/** Tutores de la familia (cualquier estado) ordenados por apellido, nombre y id. */
	@Query("""
			select t from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId = :familiaId
			order by lower(t.apellido), lower(t.nombre), t.id
			""")
	List<Tutor> deFamilia(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId);

	/** Solo los tutores activos de la familia (los usara el portal de FAMILIA); mismo orden que {@link #deFamilia}. */
	@Query("""
			select t from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId = :familiaId and t.activo = true
			order by lower(t.apellido), lower(t.nombre), t.id
			""")
	List<Tutor> activosDeFamilia(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId);

	/**
	 * Cantidad de tutores por familia en UNA sola consulta agrupada (las familias sin tutores no aparecen). Es la base
	 * del listado administrativo sin N+1.
	 */
	@Query("""
			select new com.banfieldpatin.backend.familias.tutores.ConteoTutores(t.familiaId, count(t))
			from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId in :familiaIds
			group by t.familiaId
			""")
	List<ConteoTutores> contarPorFamilia(@Param("escuelaId") UUID escuelaId,
			@Param("familiaIds") Collection<UUID> familiaIds);

	/**
	 * Nombre y estado de los tutores de esas familias en UNA consulta: alcanza para mostrar los activos y para contarlos a
	 * todos, sin {@link #contarPorFamilia}.
	 */
	@Query("""
			select new com.banfieldpatin.backend.familias.tutores.NombreTutor(t.familiaId, t.nombre, t.apellido, t.activo)
			from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId in :familiaIds
			order by lower(t.apellido), lower(t.nombre), t.id
			""")
	List<NombreTutor> nombresPorFamilia(@Param("escuelaId") UUID escuelaId,
			@Param("familiaIds") Collection<UUID> familiaIds);

	/** El tutor asociado a una cuenta de esa familia y escuela (a lo sumo uno: índice único); vacío si no declaró su perfil. */
	@Query("""
			select t from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId = :familiaId and t.usuarioId = :usuarioId
			""")
	Optional<Tutor> deCuenta(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId,
			@Param("usuarioId") UUID usuarioId);

	/** Tutores activos de la familia que todavía no tienen cuenta: las personas que alguien podría reclamar («soy yo»). */
	@Query("""
			select t from Tutor t
			where t.escuelaId = :escuelaId and t.familiaId = :familiaId and t.activo = true and t.usuarioId is null
			order by lower(t.apellido), lower(t.nombre), t.id
			""")
	List<Tutor> sinCuentaDeLaFamilia(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId);

	/** El alta familiar ya procesada con esa clave por esa cuenta (índice único de V22), en cualquier estado. */
	@Query("""
			select t from Tutor t
			where t.escuelaId = :escuelaId and t.declaradoPor = :declarante and t.idempotencia = :idempotencia
			""")
	Optional<Tutor> altaPorIdempotencia(@Param("escuelaId") UUID escuelaId, @Param("declarante") UUID declarante,
			@Param("idempotencia") UUID idempotencia);
}
