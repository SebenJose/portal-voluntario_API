package portal_voluntario.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Aplica o limite por IP às rotas públicas de autenticação ({@code POST /api/v1/auth/*}) antes de
 * qualquer processamento. Responde 429 com {@code Retry-After} em Problem Details.
 * <p>
 * Usa {@code request.getRemoteAddr()}. Atrás de proxy reverso, configure
 * {@code server.forward-headers-strategy=native} para que o Spring use o IP real do cliente.
 */
public class LimiteAutenticacaoFilter extends OncePerRequestFilter {
    private static final Set<String> ROTAS = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/registrar", "/api/v1/auth/refresh",
            "/api/v1/auth/recuperar-senha", "/api/v1/auth/redefinir-senha");

    private final LimitadorTentativas limitador;

    public LimiteAutenticacaoFilter(LimitadorTentativas limitador) {
        this.limitador = limitador;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !ROTAS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long espera = limitador.consumirIp(request.getRemoteAddr());
        if (espera > 0) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(espera));
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                    + "\"detail\":\"Muitas tentativas. Aguarde " + espera + " segundos e tente novamente\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
