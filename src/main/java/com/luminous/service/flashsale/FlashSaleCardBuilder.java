package com.luminous.service.flashsale;

import com.luminous.dto.FlashSaleCard;
import com.luminous.dto.FlashSaleSection;
import com.luminous.dto.ProductCard;
import com.luminous.model.FlashSale;
import com.luminous.model.FlashSaleItem;
import com.luminous.service.product.ProductService;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class FlashSaleCardBuilder {

    private final ProductService productService;
    private final FlashSaleService flashSales;

    public FlashSaleCardBuilder(ProductService productService, FlashSaleService flashSales) {
        this.productService = productService;
        this.flashSales = flashSales;
    }

    /** Cac khoi de hien tren trang chu / trang flash-sale, moi chuong trinh 1 khoi. */
    public List<FlashSaleSection> buildSections(List<FlashSale> sales) {
        LocalDateTime now = LocalDateTime.now();
        List<FlashSaleSection> result = new ArrayList<>();
        for (FlashSale sale : sales) {
            boolean live = sale.isLive(now);
            result.add(new FlashSaleSection(sale, build(sale),
                    live ? sale.getEndAt() : sale.getStartAt(),
                    live ? "Kết thúc sau" : "Bắt đầu sau", live));
        }
        return result;
    }

    /** 1 the / san pham: gom cac bien the cua cung 1 san pham lai, lay bien the
        co gia flash thap nhat lam dai dien (bam vao the de chon bien the o trang
        chi tiet); so luong khuyen mai / da ban cong don theo san pham. */
    public List<FlashSaleCard> build(FlashSale sale) {
        if (sale == null) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now();
        boolean live = sale.isLive(now);
        Map<Integer, List<Entry>> byProduct = new LinkedHashMap<>();
        for (FlashSaleItem item : flashSales.itemsOf(sale.getId())) {
            if (item.getVariant() == null || !Boolean.TRUE.equals(item.getVariant().getIsActive())
                    || item.getVariant().getProduct() == null) {
                continue;
            }
            Entry entry = resolveEntry(sale, item, live);
            if (entry == null) {
                continue;
            }
            byProduct.computeIfAbsent(item.getVariant().getProduct().getId(), k -> new ArrayList<>())
                    .add(entry);
        }
        List<FlashSaleCard> result = new ArrayList<>();
        for (List<Entry> group : byProduct.values()) {
            group.sort(Comparator.comparing(Entry::flashPrice)
                    .thenComparing(Entry::discountPercent, Comparator.reverseOrder()));
            Entry rep = group.get(0);
            int promo = group.stream().mapToInt(Entry::promoQuantity).sum();
            long sold = group.stream().mapToLong(Entry::soldQuantity).sum();
            result.add(new FlashSaleCard(rep.card(), sale.getId(), sale.getName(),
                    rep.flashPrice(), rep.discountPercent(), promo, sold,
                    rep.maxPerCustomer(), sale.getStartAt(), sale.getEndAt(), live));
        }
        result.sort(Comparator.comparing(FlashSaleCard::getDiscountPercent).reversed()
                .thenComparing(FlashSaleCard::getSoldQuantity, Comparator.reverseOrder()));
        return result;
    }

    private record Entry(ProductCard card, BigDecimal flashPrice, int discountPercent,
                         int promoQuantity, long soldQuantity, Integer maxPerCustomer) {
    }

    private Entry resolveEntry(FlashSale sale, FlashSaleItem item, boolean live) {
        ProductCard card = productService.cardForVariant(item.getVariant());
        if (live) {
            // Chuong trinh dang dien ra: the chi hien gia hieu luc (gia thap nhat
            // trong cac chuong trinh dang dien ra) va chi khi gia do thuoc ve
            // chinh chuong trinh nay. San pham het luot o chuong trinh giam sau
            // hon se roi sang chuong trinh con du dieu kien (the hien o khoi do
            // voi gia cua chuong trinh do), het luot o moi noi thi khong hien the.
            Optional<FlashSaleService.FlashPrice> effective =
                    flashSales.flashPrice(item.getVariant().getId());
            if (effective.isEmpty() || !effective.get().saleId().equals(sale.getId())) {
                return null;
            }
            FlashSaleService.FlashPrice price = effective.get();
            return new Entry(card, price.price(), price.discountPercent(), price.promoQuantity(),
                    price.soldQuantity(), price.maxPerCustomer());
        }
        BigDecimal flashPrice = flashSales.flashPriceForItem(item);
        if (flashPrice == null) {
            return null;
        }
        int percent = ProductCard.discountPercentOf(item.getVariant().getPrice(), flashPrice);
        long sold = flashSales.soldCount(sale, item);
        return new Entry(card, flashPrice, percent, item.getPromoQuantity(), sold,
                item.getMaxPerCustomer());
    }
}
