package com.luminous.dto;

import com.luminous.model.FlashSale;
import java.time.LocalDateTime;
import java.util.List;

/** Mot khoi Flash Sale hien tren trang chu / trang flash-sale: chuong trinh
    + the san pham cua no + muc tieu dem nguoc. Trang co the co nhieu khoi
    khi nhieu chuong trinh cung dien ra. */
public record FlashSaleSection(FlashSale sale, List<FlashSaleCard> cards,
                               LocalDateTime countdownTarget, String countdownLabel,
                               boolean live) {
}
