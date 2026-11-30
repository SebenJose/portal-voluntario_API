package portal_voluntario.exception;

import org.springframework.http.HttpStatus;

/** Credenciais ou sessão inválidas (401). */
public class NaoAutenticadoException extends ApiException {
    public NaoAutenticadoException(String mensagem) {
        super(HttpStatus.UNAUTHORIZED, mensagem);
    }
}
