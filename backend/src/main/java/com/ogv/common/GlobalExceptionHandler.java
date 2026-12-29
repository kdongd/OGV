package com.ogv.common;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleBusinessError(ApiException exception) {
        return ResponseEntity.status(exception.status()).body(exception.error());
    }

    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<ApiError> conflict() {
        return ResponseEntity.status(409).body(new ApiError("CONFLICT","이미 처리된 항목입니다."));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ApiError error = switch (status.value()) {
            case 400 -> new ApiError("INVALID_INPUT", "입력값을 확인해 주세요.");
            case 404 -> ApiException.notFound().error();
            case 405 -> new ApiError("METHOD_NOT_ALLOWED", "지원하지 않는 요청 방식입니다.");
            case 415 -> new ApiError("UNSUPPORTED_MEDIA_TYPE", "요청 형식을 확인해 주세요.");
            default -> new ApiError("REQUEST_FAILED", "요청을 처리할 수 없습니다.");
        };
        return super.handleExceptionInternal(exception, error, headers, status, request);
    }
}
