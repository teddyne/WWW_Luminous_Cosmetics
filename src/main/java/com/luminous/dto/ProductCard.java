package com.luminous.dto;

import com.luminous.model.Product;
import com.luminous.model.ProductMedia;
import com.luminous.model.ProductVariant;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The san pham tra ra view/API. Chi giu gia tri phang chup lai luc tao
 * (snapshot), KHONG giu tham chieu toi entity Product/ProductVariant:
 * the dua len model Thymeleaf, dua vao cache Redis hay tra qua API deu
 * khong lo entity (tranh vong lap lazy / lo truong noi bo).
 * Cac accessor kieu productId() dung trong code Java; cac getter kieu
 * getProductId() giu cho Thymeleaf doc dang ${card.productId}.
 */
public class ProductCard {
    private final Integer productId;
    private final Integer variantId;
    private final String name;
    private final String brand;
    private final Integer categoryId;
    private final String categoryName;
    private final String description;
    private final String usageInstructions;
    private final BigDecimal price;
    private final BigDecimal salePrice;
    private final Integer stockQuantity;
    private final String size;
    private final String shadeName;
    private final String hexCode;
    private final String ingredients;
    private final String suitableSkinType;
    private final String imgUrl;
    private final String sku;
    private final Boolean variantActive;
    private final String imageUrl;
    private final double rating;      // 0 neu chua co review
    private final long reviewCount;
    private final long soldCount;
    private final BigDecimal effectivePrice;
    private final List<BigDecimal> variantPrices;
    private final List<String> mediaUrls;
    private final String videoUrl;
    private final LocalDateTime createdAt;

    public ProductCard(Product product, ProductVariant variant, String imageUrl,
                       double rating, long reviewCount, long soldCount) {
        this(product, variant, imageUrl, rating, reviewCount, soldCount, null);
    }

    public ProductCard(Product product, ProductVariant variant, String imageUrl,
                       double rating, long reviewCount, long soldCount, BigDecimal effectivePrice) {
        this(
                product == null ? null : product.getId(),
                variant == null ? null : variant.getId(),
                product == null ? null : product.getName(),
                product == null ? null : product.getBrand(),
                product == null || product.getCategory() == null ? null : product.getCategory().getId(),
                product == null || product.getCategory() == null ? null : product.getCategory().getName(),
                product == null ? null : product.getDescription(),
                product == null ? null : product.getUsageInstructions(),
                variant == null ? null : variant.getPrice(),
                variant == null ? null : variant.getSalePrice(),
                variant == null ? null : variant.getStockQuantity(),
                variant == null ? null : variant.getSize(),
                variant == null ? null : variant.getShadeName(),
                variant == null ? null : variant.getHexCode(),
                variant == null ? null : variant.getIngredients(),
                variant == null ? null : variant.getSuitableSkinType(),
                variant == null ? null : variant.getImgUrl(),
                variant == null ? null : variant.getSku(),
                variant == null ? null : variant.getIsActive(),
                imageUrl, rating, reviewCount, soldCount, effectivePrice,
                snapshotVariantPrices(product),
                snapshotMediaUrls(product),
                snapshotVideoUrl(product),
                product == null ? null : product.getCreatedAt());
    }

    private ProductCard(Integer productId, Integer variantId, String name, String brand,
                        Integer categoryId, String categoryName, String description,
                        String usageInstructions, BigDecimal price, BigDecimal salePrice,
                        Integer stockQuantity, String size, String shadeName, String hexCode,
                        String ingredients, String suitableSkinType, String imgUrl, String sku,
                        Boolean variantActive, String imageUrl, double rating, long reviewCount,
                        long soldCount, BigDecimal effectivePrice, List<BigDecimal> variantPrices,
                        List<String> mediaUrls, String videoUrl, LocalDateTime createdAt) {
        this.productId = productId;
        this.variantId = variantId;
        this.name = name;
        this.brand = brand;
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.description = description;
        this.usageInstructions = usageInstructions;
        this.price = price;
        this.salePrice = salePrice;
        this.stockQuantity = stockQuantity;
        this.size = size;
        this.shadeName = shadeName;
        this.hexCode = hexCode;
        this.ingredients = ingredients;
        this.suitableSkinType = suitableSkinType;
        this.imgUrl = imgUrl;
        this.sku = sku;
        this.variantActive = variantActive;
        this.imageUrl = imageUrl;
        this.rating = rating;
        this.reviewCount = reviewCount;
        this.soldCount = soldCount;
        this.effectivePrice = effectivePrice;
        this.variantPrices = variantPrices == null ? List.of() : List.copyOf(variantPrices);
        this.mediaUrls = mediaUrls == null ? List.of() : List.copyOf(mediaUrls);
        this.videoUrl = videoUrl;
        this.createdAt = createdAt;
    }

    private static List<BigDecimal> snapshotVariantPrices(Product product) {
        if (product == null || product.getVariants() == null) {
            return List.of();
        }
        List<BigDecimal> prices = new ArrayList<>();
        for (ProductVariant v : product.getVariants()) {
            if (v != null && Boolean.TRUE.equals(v.getIsActive()) && v.displayPrice() != null) {
                prices.add(v.displayPrice());
            }
        }
        return prices;
    }

    private static List<String> snapshotMediaUrls(Product product) {
        if (product == null || product.getMedia() == null) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        for (ProductMedia m : product.getMedia()) {
            if (m != null && "IMAGE".equals(m.getMediaType())) {
                String url = m.getThumbnailUrl() != null ? m.getThumbnailUrl() : m.getMediaUrl();
                if (url != null) {
                    urls.add(url);
                }
            }
        }
        return urls;
    }

    private static String snapshotVideoUrl(Product product) {
        if (product == null || product.getMedia() == null) {
            return null;
        }
        for (ProductMedia m : product.getMedia()) {
            if (m != null && "VIDEO".equals(m.getMediaType())
                    && m.getMediaUrl() != null && !m.getMediaUrl().isBlank()) {
                return m.getMediaUrl();
            }
        }
        return null;
    }

    /** Dung lai the tu cache (CachedProduct chi giu 1 phan truong: cac truong
        khong co trong cache nhu ingredients/suitableSkinType/sku se la null,
        giong nhu ban stub entity truoc day). */
    public static ProductCard fromCached(CachedProduct c) {
        if (c == null) {
            return null;
        }
        return new ProductCard(c.productId(), c.variantId(), c.name(), c.brand(),
                c.categoryId(), c.categoryName(), c.description(), c.usageInstructions(),
                c.price(), c.salePrice(), c.stockQuantity(), c.size(), c.shadeName(),
                null, null, null, null, null, null, c.imageUrl(), c.rating(),
                c.reviewCount(), c.soldCount(), c.effectivePrice(), c.variantPrices(),
                c.mediaUrls(), c.videoUrl(),
                c.createdAt() == null ? null : LocalDateTime.parse(c.createdAt()));
    }

    public ProductCard withEffectivePrice(BigDecimal effectivePrice) {
        return new ProductCard(productId, variantId, name, brand, categoryId, categoryName,
                description, usageInstructions, price, salePrice, stockQuantity, size,
                shadeName, hexCode, ingredients, suitableSkinType, imgUrl, sku, variantActive,
                imageUrl, rating, reviewCount, soldCount, effectivePrice, variantPrices,
                mediaUrls, videoUrl, createdAt);
    }

    // ---- Accessor kieu method (dung trong code Java) ----
    public Integer productId() { return productId; }
    public Integer variantId() { return variantId; }
    public Integer categoryId() { return categoryId; }
    public String categoryName() { return categoryName; }
    public String description() { return description; }
    public String usageInstructions() { return usageInstructions; }
    public Integer stockQuantity() { return stockQuantity; }
    public String size() { return size; }
    public String shadeName() { return shadeName; }
    public String hexCode() { return hexCode; }
    public String ingredients() { return ingredients; }
    public String suitableSkinType() { return suitableSkinType; }
    public String imgUrl() { return imgUrl; }
    public String sku() { return sku; }
    public Boolean variantActive() { return variantActive; }
    public LocalDateTime createdAt() { return createdAt; }
    public List<String> mediaUrls() { return mediaUrls; }
    public String videoUrl() { return videoUrl; }
    public List<BigDecimal> variantPrices() { return variantPrices; }

    // ---- Getter kieu JavaBean (Thymeleaf doc dang ${card.productId}) ----
    public Integer getProductId() { return productId; }
    public Integer getVariantId() { return variantId; }
    public Integer getCategoryId() { return categoryId; }
    public String getCategoryName() { return categoryName; }
    public String getDescription() { return description; }
    public String getUsageInstructions() { return usageInstructions; }
    public Integer getStockQuantity() { return stockQuantity; }
    public String getSize() { return size; }
    public String getShadeName() { return shadeName; }
    public String getHexCode() { return hexCode; }
    public String getIngredients() { return ingredients; }
    public String getSuitableSkinType() { return suitableSkinType; }
    public String getImgUrl() { return imgUrl; }
    public String getSku() { return sku; }
    public Boolean getVariantActive() { return variantActive; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public List<String> getMediaUrls() { return mediaUrls; }
    public String getVideoUrl() { return videoUrl; }
    public List<BigDecimal> getVariantPrices() { return variantPrices; }

    public String getImageUrl() {
        return imageUrl;
    }

    public double getRating() {
        return rating;
    }

    public long getReviewCount() {
        return reviewCount;
    }

    public long getSoldCount() {
        return soldCount;
    }

    public String brand() {
        return brand != null ? brand : "";
    }

    public String name() {
        return name;
    }

    public String sizeLabel() {
        if (shadeName != null && !shadeName.isBlank()) return shadeName;
        return size != null ? size : "";
    }

    public BigDecimal price() {
        return price;
    }

    public BigDecimal salePrice() {
        return salePrice;
    }

    public BigDecimal displayPrice() {
        if (effectivePrice != null) {
            return effectivePrice;
        }
        return salePrice != null ? salePrice : price;
    }

    public boolean onSale() {
        BigDecimal display = displayPrice();
        BigDecimal original = price;
        return display != null && original != null && display.compareTo(original) < 0;
    }

    public int discountPercent() {
        return discountPercentOf(price, displayPrice());
    }

    public static int discountPercentOf(BigDecimal original, BigDecimal effective) {
        if (original == null || effective == null || original.compareTo(BigDecimal.ZERO) <= 0
                || effective.compareTo(original) >= 0) {
            return 0;
        }
        return BigDecimal.ONE.subtract(effective.divide(original, 4, RoundingMode.HALF_UP))
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP).intValue();
    }

    public int ratingStars() {
        return (int) Math.round(rating);
    }

    /** Dinh dang tien Viet: 245.000đ (khong de logic dinh dang trong template). */
    public String displayPriceText() {
        return format(displayPrice());
    }

    /**
     * Khoang gia hien thi tren trang San pham, tinh theo gia hien thi
     * (gia sale neu co) cua cac variant dang ban: "122.000đ - 399.000đ".
     * Chi co 1 muc gia thi hien 1 gia nhu binh thuong.
     */
    public String priceRangeText() {
        List<BigDecimal> prices = variantPrices.stream()
                .filter(p -> p != null)
                .sorted()
                .toList();
        if (prices.isEmpty()) {
            return displayPriceText();
        }
        BigDecimal min = prices.get(0);
        BigDecimal max = prices.get(prices.size() - 1);
        if (min.compareTo(max) == 0) {
            return format(min);
        }
        return format(min) + " - " + format(max);
    }

    public String priceText() {
        return format(price);
    }

    private String format(BigDecimal value) {
        if (value == null) {
            return "";
        }
        return NumberFormat.getInstance(new Locale("vi", "VN")).format(value) + "đ";
    }
}
