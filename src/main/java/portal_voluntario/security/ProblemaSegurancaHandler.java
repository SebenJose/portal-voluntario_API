package portal_voluntario.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * Responde 401/403 gerados nos filtros do Spring Security no mesmo formato Problem Details
 * dos demais erros da API. O {@code delegate} mantém o header {@code WWW-Authenticate} do esquema
 * em uso (Bearer ou Basic).
 */
public class ProblemaSegurancaHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final AuthenticationEntryPoint delegate;

    public ProblemaSegurancaHandler(AuthenticationEntryPoint delegate) {
        this.delegate = delegate;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException, jakarta.servlet.ServletException {
        delegate.commence(request, response, exception);
        escrever(response, HttpStatus.UNAUTHORIZED, "Autenticação necessária ou sessão expirada");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException exception) throws IOException {
        escrever(response, HttpStatus.FORBIDDEN, "Você não tem permissão para acessar este recurso");
    }

    private static void escrever(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("type", "about:blank");
        corpo.put("title", status.getReasonPhrase());
        corpo.put("status", status.value());
        corpo.put("detail", detail);
        JSON.writeValue(response.getOutputStream(), corpo);
    }
}
