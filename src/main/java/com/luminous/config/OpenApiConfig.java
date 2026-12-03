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
 * Nhom "api" gom: /api/** (AI Chat, Products, Categories, Cart, Orders,
 * Vouchers, Flash Sales, Admin) + /register/send-code,
 * /account/profile/phone/send-code, /admin/products/ai-content,
 * /admin/products/upload-image, /captcha.png, /payment/vietqr/qr,
 * /payment/momo/ipn, /payment/vnpay/ipn.
 * Cac nhom Products/Categories/Cart/Orders/Vouchers/Flash Sales/Reviews/
 * Admin co tu ban API day du nghiep vu (controller.api): truoc day chung
 * chi la trang Thymeleaf (MVC) nen khong co trong Swagger.
 * KHONG CO: Wishlist (he thong khong co tinh nang nay), Brand CRUD
 * (brand chi la String tren Product — loc qua ?brand= o /api/products),
 * Auth dang nhap/dang ky REST (da co form web + send-code OTP).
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
                        .description("API JSON cua shop my pham Luminous: san pham, danh muc, gio hang, "
                                + "don hang, voucher, Flash Sale, danh gia, quan ly admin, tro ly AI, "
                                + "gui ma xac thuc, viet noi dung bang AI."))
                .servers(List.of(new Server().url("http://localhost:8080")
                        .description("May local")));
    }

    @Bean
    public GroupedOpenApi apiGroup() {
        return GroupedOpenApi.builder()
                .group("api")
                .pathsToMatch("/api/**",
                        "/api/products/**",
                        "/api/categories/**",
                        "/api/cart/**",
                        "/api/orders/**",
                        "/api/vouchers/**",
                        "/api/flash-sales/**",
                        "/api/admin/**",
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
