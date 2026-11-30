package portal_voluntario.security;

import java.util.List;
import java.util.Optional;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;

/**
 * Confere, a cada requisição, se o titular do token ainda existe, está ativo, mantém o mesmo perfil e
 * a mesma versão de credencial. Logout, troca de senha e desativação incrementam a versão e invalidam
 * na hora todos os tokens emitidos antes.
 */
@Component
public class EstadoContaValidator implements OAuth2TokenValidator<Jwt> {
    private static final OAuth2Error INVALIDO =
            new OAuth2Error("invalid_token", "Sessão expirada ou conta indisponível", null);

    private final UsuarioRepository usuarios;

    public EstadoContaValidator(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Object versao = jwt.getClaim("versao");
        List<String> roles = jwt.getClaimAsStringList("roles");
        boolean valido = versao instanceof Number numero && roles != null
                && titular(jwt)
                        .filter(usuario -> usuario.isAtivo()
                                && usuario.getVersaoCredencial() == numero.longValue()
                                && roles.equals(List.of(usuario.getRole().name())))
                        .isPresent();
        return valido ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(INVALIDO);
    }

    private Optional<Usuario> titular(Jwt jwt) {
        try {
            return jwt.getSubject() == null ? Optional.empty() : usuarios.findById(Long.valueOf(jwt.getSubject()));
        } catch (NumberFormatException exception) {
            // Tokens antigos usavam o e-mail como sub: exigem novo login.
            return Optional.empty();
        }
    }
}
