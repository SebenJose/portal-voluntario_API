package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Dependência externa (armazenamento, PDF, SMTP) indisponível (503). */
public class ServicoIndisponivelException extends ApiException {
    public ServicoIndisponivelException(String mensagem) {
        super(HttpStatus.SERVICE_UNAVAILABLE, mensagem);
    }
}
