package portal_voluntario.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dados do primeiro administrador ({@code app.bootstrap-admin.*}); usados só quando {@code enabled=true}. */
@ConfigurationProperties("app.bootstrap-admin")
public record BootstrapAdminProperties(boolean enabled, String nome, String email, String senha) {
}
