package portal_voluntario.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** Refresh token ativo, identificado pelo {@code jti} do JWT. Apenas o id é guardado, nunca o token. */
@Entity
@Table(name = "sessoes_refresh")
public class SessaoRefresh {
    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "criada_em", nullable = false)
    private Instant criadaEm;

    @Column(name = "expira_em", nullable = false)
    private Instant expiraEm;

    protected SessaoRefresh() {
    }

    public SessaoRefresh(String id, Usuario usuario, Instant expiraEm) {
        this.id = id;
        this.usuario = usuario;
        this.criadaEm = Instant.now();
        this.expiraEm = expiraEm;
    }

    public String getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public Instant getExpiraEm() { return expiraEm; }
}
