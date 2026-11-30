package portal_voluntario.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import portal_voluntario.repository.OportunidadeRepository;

/**
 * Regras de acesso por dono do recurso, usadas em {@code @PreAuthorize} nos services:
 * <pre>{@code @PreAuthorize("@autorizacao.gereOportunidade(#oportunidadeId, authentication)")}</pre>
 * Quando o recurso não existe a regra libera, para que o service responda 404 (e não 403).
 */
@Component("autorizacao")
public class Autorizacao {
    private final OportunidadeRepository oportunidades;

    public Autorizacao(OportunidadeRepository oportunidades) {
        this.oportunidades = oportunidades;
    }

    /** ADMINISTRADOR gere qualquer atividade; ORGANIZADOR apenas as que publicou. */
    public boolean gereOportunidade(Long oportunidadeId, Authentication authentication) {
        if (authentication == null || oportunidadeId == null) {
            return false;
        }
        if (temPerfil(authentication, "ADMINISTRADOR")) {
            return true;
        }
        if (!temPerfil(authentication, "ORGANIZADOR")) {
            return false;
        }
        return oportunidades.findOrganizadorEmail(oportunidadeId)
                .map(email -> email.equalsIgnoreCase(authentication.getName()))
                .orElse(true);
    }

    private static boolean temPerfil(Authentication authentication, String perfil) {
        return authentication.getAuthorities().stream()
                .anyMatch(autoridade -> ("ROLE_" + perfil).equals(autoridade.getAuthority()));
    }
}
