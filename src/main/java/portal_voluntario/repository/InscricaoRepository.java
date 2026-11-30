package portal_voluntario.repository;

import portal_voluntario.repository.projection.TotalPorOportunidade;

import org.springframework.data.repository.query.Param;

import java.util.Collection;

import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import portal_voluntario.domain.Inscricao;
import portal_voluntario.domain.StatusParticipacao;
import portal_voluntario.domain.StatusEnvioEmail;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface InscricaoRepository extends JpaRepository<Inscricao, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inscricao i where i.id = :id")
    Optional<Inscricao> findByIdForUpdate(Long id);

    List<Inscricao> findAllByStatusAvisoCancelamentoOrderByIdAsc(StatusEnvioEmail status, Pageable page);
    long countByOportunidadeIdAndStatusAvisoCancelamento(Long oportunidadeId, StatusEnvioEmail status);
    Optional<Inscricao> findByIdAndOportunidadeId(Long id, Long oportunidadeId);

    Optional<Inscricao> findByUsuarioIdAndOportunidadeId(Long usuarioId, Long oportunidadeId);

    boolean existsByUsuarioIdAndOportunidadeId(Long usuarioId, Long oportunidadeId);

    long countByOportunidadeId(Long oportunidadeId);

    @Query("""
            select i.oportunidade.id as oportunidadeId, count(i) as total from Inscricao i
            where i.oportunidade.id in :ids group by i.oportunidade.id
            """)
    List<TotalPorOportunidade> contarPorOportunidades(@Param("ids") Collection<Long> ids);

    @EntityGraph(attributePaths = {"usuario", "oportunidade"})
    List<Inscricao> findAllByUsuarioEmailIgnoreCaseOrderByDataInscricaoDesc(String email);

    @EntityGraph(attributePaths = {"usuario", "oportunidade"})
    List<Inscricao> findAllByOportunidadeIdOrderByDataInscricaoAsc(Long oportunidadeId);
    @EntityGraph(attributePaths = {"usuario", "oportunidade"})
    List<Inscricao> findAllByOportunidadeIdAndStatusParticipacaoOrderByDataInscricaoAsc(
            Long oportunidadeId, StatusParticipacao statusParticipacao);

}
