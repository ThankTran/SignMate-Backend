package com.signmate.api;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> api(ApiException e) { var body=new java.util.LinkedHashMap<String,Object>(e.details);body.put("status",e.status.value());body.put("code",e.code);body.put("message",e.getMessage());return ResponseEntity.status(e.status).body(body); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation(MethodArgumentNotValidException e) {
        return error(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR", e.getBindingResult().getFieldErrors().stream()
            .map(f -> f.getField() + ": " + f.getDefaultMessage()).sorted().findFirst().orElse("Invalid request"));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<?> malformed(Exception e) { return error(HttpStatus.BAD_REQUEST, "Invalid request payload or parameter"); }
    @ExceptionHandler({DataIntegrityViolationException.class, org.springframework.orm.ObjectOptimisticLockingFailureException.class})
    ResponseEntity<?> conflict(Exception e) { return error(HttpStatus.CONFLICT, "Conflicting update; reload and retry"); }
    private ResponseEntity<?> error(HttpStatus status, String message) {
        return error(status,status.name(),message);
    }
    private ResponseEntity<?> error(HttpStatus status,String code,String message) {
        return ResponseEntity.status(status).body(Map.of("status",status.value(),"code",code,"message",message));
    }
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ResponseEntity<?> missing(Exception e) {return error(HttpStatus.NOT_FOUND,"NOT_FOUND","Resource not found");}
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<?> method(Exception e) {return error(HttpStatus.METHOD_NOT_ALLOWED,"METHOD_NOT_ALLOWED","HTTP method not supported");}
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e) {
        org.slf4j.LoggerFactory.getLogger(ApiErrors.class).error("Unhandled API failure",e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR,"INTERNAL_ERROR","Unexpected server error");
    }
}
