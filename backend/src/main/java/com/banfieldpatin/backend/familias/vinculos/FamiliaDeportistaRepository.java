package com.banfieldpatin.backend.familias.vinculos;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.banfieldpatin.backend.familias.portal.dto.ResponsableDeFamilia;
import com.banfieldpatin.backend.familias.portal.dto.DatosBaseDeFicha;
import com.banfieldpatin.backend.familias.portal.dto.DatosListadoDeFamilia;
import com.banfieldpatin.backend.familias.portal.dto.DeportistaDeFamiliaDetalle;
import com.banfieldpatin.backend.familias.portal.dto.TemporadaDeFamilia;
import com.banfieldpatin.backend.familias.vinculos.dto.VinculoRespuesta;

/**
 * Toda consulta lleva el predicado de escuela y los joins con Familia/Deportista comparan id Y escuela: un id de otra
 * escuela es indistinguible de uno inexistente. Los literales de estado usan el nombre completo del enum (Hibernate 7.4
 * lo acepta; lo fija MapeoVinculosDbTest).
 */
public interface FamiliaDeportistaRepository extends JpaRepository<FamiliaDeportista, UUID> {

	String PROYECCION = """
			select new com.banfieldpatin.backend.familias.vinculos.dto.VinculoRespuesta(
			    fd.id, f.id, f.nombreReferencia, d.id, d.nombre, d.apellido, d.activo, fd.estado, fd.esPrincipal,
			    fd.autorizadoEn, d.versionVinculos)
			from FamiliaDeportista fd
			join Familia f on f.id = fd.familiaId and f.escuelaId = fd.escuelaId
			join Deportista d on d.id = fd.deportistaId and d.escuelaId = fd.escuelaId
			""";

	/** Vinculos (cualquier estado) de la familia con esos deportistas: UNA consulta para todo el lote. */
	@Query("""
			select fd from FamiliaDeportista fd
			where fd.escuelaId = :escuelaId and fd.familiaId = :familiaId and fd.deportistaId in :deportistaIds
			""")
	List<FamiliaDeportista> deFamiliaYDeportistas(@Param("escuelaId") UUID escuelaId,
			@Param("familiaId") UUID familiaId, @Param("deportistaIds") Collection<UUID> deportistaIds);

	@Query("""
			select fd from FamiliaDeportista fd
			where fd.escuelaId = :escuelaId and fd.familiaId = :familiaId and fd.deportistaId = :deportistaId
			""")
	Optional<FamiliaDeportista> buscarVinculo(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId,
			@Param("deportistaId") UUID deportistaId);

	/** El vinculo ACTIVO principal del deportista (a lo sumo uno: uq_fd_principal_activo). */
	@Query("""
			select fd from FamiliaDeportista fd
			where fd.escuelaId = :escuelaId and fd.deportistaId = :deportistaId
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			  and fd.esPrincipal = true
			""")
	Optional<FamiliaDeportista> principalActivo(@Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId);

	/** Ids de los deportistas (de la lista) que ya tienen un vinculo ACTIVO principal: UNA consulta para todo el lote. */
	@Query("""
			select fd.deportistaId from FamiliaDeportista fd
			where fd.escuelaId = :escuelaId and fd.deportistaId in :deportistaIds
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			  and fd.esPrincipal = true
			""")
	List<UUID> principalesActivos(@Param("escuelaId") UUID escuelaId,
			@Param("deportistaIds") Collection<UUID> deportistaIds);

	/**
	 * Cantidad de deportistas ACTIVOS vinculados (vinculo ACTIVO) por familia en UNA consulta agrupada: los vinculos no
	 * ACTIVOS y los deportistas inactivos no cuentan (las familias sin ninguno no aparecen).
	 */
	@Query("""
			select new com.banfieldpatin.backend.familias.vinculos.ConteoVinculos(fd.familiaId, count(fd))
			from FamiliaDeportista fd
			join Deportista d on d.id = fd.deportistaId and d.escuelaId = fd.escuelaId
			where fd.escuelaId = :escuelaId and fd.familiaId in :familiaIds
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			  and d.activo = true
			group by fd.familiaId
			""")
	List<ConteoVinculos> contarActivosPorFamilia(@Param("escuelaId") UUID escuelaId,
			@Param("familiaIds") Collection<UUID> familiaIds);

	/** Los mismos deportistas que cuenta {@link #contarActivosPorFamilia}, por nombre y en UNA consulta. */
	@Query("""
			select new com.banfieldpatin.backend.familias.vinculos.NombreDeportista(fd.familiaId, d.nombre, d.apellido)
			from FamiliaDeportista fd
			join Deportista d on d.id = fd.deportistaId and d.escuelaId = fd.escuelaId
			where fd.escuelaId = :escuelaId and fd.familiaId in :familiaIds
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			  and d.activo = true
			order by lower(d.apellido), lower(d.nombre), d.id
			""")
	List<NombreDeportista> nombresActivosPorFamilia(@Param("escuelaId") UUID escuelaId,
			@Param("familiaIds") Collection<UUID> familiaIds);

	/** Todos los vinculos de la familia (cualquier estado), por apellido, nombre e id del deportista. */
	@Query(PROYECCION + """
			where fd.escuelaId = :escuelaId and fd.familiaId = :familiaId
			order by lower(d.apellido), lower(d.nombre), d.id
			""")
	List<VinculoRespuesta> deFamilia(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId);

	/** Todos los vinculos del deportista (cualquier estado), por nombre de familia e id. */
	@Query(PROYECCION + """
			where fd.escuelaId = :escuelaId and fd.deportistaId = :deportistaId
			order by lower(f.nombreReferencia), f.id
			""")
	List<VinculoRespuesta> deDeportista(@Param("escuelaId") UUID escuelaId, @Param("deportistaId") UUID deportistaId);

	@Query(PROYECCION + """
			where fd.escuelaId = :escuelaId and fd.familiaId = :familiaId and fd.deportistaId = :deportistaId
			""")
	Optional<VinculoRespuesta> respuesta(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId,
			@Param("deportistaId") UUID deportistaId);

	/**
	 * Revocacion condicional: solo cambia un vinculo que SIGUE ACTIVO (devuelve las filas cambiadas: 1 o 0) y le quita el
	 * caracter principal. Vuelca antes los cambios pendientes y limpia el contexto de persistencia despues (la
	 * actualizacion masiva no pasa por las entidades gestionadas).
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update FamiliaDeportista fd
			set fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.REVOCADO, fd.esPrincipal = false
			where fd.escuelaId = :escuelaId and fd.familiaId = :familiaId and fd.deportistaId = :deportistaId
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			""")
	int revocarSiActivo(@Param("escuelaId") UUID escuelaId, @Param("familiaId") UUID familiaId,
			@Param("deportistaId") UUID deportistaId);

	// ---------- revision agregada de los vinculos por deportista (V11) ----------

	/**
	 * Revision de los vinculos de esos deportistas de la escuela, con una proyeccion ESCALAR: siempre es una sentencia
	 * contra la base y nunca devuelve el valor de una entidad {@code Deportista} ya cargada en el contexto de persistencia.
	 * Las escrituras la llaman despues de {@code DeportistaRepository#bloquearParaVincular}: con la fila bloqueada
	 * {@code FOR UPDATE} por esta transaccion, el valor leido es el vigente y nadie puede cambiarlo hasta el commit.
	 */
	@Query("""
			select new com.banfieldpatin.backend.familias.vinculos.RevisionVinculos(d.id, d.versionVinculos)
			from Deportista d
			where d.escuelaId = :escuelaId and d.id in :deportistaIds
			""")
	List<RevisionVinculos> revisionesVinculos(@Param("escuelaId") UUID escuelaId,
			@Param("deportistaIds") Collection<UUID> deportistaIds);

	/**
	 * Avanza en uno la revision de los vinculos de esos deportistas de la escuela (los que tuvieron un cambio efectivo).
	 * Actualizacion masiva: no pasa por {@code @Version}, de modo que la revision de datos permanentes ({@code version}) no
	 * se mueve. Devuelve las filas cambiadas. No limpia el contexto: la entidad {@code Deportista} no se usa para leer la
	 * revision (ver {@link #revisionesVinculos}).
	 */
	@Modifying(flushAutomatically = true)
	@Query("""
			update Deportista d set d.versionVinculos = d.versionVinculos + 1
			where d.escuelaId = :escuelaId and d.id in :deportistaIds
			""")
	int incrementarRevisionVinculos(@Param("escuelaId") UUID escuelaId,
			@Param("deportistaIds") Collection<UUID> deportistaIds);

	// ---------- portal de FAMILIA (solo lectura) ----------

	/**
	 * Primer tramo del alcance de la FAMILIA: FROM y JOIN de vinculo, familia y deportista por id Y escuela. Una consulta del
	 * portal puede agregar mas JOIN entre este tramo y {@link #ALCANCE_FAMILIA_FILTRO}.
	 */
	String ALCANCE_FAMILIA_JOINS = """
			 from FamiliaDeportista fd
			join Familia f on f.id = fd.familiaId and f.escuelaId = fd.escuelaId
			join Deportista d on d.id = fd.deportistaId and d.escuelaId = fd.escuelaId
			""";

	/**
	 * Segundo tramo: los predicados de seguridad (vinculo ACTIVO y familia activa, de esta familia y esta escuela). NO hay
	 * predicado sobre {@code d.activo}: un deportista inactivo con vinculo ACTIVO sigue visible, y NO hay predicado sobre
	 * usuarios (lo cubre la revalidacion central de la sesion).
	 */
	String ALCANCE_FAMILIA_FILTRO = """
			where fd.familiaId = :familiaId and fd.escuelaId = :escuelaId
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			  and f.activa = true
			""";

	/**
	 * Alcance de la FAMILIA (los dos tramos juntos): UNA sentencia que une vinculo, familia y deportista por id Y escuela y exige vinculo ACTIVO y
	 * familia activa. NO hay predicado sobre {@code d.activo}: un deportista inactivo con vinculo ACTIVO sigue visible (la
	 * inactividad deportiva no es una revocacion de acceso) y NO hay predicado sobre usuarios (lo cubre la revalidacion
	 * central de la sesion). La autorizacion es el propio WHERE: nunca se carga un deportista para comparar despues, asi que
	 * un id de otra familia, de otra escuela o inexistente produce exactamente el mismo resultado vacio.
	 */
	String ALCANCE_FAMILIA = ALCANCE_FAMILIA_JOINS + ALCANCE_FAMILIA_FILTRO;

	@Query(value = """
			select new com.banfieldpatin.backend.familias.portal.dto.DatosListadoDeFamilia(
			    d.id, d.nombre, d.apellido, d.fechaNacimiento, d.activo)
			""" + ALCANCE_FAMILIA + """
			order by lower(d.apellido), lower(d.nombre), d.id
			""", countQuery = "select count(fd)" + ALCANCE_FAMILIA)
	Page<DatosListadoDeFamilia> deportistasDelPortal(@Param("familiaId") UUID familiaId,
			@Param("escuelaId") UUID escuelaId, Pageable pageable);

	@Query("""
			select new com.banfieldpatin.backend.familias.portal.dto.DeportistaDeFamiliaDetalle(
			    d.id, d.nombre, d.apellido, d.dni, d.cuil, d.fechaNacimiento, d.nacionalidad, d.domicilio,
			    d.otrosDatosDomicilio, d.localidad, d.partido, d.codigoPostal, d.telefonoContacto, d.emailFederativo,
			    d.activo)
			""" + ALCANCE_FAMILIA + """
			  and d.id = :deportistaId
			""")
	Optional<DeportistaDeFamiliaDetalle> deportistaDelPortal(@Param("familiaId") UUID familiaId,
			@Param("escuelaId") UUID escuelaId, @Param("deportistaId") UUID deportistaId);

	// ---------- responsables vigentes para la FAMILIA (solo lectura) ----------

	/** Proyeccion de la lectura familiar de responsables: cuatro campos y nada mas (sin DNI, contactos, versiones ni ids de vigencia). */
	String ALCANCE_FAMILIA_SELECT_RESPONSABLES = """
			select new com.banfieldpatin.backend.familias.portal.dto.ResponsableDeFamilia(t.id, t.nombre, t.apellido, v.tipo)
			""";

	/** El deportista es propio (alcance completo de la familia). Decide el 404 uniforme sin cargar ningún dato personal. */
	@Query("select count(fd) > 0" + ALCANCE_FAMILIA + """
			  and d.id = :deportistaId
			""")
	boolean deportistaEsDelPortal(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId);

	/** Whether any OTHER family holds an ACTIVO link on the athlete: such an athlete is not directly editable (U21-BIS C5-1). */
	@Query("""
			select count(fd) > 0 from FamiliaDeportista fd
			where fd.escuelaId = :escuelaId and fd.deportistaId = :deportistaId and fd.familiaId <> :familiaId
			  and fd.estado = com.banfieldpatin.backend.familias.vinculos.EstadoVinculo.ACTIVO
			""")
	boolean otraFamiliaConVinculoActivo(@Param("escuelaId") UUID escuelaId, @Param("deportistaId") UUID deportistaId,
			@Param("familiaId") UUID familiaId);

	/**
	 * Responsables VIGENTES del deportista que son tutores de ESTA familia: compone los mismos fragmentos de alcance y agrega
	 * la vigencia abierta y el tutor, siempre de la misma familia y escuela. Nada de otras familias llega a la memoria del
	 * servidor, ni se filtra después: el filtro es el WHERE. Sin historial, sin vigencias cerradas, sin DNI ni contactos.
	 */
	@Query(ALCANCE_FAMILIA_SELECT_RESPONSABLES + ALCANCE_FAMILIA_JOINS + """
			join TutorDeportista v on v.escuelaId = fd.escuelaId and v.familiaId = fd.familiaId
			  and v.deportistaId = fd.deportistaId and v.cerradoEn is null
			join Tutor t on t.id = v.tutorId and t.escuelaId = v.escuelaId and t.familiaId = v.familiaId
			""" + ALCANCE_FAMILIA_FILTRO + """
			  and d.id = :deportistaId
			order by lower(t.apellido), lower(t.nombre), t.id
			""")
	List<ResponsableDeFamilia> responsablesDelPortal(@Param("familiaId") UUID familiaId,
			@Param("escuelaId") UUID escuelaId, @Param("deportistaId") UUID deportistaId);

	// ---------- datos deportivos anuales para la FAMILIA (solo lectura) ----------

	/**
	 * Une la fila deportiva y su temporada al alcance de la familia y aplica la VISIBILIDAD: solo las temporadas cuyo anio es
	 * menor o igual al de la temporada ACTIVA de la escuela; sin temporada activa no hay ninguna (falla cerrado). Como
	 * {@code uq_temporada_activa_por_escuela} garantiza a lo sumo una activa por escuela, el join con {@code ta} no
	 * multiplica filas. Todo es el WHERE de UNA sentencia: nada se carga para comparar despues.
	 */
	String TEMPORADAS_VISIBLES_JOINS = """
			join DeportistaTemporada dt on dt.deportistaId = d.id and dt.escuelaId = fd.escuelaId
			join Temporada t on t.id = dt.temporadaId and t.escuelaId = fd.escuelaId
			join Temporada ta on ta.escuelaId = fd.escuelaId and ta.activa = true and ta.anio >= t.anio
			""";

	String TEMPORADA_DE_FAMILIA = """
			select new com.banfieldpatin.backend.familias.portal.dto.TemporadaDeFamilia(
			    t.id, t.anio, t.activa, dt.categoria, dt.rama, dt.divisional, dt.numeroCorredor, dt.estadoDeportivo)
			""";

	/** Historial de un deportista propio, del anio mas nuevo visible al mas viejo; vacio tambien si el deportista no es propio. */
	@Query(TEMPORADA_DE_FAMILIA + ALCANCE_FAMILIA_JOINS + TEMPORADAS_VISIBLES_JOINS + ALCANCE_FAMILIA_FILTRO + """
			  and d.id = :deportistaId
			order by t.anio desc
			""")
	List<TemporadaDeFamilia> temporadasDelPortal(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId);

	@Query(TEMPORADA_DE_FAMILIA + ALCANCE_FAMILIA_JOINS + TEMPORADAS_VISIBLES_JOINS + ALCANCE_FAMILIA_FILTRO + """
			  and d.id = :deportistaId and t.id = :temporadaId
			""")
	Optional<TemporadaDeFamilia> temporadaDelPortal(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId, @Param("temporadaId") UUID temporadaId);

	/** Solo existencia: distingue un historial vacio de un deportista propio de uno que no lo es (ver el servicio). */
	@Query("select d.id " + ALCANCE_FAMILIA + """
			  and d.id = :deportistaId
			""")
	Optional<UUID> deportistaEnAlcance(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId);

	// ---------- ficha minima para la FAMILIA (solo lectura) ----------

	/**
	 * Datos generales de la ficha de un deportista propio (alcance de la familia, UNA sentencia). Devuelve una proyeccion
	 * INTERNA con la fecha de nacimiento, solo para calcular la edad en el servicio: nunca se serializa. Un id ajeno,
	 * de otra escuela, con vinculo no activo o inexistente produce el mismo resultado vacio.
	 */
	@Query("""
			select new com.banfieldpatin.backend.familias.portal.dto.DatosBaseDeFicha(
			    d.nombre, d.apellido, d.fechaNacimiento, d.activo)
			""" + ALCANCE_FAMILIA + """
			  and d.id = :deportistaId
			""")
	Optional<DatosBaseDeFicha> fichaBaseDelPortal(@Param("familiaId") UUID familiaId, @Param("escuelaId") UUID escuelaId,
			@Param("deportistaId") UUID deportistaId);

	/**
	 * La temporada VIGENTE (la activa de la escuela) de un deportista propio: compone los MISMOS fragmentos de alcance y de
	 * visibilidad que el historial, sin reescribirlos, y agrega {@code t.activa = true}. A lo sumo una fila
	 * ({@code uq_temporada_activa_por_escuela} y {@code uq_deportista_temporada}); vacio si no hay temporada activa o el
	 * deportista no tiene fila en ella. Repite el alcance completo de la familia: no confia en la consulta anterior.
	 */
	@Query(TEMPORADA_DE_FAMILIA + ALCANCE_FAMILIA_JOINS + TEMPORADAS_VISIBLES_JOINS + ALCANCE_FAMILIA_FILTRO + """
			  and d.id = :deportistaId and t.activa = true
			""")
	Optional<TemporadaDeFamilia> temporadaVigenteDelPortal(@Param("familiaId") UUID familiaId,
			@Param("escuelaId") UUID escuelaId, @Param("deportistaId") UUID deportistaId);
}
