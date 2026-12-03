package com.luminous.dto.ai;

public record CartAddRequest(
        @jakarta.validation.constraints.NotNull(message = "Thiếu sản phẩm cần thêm vào giỏ.") Integer productId,
        @jakarta.validation.constraints.Min(value = 1, message = "Số lượng phải từ 1 trở lên.") Integer quantity) {
    // quantity duoc phep vang trong JSON (vd curl chi gui productId):
    // controller mac dinh la 1. De int nguyen thuy o day thi Jackson
    // (Spring Boot 4) khong parse duoc body thieu truong nay va nem loi
    // truoc khi vao controller, khien API tra 500 thay vi 404/200.
}
