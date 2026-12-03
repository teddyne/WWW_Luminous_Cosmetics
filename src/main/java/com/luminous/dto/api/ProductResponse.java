package com.luminous.dto.api;

import com.luminous.dto.ProductCard;

import java.math.BigDecimal;
import java.util.List;

/**
 * San pham tra ra JSON. KHONG tra entity Product/ProductVariant truc tiep:
 * ProductCard om nguyen entity, serialize thang se lo het truong noi bo
 * (va co the gay vong lap lazy). Chi lay cac truong can thiet.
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
            var v = card.getVariant();
            if (v == null) {
                return null;
            }
            return new VariantResponse(v.getId(), v.getSku(), v.getSize(), v.getShadeName(),
                    v.getPrice(), v.getSalePrice(), v.displayPrice(),
                    v.getStockQuantity(), Boolean.TRUE.equals(v.getIsActive()));
        }
    }

    public static ProductResponse from(ProductCard card) {
        return from(card, List.of());
    }

    public static ProductResponse from(ProductCard card, List<ProductCard> variantCards) {
        var product = card.getProduct();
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
        } else if (card.getVariant() != null) {
            stock = card.getVariant().getStockQuantity();
        } else {
            stock = 0;
        }
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getBrand(),
                product.getCategory() != null ? product.getCategory().getId() : null,
                product.getCategory() != null ? product.getCategory().getName() : null,
                product.getDescription(),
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
