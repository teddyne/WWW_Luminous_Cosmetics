package com.luminous.service.payment;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.luminous.model.Orders;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

//MoMo sandbox (MoMo Viet Nam - developers.momo.vn)
@Slf4j
@Service
public class MomoService {

    // Thoi gian cho toi da khi goi API tao thanh toan
    private static final Duration API_TIMEOUT = Duration.ofSeconds(30);

    private final String partnerCode;
    private final String accessKey;
    private final String secretKey;
    private final String createUrl;
    private final String returnUrl;
    private final String ipnUrl;
    private final ObjectMapper objectMapper;

    public MomoService(@Value("${momo.partner-code:}") String partnerCode,
                       @Value("${momo.access-key:}") String accessKey,
                       @Value("${momo.secret-key:}") String secretKey,
                       @Value("${momo.create-url:https://test-payment.momo.vn/v2/gateway/api/create}") String createUrl,
                       @Value("${momo.return-url:http://localhost:8080/payment/momo/return}") String returnUrl,
                       @Value("${momo.ipn-url:http://localhost:8080/payment/momo/ipn}") String ipnUrl,
                       ObjectMapper objectMapper) {
        this.partnerCode = partnerCode == null ? "" : partnerCode.trim();
        this.accessKey = accessKey == null ? "" : accessKey.trim();
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.createUrl = createUrl;
        this.returnUrl = returnUrl;
        this.ipnUrl = ipnUrl;
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return !partnerCode.isBlank() && !accessKey.isBlank() && !secretKey.isBlank();
    }

    public String createPaymentUrl(Orders order) {
        if (!isConfigured()) {
            throw new IllegalStateException("Chưa cấu hình MoMo sandbox (momo.partner-code / momo.access-key / momo.secret-key).");
        }
        long amount = order.getTotalAmount() == null ? 0
                : order.getTotalAmount().setScale(0, RoundingMode.HALF_UP).longValue();
        if (amount < 1000 || amount > 50_000_000) {
            throw new IllegalStateException("Ví MoMo chỉ nhận đơn từ 1.000đ đến 50.000.000đ.");
        }
        String requestId = UUID.randomUUID().toString();
        String orderInfo = "Thanh toan don hang " + order.getOrderCode();
        String momoOrderId = order.getOrderCode() + "-" + System.currentTimeMillis();
        Map<String, String> signData = new TreeMap<>();
        signData.put("accessKey", accessKey);
        signData.put("amount", String.valueOf(amount));
        signData.put("extraData", "");
        signData.put("ipnUrl", ipnUrl);
        signData.put("orderId", momoOrderId);
        signData.put("orderInfo", orderInfo);
        signData.put("partnerCode", partnerCode);
        signData.put("redirectUrl", returnUrl);
        signData.put("requestId", requestId);
        signData.put("requestType", "captureWallet");
        String signature = hmacSha256(secretKey, buildRawQuery(signData));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", partnerCode);
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", momoOrderId);
        body.put("orderInfo", orderInfo);
        body.put("redirectUrl", returnUrl);
        body.put("ipnUrl", ipnUrl);
        body.put("requestType", "captureWallet");
        body.put("extraData", "");
        body.put("lang", "vi");
        body.put("signature", signature);
        try {
            String json = objectMapper.writeValueAsString(body);
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(API_TIMEOUT)
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(createUrl))
                    .timeout(API_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("MoMo tra HTTP {} khi tao thanh toan cho don {}: {}",
                        response.statusCode(), order.getOrderCode(), response.body());
                throw new IllegalStateException("MoMo trả HTTP " + response.statusCode()
                        + ": " + response.body());
            }
            Map<String, Object> result = objectMapper.readValue(response.body(),
                    new TypeReference<Map<String, Object>>() {
                    });
            int resultCode = result.get("resultCode") == null ? -1
                    : Integer.parseInt(String.valueOf(result.get("resultCode")));
            if (resultCode != 0 || result.get("payUrl") == null
                    || String.valueOf(result.get("payUrl")).isBlank()) {
                throw new IllegalStateException("MoMo từ chối tạo thanh toán (resultCode="
                        + resultCode + ": " + result.get("message") + ").");
            }
            return String.valueOf(result.get("payUrl"));
        } catch (IllegalStateException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Không gọi được API MoMo: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Không gọi được API MoMo: " + e.getMessage(), e);
        }
    }

    public boolean verifySignature(Map<String, String> params) {
        String received = params.get("signature");
        if (received == null || received.isBlank() || !isConfigured()) {
            return false;
        }
        Map<String, String> data = new TreeMap<>();
        data.put("accessKey", accessKey);
        data.put("amount", valueOf(params, "amount"));
        data.put("extraData", valueOf(params, "extraData"));
        data.put("message", valueOf(params, "message"));
        data.put("orderId", valueOf(params, "orderId"));
        data.put("orderInfo", valueOf(params, "orderInfo"));
        data.put("orderType", valueOf(params, "orderType"));
        data.put("partnerCode", partnerCode);
        data.put("payType", valueOf(params, "payType"));
        data.put("requestId", valueOf(params, "requestId"));
        data.put("responseTime", valueOf(params, "responseTime"));
        data.put("resultCode", valueOf(params, "resultCode"));
        data.put("transId", valueOf(params, "transId"));
        if (matches(received, data)) {
            return true;
        }
        Map<String, String> withCc = new TreeMap<>(data);
        withCc.put("callbackToken", valueOf(params, "callbackToken"));
        withCc.put("partnerClientId", valueOf(params, "partnerClientId"));
        if (matches(received, withCc)) {
            return true;
        }
        Map<String, String> nonEmpty = new TreeMap<>();
        for (Map.Entry<String, String> e : withCc.entrySet()) {
            if (!e.getValue().isBlank()) {
                nonEmpty.put(e.getKey(), e.getValue());
            }
        }
        return matches(received, nonEmpty);
    }

    private boolean matches(String received, Map<String, String> data) {
        return received.equalsIgnoreCase(hmacSha256(secretKey, buildRawQuery(data)));
    }

    private String valueOf(Map<String, String> params, String key) {
        String v = params.get(key);
        return v == null ? "" : v;
    }

    /** Chuoi key=value THO noi bang &, key sap xep A-Z (khong URL-encode). */
    private String buildRawQuery(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getValue() == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private String hmacSha256(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] bytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Không tạo được chữ ký HMAC-SHA256.", e);
        }
    }
}
