package com.luminous.service.admin;

import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Tu dong huy don chua thanh toan qua han (giai phong kho/diem/voucher
 * ma don dang giu).Chi huy don con o PENDING (chua duoc shop xac nhan). Viec huy di
 * qua AdminOrderService.changeStatus nen kho/diem/voucher duoc tra lai nhu khi admin huy tay.
 */
@Service
public class OrderAutoCancelService {
    //Hạn thanh toán
    public static final int VNPAY_TIMEOUT_MINUTES = 30;
    public static final int MOMO_TIMEOUT_MINUTES = 30;
    public static final int BANK_TRANSFER_TIMEOUT_HOURS = 24;

    private static final Logger log = LoggerFactory.getLogger(OrderAutoCancelService.class);

    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final AdminOrderService adminOrders;

    public OrderAutoCancelService(OrderRepository orders,
                                  PaymentRepository payments,
                                  AdminOrderService adminOrders) {
        this.orders = orders;
        this.payments = payments;
        this.adminOrders = adminOrders;
    }

    /** Chay moi 5 phut: don PENDING qua han thanh toan thi tu huy. */
    @Scheduled(initialDelay = 60000, fixedRate = 300000)
    public void autoCancelUnpaidOrders() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = now.minusMinutes(VNPAY_TIMEOUT_MINUTES);
        List<Orders> due = orders.findByStatusAndOrderDateLessThanEqual(OrderStatus.PENDING, cutoff);
        for (Orders order : due) {
            try {
                Payment payment = payments.findTopByOrderIdOrderByIdDesc(order.getId()).orElse(null);
                if (payment == null || payment.getPaymentStatus() == PaymentStatus.PAID) {
                    continue;
                }
                // Don khach da bao da thanh toan (cho shop xac nhan tien vao) thi
                // khong tu huy: shop tu kiem tra va huy tay neu khach bao ao.
                if (com.luminous.service.shop.CheckoutService.isVietqrClaimed(order)) {
                    continue;
                }
                LocalDateTime deadline = switch (payment.getPaymentMethod()) {
                    case VNPAY -> order.getOrderDate().plusMinutes(VNPAY_TIMEOUT_MINUTES);
                    case MOMO -> order.getOrderDate().plusMinutes(MOMO_TIMEOUT_MINUTES);
                    case BANK_TRANSFER -> order.getOrderDate().plusHours(BANK_TRANSFER_TIMEOUT_HOURS);
                    default -> null; // COD: khong tu huy.
                };
                if (deadline == null || !now.isAfter(deadline)) {
                    continue;
                }
                String reason = switch (payment.getPaymentMethod()) {
                    case VNPAY -> "Tự động hủy do quá hạn thanh toán VNPay (30 phút)";
                    case MOMO -> "Tự động hủy do quá hạn thanh toán MoMo (30 phút)";
                    case BANK_TRANSFER -> "Tự động hủy do quá hạn thanh toán chuyển khoản (24 giờ)";
                    default -> "Tự động hủy do quá hạn thanh toán";
                };
                adminOrders.changeStatus(order.getId(), OrderStatus.CANCELLED, reason, null);
                log.info("Tu dong huy don {} qua han thanh toan {}", order.getOrderCode(),
                        payment.getPaymentMethod());
            } catch (RuntimeException e) {
                log.warn("Khong tu dong huy duoc don {}: {}", order.getOrderCode(), e.getMessage());
            }
        }
    }
}
