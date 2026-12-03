package com.luminous.dto;

import java.math.BigDecimal;
import java.util.List;

public record CachedProduct(
        Integer productId,
        Integer variantId,
        String name,
        String brand,
        Integer categoryId,
        String categoryName,
        BigDecimal price,
        BigDecimal salePrice,
        Integer stockQuantity,
        String imageUrl,
        double rating,
        long reviewCount,
        long soldCount,
        String description,
        String usageInstructions,
        List<String> mediaUrls,
        List<BigDecimal> variantPrices,
        String createdAt,
        String size,
        String shadeName,
        /** Gia hien thi luc luu cache (gia flash neu co, khong thi gia sale
            cua bien the): de the doc tu cache van giu dung gia hieu luc,
            khong roi ve gia goc. Null = chua co gia hieu luc rieng. */
        BigDecimal effectivePrice,
        /** URL video dau tien cua san pham, null neu khong co. */
        String videoUrl
) {
    public CachedProduct {
        mediaUrls = mediaUrls == null ? List.of() : List.copyOf(mediaUrls);
        variantPrices = variantPrices == null ? List.of() : List.copyOf(variantPrices);
    }
}
