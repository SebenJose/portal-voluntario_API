package portal_voluntario.security;

import java.util.Collection;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.stereotype.Component;
import portal_voluntario.repository.UsuarioRepository;

/**
 * Converte o JWT validado em autenticação: perfis vêm da claim {@code roles} (como {@code ROLE_*})
 * e o nome do principal ({@code authentication.getName()}) é o e-mail atual do titular, buscado pelo
 * id do {@code sub}. Assim o e-mail não precisa circular dentro do token.
 */
@Component
public class UsuarioJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    private final UsuarioRepository usuarios;

    public UsuarioJwtAuthenticationConverter(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<GrantedAuthority> perfis = authorities.convert(jwt);
        String email = usuarios.findById(Long.valueOf(jwt.getSubject()))
                .map(usuario -> usuario.getEmail())
                .orElse(jwt.getSubject());
        return new JwtAuthenticationToken(jwt, perfis, email);
    }
}
