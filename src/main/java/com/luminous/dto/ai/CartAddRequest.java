package com.luminous.dto.ai;

public record CartAddRequest(Integer productId, Integer quantity) {
    // quantity duoc phep vang trong JSON (vd curl chi gui productId):
    // controller mac dinh la 1. De int nguyen thuy o day thi Jackson
    // (Spring Boot 4) khong parse duoc body thieu truong nay va nem loi
    // truoc khi vao controller, khien API tra 500 thay vi 404/200.
}
