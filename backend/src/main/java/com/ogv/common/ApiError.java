package com.ogv.common;

public record ApiError(String code, String message) {
    public static final ApiError LOGIN_REQUIRED = new ApiError("LOGIN_REQUIRED", "로그인이 필요합니다.");
    public static final ApiError FORBIDDEN = new ApiError("FORBIDDEN", "요청 권한 또는 요청 검증값을 확인해 주세요.");
}
