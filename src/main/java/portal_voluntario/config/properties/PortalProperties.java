package portal_voluntario.config.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Configurações da aplicação ({@code app.*}), validadas na inicialização. */
@Validated
@ConfigurationProperties("app")
public record PortalProperties(
        @DefaultValue("http://localhost:3000") @NotBlank String frontendUrl,
        @Valid @DefaultValue Mail mail,
        @Valid @DefaultValue Storage storage,
        @Valid @DefaultValue RateLimit rateLimit) {

    /** URL do frontend sem barra final, usada em links de e-mail e certificados. */
    public String frontendBase() {
        return frontendUrl.replaceAll("/+$", "");
    }

    /** @param from remetente dos e-mails transacionais */
    public record Mail(@DefaultValue("noreply@portal-voluntario.local") @Email String from) {
    }

    /**
     * @param directory    pasta dos comprovantes enviados
     * @param maxUserBytes cota de armazenamento por usuário
     */
    public record Storage(
            @DefaultValue(".local-data/documentos") @NotBlank String directory,
            @DefaultValue("104857600") @Positive long maxUserBytes) {
    }

    /**
     * Proteção contra força bruta.
     *
     * @param authRequestsPerMinute requisições por minuto, por IP, nas rotas públicas de {@code /api/v1/auth/**}
     * @param loginMaxFailures      falhas de login seguidas que bloqueiam temporariamente uma conta
     * @param loginLockMinutes      duração do bloqueio da conta após as falhas
     */
    public record RateLimit(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("60") @Positive int authRequestsPerMinute,
            @DefaultValue("5") @Positive int loginMaxFailures,
            @DefaultValue("15") @Positive long loginLockMinutes) {
    }
}
