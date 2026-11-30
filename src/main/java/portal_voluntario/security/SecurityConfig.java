package portal_voluntario.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import portal_voluntario.config.properties.JwtProperties;
import portal_voluntario.config.properties.PortalProperties;

/**
 * Segurança da API: OAuth2 Resource Server com JWT (padrão) ou HTTP Basic (profile {@code basic}).
 * <ul>
 *   <li>Regras por <b>perfil e rota</b> ficam aqui ({@link #configurarBase}).</li>
 *   <li>Regras por <b>dono do recurso</b> (ex.: organizador só gerencia as próprias atividades) ficam nos
 *   services com {@code @PreAuthorize} e o bean {@link Autorizacao} ({@code @EnableMethodSecurity}).</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecretKey jwtSecretKey(JwtProperties properties) {
        byte[] keyBytes = properties.secret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET deve conter pelo menos 32 bytes");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey, EstadoContaValidator estadoContaValidator, JwtProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new TipoTokenValidator(JwtService.TIPO_ACCESS),
                estadoContaValidator));
        return decoder;
    }

    /**
     * Profile padrão: OAuth2 Resource Server com JWT (access token no header, refresh token em cookie).
     * Para usar HTTP Basic, ative o profile {@code basic} (veja {@link BasicSecurityConfig}).
     */
    @Bean
    @Profile("!basic")
    SecurityFilterChain securityFilterChain(HttpSecurity http, UsuarioJwtAuthenticationConverter converter,
            LimitadorTentativas limitador) throws Exception {
        ProblemaSegurancaHandler problemas = new ProblemaSegurancaHandler(new BearerTokenAuthenticationEntryPoint());
        return configurarBase(http, limitador, problemas)
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationEntryPoint(problemas)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    /**
     * Configuração comum aos dois tipos de segurança: CORS, sessão stateless, limite de tentativas,
     * erros 401/403 em Problem Details e permissões por perfil.
     */
    static HttpSecurity configurarBase(HttpSecurity http, LimitadorTentativas limitador,
            ProblemaSegurancaHandler problemas) throws Exception {
        return http
                .cors(cors -> { })
                // API stateless com token no header; o cookie do refresh é SameSite=Strict e restrito a /api/v1/auth.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new LimiteAutenticacaoFilter(limitador), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(erros -> erros.authenticationEntryPoint(problemas).accessDeniedHandler(problemas))
                .authorizeHttpRequests(authorize -> authorize
                        // A requisição original já foi autorizada; sem isto, erros 400 viram 401 para anônimos.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/certificados/verificar/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/certificados/meus").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/documentos").hasRole("ESTUDANTE")
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/v1/dashboard/**").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/submissoes-externas/**").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/submissoes-externas/**").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inscricoes/minhas").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/oportunidades/*/inscricoes").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/oportunidades/*/inscricoes").hasRole("ESTUDANTE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/oportunidades/*/inscricoes")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/oportunidades/*/inscricoes/exportacao")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/oportunidades/*/certificados")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/oportunidades/*/presencas")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/oportunidades/*/cancelamento/avisos")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/oportunidades/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/grupos-regulamento/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/oportunidades/**")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/oportunidades/**")
                            .hasAnyRole("ORGANIZADOR", "ADMINISTRADOR")
                        .anyRequest().authenticated());
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(PortalProperties properties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(properties.frontendBase()));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setExposedHeaders(List.of("Location", "Retry-After"));
        // Necessário para o navegador enviar o cookie HttpOnly do refresh token em /api/v1/auth/refresh.
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }
}
