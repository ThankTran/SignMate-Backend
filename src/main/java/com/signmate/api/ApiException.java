package com.signmate.api;
import org.springframework.http.HttpStatus;
public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public ApiException(HttpStatus status, String message) { this(status,status.name(),message); }
    public ApiException(HttpStatus status, String code, String message) { super(message); this.status=status; this.code=code; }
    public static ApiException missing(String name) { return new ApiException(HttpStatus.NOT_FOUND, name + " not found"); }
    public static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }
    public static ApiException forbidden(String message) { return new ApiException(HttpStatus.FORBIDDEN, message); }
    public static ApiException forbidden(String code,String message) { return new ApiException(HttpStatus.FORBIDDEN,code,message); }
    public static ApiException conflict(String code,String message) { return new ApiException(HttpStatus.CONFLICT,code,message); }
}
