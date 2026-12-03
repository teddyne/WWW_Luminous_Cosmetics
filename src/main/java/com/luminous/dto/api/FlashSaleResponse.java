package com.luminous.dto.api;

import com.luminous.dto.FlashSaleCard;
import com.luminous.model.FlashSale;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Chuong trinh Flash Sale tra ra JSON (1 the / san pham, giong trang web). */
public record FlashSaleResponse(
        Integer id,
        String name,
        String description,
        String bannerUrl,
        LocalDateTime startAt,
        LocalDateTime endAt,
        boolean live,
        List<FlashSaleItemResponse> items) {

    public record FlashSaleItemResponse(
            Integer productId,
            Integer variantId,
            String productName,
            String variantLabel,
            String imageUrl,
            BigDecimal originalPrice,
            BigDecimal flashPrice,
            int discountPercent,
            int promoQuantity,
            long soldQuantity,
            Integer maxPerCustomer) {
    }

    public static FlashSaleResponse from(FlashSale sale, List<FlashSaleCard> cards) {
        List<FlashSaleItemResponse> items = cards.stream().map(card -> {
            var productCard = card.getCard();
            var variant = productCard.getVariant();
            return new FlashSaleItemResponse(
                    productCard.getProduct() != null ? productCard.getProduct().getId() : null,
                    variant != null ? variant.getId() : null,
                    productCard.name(),
                    productCard.sizeLabel(),
                    productCard.getImageUrl(),
                    productCard.price(),
                    card.getFlashPrice(),
                    card.getDiscountPercent(),
                    card.getPromoQuantity(),
                    card.getSoldQuantity(),
                    card.getMaxPerCustomer());
        }).toList();
        return new FlashSaleResponse(
                sale.getId(),
                sale.getName(),
                sale.getDescription(),
                sale.getBannerUrl(),
                sale.getStartAt(),
                sale.getEndAt(),
                sale.isLive(LocalDateTime.now()),
                items);
    }
}
