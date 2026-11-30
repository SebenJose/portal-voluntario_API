package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Limite de tentativas atingido (429). */
public class MuitasTentativasException extends ApiException {
    public MuitasTentativasException(String mensagem) {
        super(HttpStatus.TOO_MANY_REQUESTS, mensagem);
    }
}
