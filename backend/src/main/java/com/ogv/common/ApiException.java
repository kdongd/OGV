package com.ogv.common;

import org.springframework.http.HttpStatus;

public final class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final Long shortfall;

    public ApiException(HttpStatus status, String code, String message) {
        this(status,code,message,null);
    }

    public ApiException(HttpStatus status, String code, String message, Long shortfall) {
        super(message);
        this.shortfall = shortfall;
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public ApiError error() {
        return new ApiError(code, getMessage(),shortfall);
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "해당 항목을 찾을 수 없습니다.");
    }
}
