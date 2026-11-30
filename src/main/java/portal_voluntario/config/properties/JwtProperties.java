package portal_voluntario.config.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuração dos tokens ({@code security.jwt.*}). Validada na inicialização: a API não sobe
 * sem segredo ou com validades inválidas.
 *
 * @param issuer                emissor gravado e conferido em todo token
 * @param secret                chave HMAC-SHA256 (mínimo de 32 bytes, conferido em {@code SecurityConfig})
 * @param expirationMinutes     validade do access token
 * @param refreshExpirationDays validade do refresh token
 * @param refreshCookieSecure   envia o cookie do refresh token só por HTTPS
 */
@Validated
@ConfigurationProperties("security.jwt")
public record JwtProperties(
        @NotBlank String issuer,
        @NotBlank String secret,
        @Positive long expirationMinutes,
        @DefaultValue("7") @Positive long refreshExpirationDays,
        @DefaultValue("true") boolean refreshCookieSecure) {
}
