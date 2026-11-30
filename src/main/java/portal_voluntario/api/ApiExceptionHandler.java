package portal_voluntario.api;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import portal_voluntario.exception.ApiException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Converte todas as exceções da API em Problem Details (RFC 9457).
 * <p>
 * Herda de {@link ResponseEntityExceptionHandler}, que já cobre as exceções do Spring MVC
 * (método não suportado, 415, parâmetro ausente, tipo inválido, rota inexistente...), garantindo
 * o mesmo formato em todos os erros. Os campos são:
 * <ul>
 *   <li>{@code detail}: mensagem para a pessoa usuária;</li>
 *   <li>{@code erros}: problemas por campo, quando houver, para a pessoa desenvolvedora.</li>
 * </ul>
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record ErroCampo(String campo, String mensagem) {
    }

    /** Exceções de negócio lançadas pelos services. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> negocio(ApiException exception) {
        return problema(exception.getStatus(), exception.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handle(ResponseStatusException exception) {
        String detail = exception.getReason() == null ? "Não foi possível concluir a operação" : exception.getReason();
        return problema(exception.getStatusCode(), detail);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> authentication() {
        return problema(HttpStatus.UNAUTHORIZED, "Credenciais inválidas ou conta indisponível");
    }

    /** Negado pela segurança de método ({@code @PreAuthorize}). */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> acessoNegado() {
        return problema(HttpStatus.FORBIDDEN, "Você não tem permissão para acessar este recurso");
    }

    /** Violação de restrição única/FK que escapou das validações (ex.: cadastros simultâneos). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> integridade(DataIntegrityViolationException exception) {
        LOG.info("Violação de integridade convertida em 409: {}", exception.getMostSpecificCause().getClass().getSimpleName());
        return problema(HttpStatus.CONFLICT, "O registro conflita com dados já existentes. Atualize e tente novamente");
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "Envie um arquivo de até 5 MB"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ErroCampo> erros = exception.getBindingResult().getFieldErrors().stream()
                .map(erro -> new ErroCampo(erro.getField(), mensagem(erro)))
                .toList();
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Confira os campos informados");
        problema.setProperty("erros", erros);
        return ResponseEntity.badRequest().headers(headers).body(problema);
    }

    /** JSON malformado, tipo incompatível ou atributo inexistente no recurso. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problema;
        if (exception.getMostSpecificCause() instanceof UnrecognizedPropertyException desconhecido) {
            problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Atributo desconhecido: " + desconhecido.getPropertyName());
            problema.setProperty("erros", List.of(
                    new ErroCampo(desconhecido.getPropertyName(), "atributo não existe neste recurso")));
        } else {
            problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Corpo da requisição inválido ou mal formatado");
        }
        return ResponseEntity.badRequest().headers(headers).body(problema);
    }

    /** Parâmetro de rota/consulta com tipo errado: {@code /oportunidades/abc}, enum inexistente etc. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String nome = exception.getPropertyName() == null ? "parâmetro" : exception.getPropertyName();
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Valor inválido para " + nome);
        problema.setProperty("erros", List.of(new ErroCampo(nome, "valor em formato inválido")));
        return ResponseEntity.badRequest().headers(headers).body(problema);
    }

    /** Demais exceções do MVC (405, 406, 415, 404 de rota...) mantêm o status e ganham detalhe em português. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, @Nullable Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problema = body instanceof ProblemDetail existente ? existente : ProblemDetail.forStatus(status);
        problema.setDetail(switch (status.value()) {
            case 404 -> "Recurso não encontrado";
            case 405 -> "Método HTTP não suportado nesta rota";
            case 406 -> "Formato de resposta não suportado";
            case 415 -> "Tipo de conteúdo não suportado; envie application/json";
            default -> problema.getDetail() == null ? "Requisição inválida" : problema.getDetail();
        });
        return super.handleExceptionInternal(exception, problema, headers, status, request);
    }

    private static ResponseEntity<ProblemDetail> problema(HttpStatusCode status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }

    private static String mensagem(FieldError erro) {
        return erro.getDefaultMessage() == null ? "valor inválido" : erro.getDefaultMessage();
    }
}
