package com.luminous.config;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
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

    /** Loi @Valid tren @RequestBody: truoc day roi xuong handler chung tra 500. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validationFailed(MethodArgumentNotValidException e) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : e.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldMessage(fieldError));
        }
        String first = errors.isEmpty() ? "Dữ liệu gửi lên không hợp lệ."
                : errors.values().iterator().next();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", false);
        body.put("error", first);
        body.put("errors", errors);
        return ResponseEntity.badRequest().body(body);
    }

    /** Loi rang buoc o @RequestParam/@PathVariable (vd @Min): cung tra 400. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> constraintViolated(ConstraintViolationException e) {
        String first = e.getConstraintViolations().stream()
                .map(v -> v.getMessage())
                .findFirst().orElse("Dữ liệu gửi lên không hợp lệ.");
        return ResponseEntity.badRequest().body(Map.of("ok", false, "error", first));
    }

    /** Da dang nhap nhung khong du quyen (vd CUSTOMER goi /api/admin/...). */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> forbidden(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("ok", false, "error", "Bạn không có quyền thực hiện thao tác này."));
    }

    /** Chua dang nhap (loi toi duoc controller, vd /api/products/... permitAll nhung can user). */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> unauthorized(AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("ok", false, "error", "Bạn cần đăng nhập để thực hiện thao tác này."));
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

    private String fieldMessage(FieldError fieldError) {
        return fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage()
                : "Giá trị không hợp lệ.";
    }
}
