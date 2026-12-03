// MomoIpnGiaLap.java — gui mot IPN gia lap (da ky dung chu ky MoMo) ve shop
// DAT O THU MUC tools/, KHONG DE TRONG src/main/java (khong phai code cua app,
// khong duoc bien dich chung voi app). Secret lay tu bien moi truong, KHONG hardcode.
// de kiem tra luong IPN -> don chuyen sang DA THANH TOAN, khi khong the
// thanh toan that bang the test (sandbox MoMo tu choi the, loi 1002).
//
// Cach dung (app dang chay, don MoMo con o trang thai "Cho thanh toan",
// chua qua 30 phut ke tu luc dat):
//   Local: java MomoIpnGiaLap.java LM20261127xxxxxxxxxx 423000
//   Web:   java MomoIpnGiaLap.java LM20261127xxxxxxxxxx 423000 momo_wallet https://luminous-shop.onrender.com/payment/momo/ipn
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.TreeMap;
import java.util.Map;
import java.util.UUID;

public class MomoIpnGiaLap {
    private static final String PARTNER_CODE = env("MOMO_PARTNER_CODE");
    private static final String ACCESS_KEY = env("MOMO_ACCESS_KEY");
    private static final String SECRET_KEY = env("MOMO_SECRET_KEY");
    private static final String DEFAULT_IPN_URL = "http://localhost:8080/payment/momo/ipn";

    private static String env(String name) {
        String v = System.getenv(name);
        if (v == null || v.isBlank()) throw new IllegalStateException("Thieu bien moi truong " + name);
        return v;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Dung: java MomoIpnGiaLap.java <ma-don> <tong-tien-vnd>");
            System.out.println("Vi du: java MomoIpnGiaLap.java LM202611271911347657 259000");
            return;
        }
        String orderCode = args[0];
        String amount = args[1];
        String payType = args.length > 2 ? args[2] : "momo_wallet";
        String ipnUrl = args.length > 3 ? args[3] : DEFAULT_IPN_URL;
        String requestId = UUID.randomUUID().toString();
        String responseTime = String.valueOf(System.currentTimeMillis());
        String transId = "98765432101"; // ma giao dich gia lap
        String orderInfo = "Thanh toan don hang " + orderCode;

        Map<String, String> data = new TreeMap<>();
        data.put("accessKey", ACCESS_KEY);
        data.put("amount", amount);
        data.put("extraData", "");
        data.put("message", "Successful.");
        data.put("orderId", orderCode);
        data.put("orderInfo", orderInfo);
        data.put("orderType", "momo_wallet");
        data.put("partnerCode", PARTNER_CODE);
        data.put("payType", payType);
        data.put("requestId", requestId);
        data.put("responseTime", responseTime);
        data.put("resultCode", "0");
        data.put("transId", transId);
        String signature = hmacSha256(buildRawQuery(data), SECRET_KEY);

        String json = "{"
                + "\"partnerCode\":\"" + PARTNER_CODE + "\","
                + "\"requestId\":\"" + requestId + "\","
                + "\"amount\":" + amount + ","
                + "\"orderId\":\"" + orderCode + "\","
                + "\"orderInfo\":\"" + orderInfo + "\","
                + "\"orderType\":\"momo_wallet\","
                + "\"transId\":" + transId + ","
                + "\"resultCode\":0,"
                + "\"message\":\"Successful.\","
                + "\"payType\":\"" + payType + "\","
                + "\"responseTime\":" + responseTime + ","
                + "\"extraData\":\"\","
                + "\"signature\":\"" + signature + "\""
                + "}";
        System.out.println("Gui IPN gia lap cho don " + orderCode + " (" + amount + "d) toi " + ipnUrl + "...");
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ipnUrl))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.println("HTTP " + response.statusCode() + " - " + response.body());
        System.out.println("Neu thay {\"resultCode\":0,\"message\":\"Confirm Success\"} thi don da chuyen sang DA THANH TOAN.");
    }

    private static String buildRawQuery(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static String hmacSha256(String data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
