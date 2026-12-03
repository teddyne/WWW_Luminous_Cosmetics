package com.luminous.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Swagger/OpenAPI cho cac API JSON cua Luminous.
 * Chi mo nhom "api": /api/**, /register/send-code,
 * /account/profile/phone/send-code, /admin/products/ai-content,
 * /admin/products/upload-image, /captcha.png, /payment/vietqr/qr,
 * /payment/momo/ipn, /payment/vnpay/ipn.
 * LY DO KHONG CO NHOM Products/Categories/Brands/Cart/Orders/Vouchers/
 * Flash Sales/Reviews/Wishlist: cac chuc nang do trong Luminous la trang
 * Thymeleaf (MVC) — GET tra ve trang HTML, POST form xong redirect — chu
 * khong phai REST API tra JSON, nen khong the dua vao Swagger ma khong
 * bia ra endpoint khong ton tai. Swagger chi mo ta API JSON THAT CO.
 * Muon co du nhom do thi phai viet them REST controller rieng cho tung
 * nghiep vu (cong viec lon, trung lap voi MVC), khong lam trong ban nay.
 * Mo o: http://localhost:8080/swagger-ui.html
 * JSON: http://localhost:8080/v3/api-docs
 * Can dependency springdoc-openapi-starter-webmvc-ui 3.1.1 (Boot 4.1.1)
 * trong pom.xml truoc khi bien dich file nay.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI luminousOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Luminous API")
                        .version("1.0")
                        .description("API JSON cua shop my pham Luminous: tro ly AI, gio hang, don nhap, "
                                + "gui ma xac thuc, viet noi dung bang AI. Trang web MVC (Thymeleaf) "
                                + "khong mo ta o day."))
                .servers(List.of(new Server().url("http://localhost:8080")
                        .description("May local")));
    }

    @Bean
    public GroupedOpenApi apiGroup() {
        return GroupedOpenApi.builder()
                .group("api")
                .pathsToMatch("/api/**",
                        "/register/send-code",
                        "/account/profile/phone/send-code",
                        "/admin/products/ai-content",
                        "/admin/products/upload-image",
                        "/captcha.png",
                        "/payment/vietqr/qr",
                        "/payment/momo/ipn",
                        "/payment/vnpay/ipn")
                .build();
    }
}
