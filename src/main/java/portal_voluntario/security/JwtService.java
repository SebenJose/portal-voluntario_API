package portal_voluntario.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import portal_voluntario.config.properties.JwtProperties;
import portal_voluntario.domain.Usuario;

/**
 * Emite os dois tipos de token da API.
 * <ul>
 *   <li><b>access</b>: JWT curto enviado no header {@code Authorization: Bearer}.</li>
 *   <li><b>refresh</b>: JWT longo guardado em cookie HttpOnly, aceito apenas em {@code /api/v1/auth/refresh}.</li>
 * </ul>
 * O {@code sub} é o id do usuário (o e-mail não vai no token, cujo payload é apenas Base64).
 * A claim {@code tipo} impede que um token seja usado no lugar do outro e o {@code jti} identifica
 * cada refresh token para a rotação.
 */
@Service
public class JwtService {

    public static final String CLAIM_TIPO = "tipo";
    public static final String TIPO_ACCESS = "access";
    public static final String TIPO_REFRESH = "refresh";

    private final JwtEncoder jwtEncoder;
    private final NimbusJwtDecoder refreshDecoder;
    private final JwtProperties properties;

    public JwtService(JwtEncoder jwtEncoder, SecretKey jwtSecretKey, EstadoContaValidator estadoContaValidator,
            JwtProperties properties) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.refreshDecoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
        this.refreshDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new TipoTokenValidator(TIPO_REFRESH),
                estadoContaValidator));
    }

    public IssuedToken issue(Usuario usuario) {
        return emitir(usuario, TIPO_ACCESS, Duration.ofMinutes(properties.expirationMinutes()));
    }

    public IssuedToken issueRefresh(Usuario usuario) {
        return emitir(usuario, TIPO_REFRESH, Duration.ofDays(properties.refreshExpirationDays()));
    }

    /**
     * Valida assinatura, emissor, validade, tipo e estado atual da conta.
     * Não consulta a tabela de sessões: isso é feito por quem chama (rotação).
     */
    public Optional<RefreshValido> validarRefresh(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Jwt jwt = refreshDecoder.decode(token);
            return Optional.of(new RefreshValido(Long.valueOf(jwt.getSubject()), jwt.getId()));
        } catch (JwtException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private IssuedToken emitir(Usuario usuario, String tipo, Duration validade) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(validade);
        String id = UUID.randomUUID().toString();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .id(id)
                .issuer(properties.issuer())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(usuario.getId().toString())
                .claim("roles", List.of(usuario.getRole().name()))
                .claim("versao", usuario.getVersaoCredencial())
                .claim(CLAIM_TIPO, tipo)
                .build();

        String token = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new IssuedToken(id, token, expiresAt);
    }

    public record IssuedToken(String id, String value, Instant expiresAt) {
    }

    /** Refresh token com assinatura e conta válidas: titular e identificador da sessão. */
    public record RefreshValido(Long usuarioId, String sessaoId) {
    }
}
