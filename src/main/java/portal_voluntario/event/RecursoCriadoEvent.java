package portal_voluntario.event;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Publicado pelos controllers após criar um recurso (HTTP 201).
 * O {@link RecursoCriadoListener} usa o evento para preencher o header {@code Location}.
 */
public record RecursoCriadoEvent(HttpServletResponse response, Object id) {
}
