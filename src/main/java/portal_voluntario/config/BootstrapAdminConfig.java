package portal_voluntario.config;

import portal_voluntario.config.properties.BootstrapAdminProperties;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import portal_voluntario.service.BootstrapAdminService;

@Configuration
@ConditionalOnProperty(name = "app.bootstrap-admin.enabled", havingValue = "true")
public class BootstrapAdminConfig {
    @Bean
    CommandLineRunner bootstrapAdmin(BootstrapAdminService service, BootstrapAdminProperties admin) {
        return args -> service.inicializar(admin.nome(), admin.email(), admin.senha());
    }
}
