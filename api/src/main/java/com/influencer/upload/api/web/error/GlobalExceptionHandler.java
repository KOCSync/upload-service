package com.influencer.upload.api.web.error;

import com.influencer.upload.core.domain.exception.EmptyFileException;
import com.influencer.upload.core.domain.exception.FileNotFoundException;
import com.influencer.upload.core.domain.exception.FileSignatureMismatchException;
import com.influencer.upload.core.domain.exception.InvalidFileStateException;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import com.influencer.upload.core.domain.exception.QuotaExceededException;
import com.influencer.upload.core.domain.exception.StorageUnavailableException;
import com.influencer.upload.core.domain.exception.UploadRejectedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Map<Class<?>, ErrorCode> CODE_BY_EXCEPTION = new LinkedHashMap<>();

    static {
        CODE_BY_EXCEPTION.put(FileNotFoundException.class, ErrorCode.UPL_001);
        CODE_BY_EXCEPTION.put(InvalidFileStateException.class, ErrorCode.UPL_002);
        CODE_BY_EXCEPTION.put(UploadRejectedException.class, ErrorCode.UPL_003);
        CODE_BY_EXCEPTION.put(FileSignatureMismatchException.class, ErrorCode.UPL_006);
        CODE_BY_EXCEPTION.put(EmptyFileException.class, ErrorCode.UPL_007);
        CODE_BY_EXCEPTION.put(QuotaExceededException.class, ErrorCode.UPL_004);
        CODE_BY_EXCEPTION.put(StorageUnavailableException.class, ErrorCode.UPL_005);
        CODE_BY_EXCEPTION.put(OperationNotPermittedException.class, ErrorCode.AUTH_001);
        CODE_BY_EXCEPTION.put(IllegalArgumentException.class, ErrorCode.REQ_003);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return build(ErrorCode.REQ_001, "Validation failed", errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class,
            MissingServletRequestPartException.class,
            MultipartException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleMalformed(Exception ex, HttpServletRequest request) {
        return build(ErrorCode.REQ_002, "Malformed request: " + request.getRequestURI(), null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethod(HttpRequestMethodNotSupportedException ex) {
        HttpHeaders headers = ex.getHeaders(); // Allow: các method được hỗ trợ
        return ResponseEntity.status(ErrorCode.REQ_004.getStatus()).headers(headers)
                .body(ErrorResponse.of(ErrorCode.REQ_004, "Method " + ex.getMethod() + " not supported", null));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(ErrorCode.REQ_005.getStatus()).headers(ex.getHeaders())
                .body(ErrorResponse.of(ErrorCode.REQ_005, "Unsupported content type", null));
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        return build(ErrorCode.REQ_006, "Not acceptable", null);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ErrorResponse> handleNoRoute(Exception ex) {
        return build(ErrorCode.NOT_FOUND, "Not found", null);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleStatus(ResponseStatusException ex) {
        int status = ex.getStatusCode().value();
        if (status == 404) {
            return build(ErrorCode.NOT_FOUND, ex.getReason() != null ? ex.getReason() : "Not found", null);
        }
        // Giữ đúng status + reason + header của ResponseStatusException khác 404 (hiện chưa có chỗ nào ném).
        ErrorCode code = ex.getStatusCode().is5xxServerError() ? ErrorCode.SYS_001 : ErrorCode.REQ_002;
        HttpStatus httpStatus = HttpStatus.resolve(status);
        String error = httpStatus != null ? httpStatus.getReasonPhrase() : code.getError();
        return ResponseEntity.status(ex.getStatusCode()).headers(ex.getHeaders())
                .body(new ErrorResponse(LocalDateTime.now(), code.getCode(), status, error, ex.getReason(), null));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return build(ErrorCode.AUTH_001, "Access Denied", null);
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<ErrorResponse> handleAny(Throwable ex, HttpServletRequest request) {
        ErrorCode errorCode = CODE_BY_EXCEPTION.entrySet().stream()
                .filter(entry -> entry.getKey().isAssignableFrom(ex.getClass()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
        if (errorCode == ErrorCode.UPL_005) {
            log.warn("Storage unavailable on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        }
        if (errorCode != null) {
            return build(errorCode, ex.getMessage(), null);
        }
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(ErrorCode.SYS_001, "Internal server error", null);
    }

    private ResponseEntity<ErrorResponse> build(ErrorCode errorCode, String message, Map<String, String> errors) {
        return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode, message, errors));
    }
}
