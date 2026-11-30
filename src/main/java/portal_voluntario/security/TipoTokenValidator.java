package portal_voluntario.security;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** Garante que um refresh token não seja aceito como access token, e vice-versa. */
public class TipoTokenValidator implements OAuth2TokenValidator<Jwt> {

    private final String tipoEsperado;

    public TipoTokenValidator(String tipoEsperado) {
        this.tipoEsperado = tipoEsperado;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        String tipo = jwt.getClaimAsString(JwtService.CLAIM_TIPO);
        boolean valido = JwtService.TIPO_ACCESS.equals(tipoEsperado)
                // Tokens de acesso emitidos antes da claim existir continuam válidos até expirarem.
                ? tipo == null || JwtService.TIPO_ACCESS.equals(tipo)
                : tipoEsperado.equals(tipo);
        return valido ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Tipo de token inválido", null));
    }
}
