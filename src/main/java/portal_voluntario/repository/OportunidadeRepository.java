package portal_voluntario.repository;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import portal_voluntario.domain.Oportunidade;

public interface OportunidadeRepository extends JpaRepository<Oportunidade, Long>, JpaSpecificationExecutor<Oportunidade> {
    List<Oportunidade> findAllByOrderByDataInicioAsc();

    @Query("select o.organizador.email from Oportunidade o where o.id = :id")
    Optional<String> findOrganizadorEmail(@Param("id") Long id);

    /** Catálogo com organizador e grupo carregados na mesma consulta (evita N+1). */
    @Override
    @EntityGraph(attributePaths = {"organizador", "grupoHoras"})
    List<Oportunidade> findAll(Specification<Oportunidade> spec, Sort sort);

    @Override
    @EntityGraph(attributePaths = {"organizador", "grupoHoras"})
    Page<Oportunidade> findAll(Specification<Oportunidade> spec, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Oportunidade o where o.id = :id")
    Optional<Oportunidade> findByIdForUpdate(@Param("id") Long id);
}
