package com.luminous.dto.api;

import com.luminous.dto.CartLine;
import com.luminous.service.shop.CartService;

import java.math.BigDecimal;
import java.util.List;

/** Gio hang tra ra JSON (user dang nhap hoac khach guest theo session). */
public record CartResponse(
        List<CartItemResponse> items,
        int itemCount,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal total) {

    public record CartItemResponse(
            Integer variantId,
            Integer productId,
            String productName,
            String variantLabel,
            String imageUrl,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal,
            boolean available) {
    }

    public static CartResponse from(List<CartLine> lines, CartService.Totals totals) {
        List<CartItemResponse> items = lines.stream().map(line -> {
            var card = line.card();
            var variant = card.getVariant();
            return new CartItemResponse(
                    variant != null ? variant.getId() : null,
                    card.getProduct() != null ? card.getProduct().getId() : null,
                    card.name(),
                    card.sizeLabel(),
                    card.getImageUrl(),
                    card.displayPrice(),
                    line.quantity(),
                    line.lineTotal(),
                    line.available());
        }).toList();
        int count = lines.stream().mapToInt(CartLine::quantity).sum();
        return new CartResponse(items, count,
                totals.subtotal(), totals.discount(), totals.total());
    }
}
