package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Operação conflita com o estado atual ou com uma regra de negócio (409). */
public class RegraNegocioException extends ApiException {
    public RegraNegocioException(String mensagem) {
        super(HttpStatus.CONFLICT, mensagem);
    }
}
