package com.ogv.common;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Long shortfallKrw) {
    public ApiError(String code,String message) { this(code,message,null); }
    public static final ApiError LOGIN_REQUIRED = new ApiError("LOGIN_REQUIRED", "로그인이 필요합니다.");
    public static final ApiError FORBIDDEN = new ApiError("FORBIDDEN", "요청 권한 또는 요청 검증값을 확인해 주세요.");
}
