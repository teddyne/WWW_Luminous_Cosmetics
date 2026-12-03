package com.luminous.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Tra ma HTTP dung cho API JSON (chi ap dung cho @RestController).
 * Khong ap dung cho @Controller tra view Thymeleaf: form MVC van tra 200
 * kem model "error" nhu cu, va IPN MoMo/VNPay van tra 200 kem ma rieng
 * trong body theo dac ta cua cong thanh toan (khong doi sang 4xx/5xx).
 * Body loi giu nguyen dang {ok:false, error:"..."} de JS cu
 * (fetch(...).then(r => r.json()).then(d => d.ok ...)) chay tiep duoc.
 */
@RestControllerAdvice(annotations = RestController.class)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadableBody(HttpMessageNotReadableException e) {
        // Body JSON sai dinh dang / thieu truong bat buoc: loi cua client -> 400,
        // khong de roi xuong handler chung tra 500.
        return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Dữ liệu gửi lên không đúng định dạng."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("ok", false, "error", message(e)));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, Object>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("ok", false, "error", message(e)));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("ok", false, "error", message(e)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> serverError(Exception e) {
        log.error("Loi API chua xu ly", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("ok", false, "error", "Đã xảy ra lỗi, vui lòng thử lại."));
    }

    private String message(Exception e) {
        return e.getMessage() != null ? e.getMessage() : "Yêu cầu không hợp lệ.";
    }
}
