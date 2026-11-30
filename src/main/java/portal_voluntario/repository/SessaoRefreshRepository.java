package portal_voluntario.repository;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import portal_voluntario.domain.SessaoRefresh;

public interface SessaoRefreshRepository extends JpaRepository<SessaoRefresh, String> {

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from SessaoRefresh s where s.usuario.id = :usuarioId")
    void deleteAllByUsuarioId(Long usuarioId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from SessaoRefresh s where s.usuario.id = :usuarioId and s.expiraEm < :agora")
    void deleteExpiradas(Long usuarioId, Instant agora);
}
