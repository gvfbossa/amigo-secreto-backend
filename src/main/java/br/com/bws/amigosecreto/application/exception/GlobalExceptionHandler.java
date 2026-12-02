package br.com.bws.amigosecreto.application.exception;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.bind.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.time.Instant;
@RestControllerAdvice
public class GlobalExceptionHandler {
    private final long retrySeconds;
    public GlobalExceptionHandler(@org.springframework.beans.factory.annotation.Value("${app.login-window-seconds:900}") long retrySeconds) { this.retrySeconds=retrySeconds; }
    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiError> business(BusinessException e) {
        var builder=ResponseEntity.status(e.status());
        if(e.status()==HttpStatus.TOO_MANY_REQUESTS) builder.header("Retry-After",Long.toString(retrySeconds));
        return builder.body(ApiError.of(e.status().value(),e.code(),e.getMessage()));
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> validation(MethodArgumentNotValidException e) {
        var fields=e.getBindingResult().getFieldErrors().stream()
                .map(f->new ApiError.FieldError("passwordConfirmed".equals(f.getField())?"passwordConfirmation":"participationConsistent".equals(f.getField())?"participate":f.getField(),
                        "AccountPassword".equals(f.getCode()) || "ValidGiftRange".equals(f.getCode()) || "AssertTrue".equals(f.getCode())
                                ? f.getDefaultMessage() : "Valor inválido ou fora dos limites permitidos.")).distinct().toList();
        return ResponseEntity.badRequest().body(new ApiError(Instant.now(),400,"VALIDATION_ERROR","Verifique os campos informados.",fields));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ServletRequestBindingException.class})
    ResponseEntity<ApiError> invalid(Exception e) { return response(400,"INVALID_REQUEST","Requisição inválida."); }
    @ExceptionHandler({CannotAcquireLockException.class, PessimisticLockingFailureException.class})
    ResponseEntity<ApiError> busy(Exception e) { return response(409,"GROUP_BUSY","Grupo ocupado. Tente novamente."); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> conflict(Exception e) { return response(409,"CONFLICT","Operação incompatível com o estado atual."); }
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> denied(Exception e) { return response(403,"FORBIDDEN","Acesso não autorizado para este grupo."); }
    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> missing(Exception e) { return response(404,"NOT_FOUND","Recurso não encontrado."); }
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> method(Exception e) { return response(405,"METHOD_NOT_ALLOWED","Método não permitido."); }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> media(Exception e) { return response(415,"UNSUPPORTED_MEDIA_TYPE","Utilize Content-Type application/json."); }
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<ApiError> accept(Exception e) { return response(406,"NOT_ACCEPTABLE","Formato de resposta não suportado."); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) { return response(500,"INTERNAL_ERROR","Não foi possível concluir a operação."); }
    private ResponseEntity<ApiError> response(int status,String code,String message) {
        return ResponseEntity.status(status).body(ApiError.of(status,code,message));
    }
}
