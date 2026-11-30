package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Usuário autenticado sem permissão sobre o recurso (403). */
public class AcessoNegadoException extends ApiException {
    public AcessoNegadoException(String mensagem) {
        super(HttpStatus.FORBIDDEN, mensagem);
    }
}
