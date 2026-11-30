package portal_voluntario.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Segurança alternativa com HTTP Basic, ativada com o profile {@code basic}
 * (ex.: {@code SPRING_PROFILES_ACTIVE=dev,basic}).
 * Usa os mesmos usuários do banco ({@link UsuarioDetailsService}) e as mesmas permissões por perfil
 * e por dono do recurso do modo JWT; útil para testes manuais rápidos sem precisar obter token.
 */
@Configuration
@Profile("basic")
public class BasicSecurityConfig {

    @Bean
    SecurityFilterChain basicSecurityFilterChain(HttpSecurity http, LimitadorTentativas limitador) throws Exception {
        ProblemaSegurancaHandler problemas = new ProblemaSegurancaHandler((request, response, exception) ->
                response.setHeader("WWW-Authenticate", "Basic realm=\"portal-voluntario\""));
        return SecurityConfig.configurarBase(http, limitador, problemas)
                .httpBasic(basic -> basic.authenticationEntryPoint(problemas))
                .build();
    }
}
