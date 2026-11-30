package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Dados válidos sintaticamente, mas inconsistentes para a operação (400). */
public class RequisicaoInvalidaException extends ApiException {
    public RequisicaoInvalidaException(String mensagem) {
        super(HttpStatus.BAD_REQUEST, mensagem);
    }
}
