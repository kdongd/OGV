package com.ogv.common;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.ZoneId;
import java.util.*;

public final class Checks {
    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private Checks() {}

    public static long actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !auth.getName().matches("[1-9][0-9]{0,17}")) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "다시 로그인해 주세요.");
        }
        return Long.parseLong(auth.getName());
    }

    public static void require(boolean valid, String message) {
        if (!valid) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", message);
    }

    public static void allowed(boolean valid, String message) {
        if (!valid) throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    public static void check(boolean valid, String message) {
        if (!valid) throw new ApiException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public static String phone(String value) {
        String number = value == null ? "" : value.replaceAll("[ ()-]", "");
        if (number.startsWith("+82")) number = "0" + number.substring(3);
        require(number.matches("[+]?[0-9]{7,15}"), "전화번호를 확인해 주세요.");
        return number;
    }

    public static Map<String,Object> fields(Object... pairs) {
        var result = new LinkedHashMap<String,Object>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i+1] != null) result.put((String) pairs[i], pairs[i+1]);
        }
        return result;
    }
}
