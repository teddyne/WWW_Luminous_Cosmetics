package com.luminous.dto.api;

import com.luminous.model.OrderDetail;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.service.ProductImage;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Don hang tra ra JSON. Ban tom tat (list) khong kem items/payment; ban chi tiet co du. */
public record OrderResponse(
        Integer id,
        String orderCode,
        String status,
        String statusLabel,
        LocalDateTime orderDate,
        String recipientName,
        String recipientPhone,
        String shippingAddress,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal discountAmount,
        Integer usedPoints,
        BigDecimal totalAmount,
        String note,
        String cancelReason,
        List<OrderItemResponse> items,
        PaymentResponse payment) {

    public record OrderItemResponse(
            Integer orderDetailId,
            String productName,
            String variantLabel,
            String imageUrl,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal totalPrice) {
    }

    public record PaymentResponse(
            String method,
            String methodLabel,
            String status,
            BigDecimal amount,
            String transactionCode,
            LocalDateTime paidAt) {
    }

    public static OrderResponse summary(Orders order) {
        return of(order, List.of(), null);
    }

    public static OrderResponse detail(Orders order, List<OrderDetail> details, Payment payment) {
        return of(order, details, payment);
    }

    private static OrderResponse of(Orders order, List<OrderDetail> details, Payment payment) {
        List<OrderItemResponse> items = details.stream().map(detail -> {
            var variant = detail.getVariant();
            var product = variant != null ? variant.getProduct() : null;
            String label = variant == null ? "" : variant.getSize();
            if (variant != null && variant.getShadeName() != null && !variant.getShadeName().isBlank()) {
                label = (label == null ? "" : label + " - ") + variant.getShadeName();
            }
            return new OrderItemResponse(
                    detail.getId(),
                    product != null ? product.getName() : "",
                    label,
                    product != null ? ProductImage.imageFor(product) : null,
                    detail.getQuantity() == null ? 0 : detail.getQuantity(),
                    detail.getUnitPrice(),
                    detail.getTotalPrice());
        }).toList();
        PaymentResponse paymentResponse = null;
        if (payment != null) {
            paymentResponse = new PaymentResponse(
                    payment.getPaymentMethod() != null ? payment.getPaymentMethod().name() : null,
                    payment.getPaymentMethod() != null ? payment.getPaymentMethod().label() : null,
                    payment.getPaymentStatus() != null ? payment.getPaymentStatus().name() : null,
                    payment.getAmount(),
                    payment.getTransactionCode(),
                    payment.getPaidAt());
        }
        return new OrderResponse(
                order.getId(),
                order.getOrderCode(),
                order.getStatus() != null ? order.getStatus().name() : null,
                order.getStatus() != null ? order.getStatus().label() : null,
                order.getOrderDate(),
                order.getRecipientName(),
                order.getRecipientPhone(),
                order.getShippingAddress(),
                order.getSubtotal(),
                order.getShippingFee(),
                order.getDiscountAmount(),
                order.getUsedPoints(),
                order.getTotalAmount(),
                order.getNote(),
                order.getCancelReason(),
                items,
                paymentResponse);
    }
}
