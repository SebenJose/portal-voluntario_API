package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/**
 * Base das exceções de negócio. Os services lançam subclasses semânticas
 * (sem conhecer HTTP); o {@code ApiExceptionHandler} converte o status em Problem Details.
 */
public abstract class ApiException extends RuntimeException {
    private final HttpStatus status;

    protected ApiException(HttpStatus status, String mensagem) {
        super(mensagem);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
