package com.fandian.server;

import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

final class Http {
    private Http() {}
    static void require(boolean condition, String message) {
        if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    static String text(String value, int max, boolean required, String field) {
        String normalized = value == null ? "" : value.strip();
        require(normalized.length() <= max && (!required || !normalized.isEmpty()), field + "填写有误");
        return normalized;
    }
    static String option(String value, Set<String> allowed, String field) {
        require(value != null && allowed.contains(value), field + "填写有误");
        return value;
    }
    static Integer whole(Integer value, int min, int max, boolean required, String field) {
        require(value == null ? !required : value >= min && value <= max, field + "数值有误");
        return value;
    }
    static Double decimal(Double value, double min, double max, boolean required, String field) {
        require(value == null ? !required : Double.isFinite(value) && value >= min && value <= max, field + "数值有误");
        return value;
    }
    static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该记录");
    }
}

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> response(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",
            e.getReason() == null ? "请求失败" : e.getReason()));
    }
}
