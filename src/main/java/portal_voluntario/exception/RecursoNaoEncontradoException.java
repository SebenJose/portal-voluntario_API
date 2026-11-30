package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Recurso inexistente ou não visível para o usuário (404). */
public class RecursoNaoEncontradoException extends ApiException {
    public RecursoNaoEncontradoException(String mensagem) {
        super(HttpStatus.NOT_FOUND, mensagem);
    }
}
