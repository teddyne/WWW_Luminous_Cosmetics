package com.luminous.dto.api;

import com.luminous.dto.ProductCard;

import java.math.BigDecimal;
import java.util.List;

/**
 * San pham tra ra JSON. KHONG tra entity Product/ProductVariant truc tiep:
 * ProductCard chi giu gia tri phang, chi lay cac truong can thiet.
 */
public record ProductResponse(
        Integer id,
        String name,
        String brand,
        Integer categoryId,
        String categoryName,
        String description,
        BigDecimal price,
        BigDecimal salePrice,
        BigDecimal displayPrice,
        boolean onSale,
        int discountPercent,
        double rating,
        long reviewCount,
        long soldCount,
        Integer stockQuantity,
        String sizeLabel,
        String imageUrl,
        List<VariantResponse> variants) {

    public record VariantResponse(
            Integer id,
            String sku,
            String size,
            String shadeName,
            BigDecimal price,
            BigDecimal salePrice,
            BigDecimal displayPrice,
            Integer stockQuantity,
            boolean active) {

        static VariantResponse from(ProductCard card) {
            if (card.variantId() == null) {
                return null;
            }
            return new VariantResponse(card.variantId(), card.sku(), card.size(), card.shadeName(),
                    card.price(), card.salePrice(), card.displayPrice(),
                    card.stockQuantity(), Boolean.TRUE.equals(card.variantActive()));
        }
    }

    public static ProductResponse from(ProductCard card) {
        return from(card, List.of());
    }

    public static ProductResponse from(ProductCard card, List<ProductCard> variantCards) {
        List<VariantResponse> variants = variantCards.stream()
                .map(VariantResponse::from)
                .filter(v -> v != null)
                .toList();
        Integer stock;
        if (!variants.isEmpty()) {
            stock = variants.stream()
                    .map(VariantResponse::stockQuantity)
                    .filter(s -> s != null)
                    .reduce(0, Integer::sum);
        } else if (card.variantId() != null) {
            stock = card.stockQuantity();
        } else {
            stock = 0;
        }
        return new ProductResponse(
                card.productId(),
                card.name(),
                card.brand(),
                card.categoryId(),
                card.categoryName(),
                card.description(),
                card.price(),
                card.salePrice(),
                card.displayPrice(),
                card.onSale(),
                card.discountPercent(),
                card.getRating(),
                card.getReviewCount(),
                card.getSoldCount(),
                stock,
                card.sizeLabel(),
                card.getImageUrl(),
                variants);
    }
}
