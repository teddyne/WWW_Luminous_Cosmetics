package com.luminous.service.refund;

import com.luminous.model.OrderRefund;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.PointTransaction;
import com.luminous.model.RefundHistory;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.model.enums.RefundMethod;
import com.luminous.model.enums.RefundStatus;
import com.luminous.repository.UserRepository;
import com.luminous.repository.order.OrderRefundRepository;
import com.luminous.repository.order.PointTransactionRepository;
import com.luminous.repository.order.RefundHistoryRepository;
import com.luminous.service.notification.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Hoan tien don da huy / tra hang.
 *
 * Quy tac (da chot voi chu shop):
 * - Chi hoan tien khi khach that su da tra: Payment PAID, hoac COD da giao
 *   (DELIVERED / COMPLETED, tien mat da thu luc giao hang). Don COD chua giao
 *   hoac don chua tra thi huy thang, khong co hoan tien.
 * - So tien hoan = toan bo so tien da tra (Payment.amount = totalAmount,
 *   da tru diem/voucher, gom ca phi ship).
 * - Diem da dung luon duoc tra lai so du rieng (AdminOrderService lo, khong
 *   phu thuoc hinh thuc hoan tien). Don huy/tra KHONG cong diem tich don hang;
 *   neu don da COMPLETED va da cong diem tich thi tra hang se thu hoi lai.
 * - POINTS: cong ngay vao vi diem (1d = 1 diem), trang thai COMPLETED ngay.
 * - BANK / MOMO / VNPAY: shop chuyen tay (khong co API hoan tu dong), ban ghi
 *   o trang thai PENDING cho den khi admin bam "Da chuyen tien" kem ma giao
 *   dich + anh chung tu.
 */
@Service
public class RefundService {

    private final OrderRefundRepository refunds;
    private final RefundHistoryRepository history;
    private final UserRepository users;
    private final PointTransactionRepository pointTransactions;
    private final NotificationService notifications;

    public RefundService(OrderRefundRepository refunds,
                         RefundHistoryRepository history,
                         UserRepository users,
                         PointTransactionRepository pointTransactions,
                         NotificationService notifications) {
        this.refunds = refunds;
        this.history = history;
        this.users = users;
        this.pointTransactions = pointTransactions;
        this.notifications = notifications;
    }

    /** Don nay co tien can hoan khong (dung ca o controller lan service). */
    public static boolean isRefundable(Orders order, Payment payment) {
        if (order == null || payment == null || payment.getAmount() == null) {
            return false;
        }
        if (payment.getPaymentStatus() == PaymentStatus.PAID) {
            return true;
        }
        // COD: he thong khong danh dau PAID. Coi nhu da thu tien khi don da
        // giao (deliveredAt != null) — dung ca khi don da chuyen sang
        // RETURNED/CANCELLED sau do; don COD huy tu PENDING thi deliveredAt
        // van null nen khong duoc hoan tien.
        return payment.getPaymentMethod() == PaymentMethod.COD
                && (order.getDeliveredAt() != null
                || order.getStatus() == OrderStatus.DELIVERED
                || order.getStatus() == OrderStatus.COMPLETED);
    }

    public Optional<OrderRefund> refundOf(Integer orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return refunds.findByOrderId(orderId);
    }

    public List<RefundHistory> historyOf(Integer refundId) {
        if (refundId == null) {
            return List.of();
        }
        return history.findByRefundIdOrderByCreatedAtAsc(refundId);
    }

    /**
     * Dam bao co 1 ban ghi hoan tien PENDING cho don da huy/tra co tra truoc.
     * Goi tu AdminOrderService.changeStatus: don huy/tra (ke ca admin huy tay
     * hay job tu dong) deu khong bi "mat" tien am tham. Neu da co ban ghi thi
     * giu nguyen, khong tao trung.
     */
    @Transactional
    public OrderRefund ensurePendingRefund(Orders order, Payment payment, String actorName) {
        if (!isRefundable(order, payment)) {
            return null;
        }
        Optional<OrderRefund> existing = refunds.findByOrderId(order.getId());
        if (existing.isPresent()) {
            return existing.get();
        }
        OrderRefund refund = new OrderRefund();
        refund.setOrderId(order.getId());
        refund.setStatus(RefundStatus.PENDING);
        refund.setAmount(payment.getAmount());
        refunds.save(refund);
        addHistory(refund, RefundHistory.REQUESTED, actorName,
                "Yêu cầu hoàn tiền " + formatMoney(payment.getAmount())
                        + " cho đơn " + order.getOrderCode() + " (chờ chọn hình thức hoàn tiền).",
                null);
        return refund;
    }

    /**
     * Khach chon hinh thuc hoan tien luc huy/tra don. Ban ghi PENDING phai co
     * san (do changeStatus tao); neu chua co ma don du dieu kien thi tao moi.
     */
    @Transactional
    public OrderRefund applyCustomerChoice(Orders order, Payment payment,
                                           RefundMethod method,
                                           String bankName, String accountNumber,
                                           String accountHolder, String momoPhone) {
        if (!isRefundable(order, payment)) {
            return null;
        }
        if (method == null) {
            throw new IllegalArgumentException("Vui lòng chọn hình thức hoàn tiền");
        }
        if (method == RefundMethod.BANK
                && (bankName == null || bankName.isBlank()
                || accountNumber == null || accountNumber.isBlank()
                || accountHolder == null || accountHolder.isBlank())) {
            throw new IllegalArgumentException("Vui lòng nhập đủ tên ngân hàng, số tài khoản và tên chủ tài khoản");
        }
        if (method == RefundMethod.MOMO
                && (momoPhone == null || !momoPhone.trim().matches("0\\d{9}"))) {
            throw new IllegalArgumentException("Vui lòng nhập đúng số điện thoại MoMo (10 số, bắt đầu bằng 0)");
        }
        OrderRefund refund = ensurePendingRefund(order, payment, "Người mua");
        refund.setMethod(method);
        refund.setBankName(method == RefundMethod.BANK ? bankName.trim() : null);
        refund.setAccountNumber(method == RefundMethod.BANK ? accountNumber.trim() : null);
        refund.setAccountHolder(method == RefundMethod.BANK ? accountHolder.trim() : null);
        refund.setMomoPhone(method == RefundMethod.MOMO ? momoPhone.trim() : null);
        if (method == RefundMethod.POINTS) {
            if (order.getUser() == null) {
                throw new IllegalStateException(
                        "Đơn này không gắn tài khoản nên không cộng điểm được, hãy chọn hình thức hoàn tiền khác");
            }
            int points = refund.pointsValue();
            creditPoints(order, points,
                    "Hoàn tiền đơn " + order.getOrderCode() + " vào ví điểm (+" + points + " điểm)");
            refund.setStatus(RefundStatus.COMPLETED);
            refund.setProcessedAt(LocalDateTime.now());
            refunds.save(refund);
            addHistory(refund, RefundHistory.COMPLETED, "Hệ thống",
                    "Đã cộng " + points + " điểm vào ví điểm của bạn.", null);
            notifyUser(order, "Đã hoàn tiền vào ví điểm",
                    "Đơn " + order.getOrderCode() + " đã hủy/trả. "
                            + formatMoney(refund.getAmount()) + " đã được cộng vào ví điểm của bạn.");
        } else {
            refunds.save(refund);
            addHistory(refund, RefundHistory.REQUESTED, "Người mua",
                    "Chọn hoàn tiền: " + method.label() + ". Shop sẽ chuyển tiền và cập nhật chứng từ.",
                    null);
            notifyUser(order, "Đã ghi nhận yêu cầu hoàn tiền",
                    "Đơn " + order.getOrderCode() + ": hoàn " + formatMoney(refund.getAmount())
                            + " bằng " + method.label() + ". Shop sẽ xử lý và cập nhật chứng từ.");
        }
        return refund;
    }

    /**
     * Admin bam "Da chuyen tien": chi duoc khi ban ghi dang PENDING. Neu hinh
     * thuc chua co (don do admin huy tay) thi admin chon hinh thuc o form.
     * Chon POINTS luc nay thi cong diem ngay tai day.
     */
    @Transactional
    public OrderRefund completeRefund(Orders order, RefundMethod methodParam,
                                      String transactionCode, String note, String proofUrl,
                                      Integer adminId, String adminName) {
        OrderRefund refund = refunds.findByOrderId(order.getId())
                .orElseThrow(() -> new IllegalArgumentException("Đơn này không có yêu cầu hoàn tiền"));
        if (refund.getStatus() != RefundStatus.PENDING) {
            throw new IllegalStateException("Hoàn tiền này đã được xử lý trước đó");
        }
        RefundMethod method = refund.getMethod() != null ? refund.getMethod() : methodParam;
        if (method == null) {
            throw new IllegalArgumentException("Vui lòng chọn hình thức hoàn tiền");
        }
        if (transactionCode == null || transactionCode.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mã giao dịch chuyển tiền");
        }
        refund.setMethod(method);
        refund.setTransactionCode(transactionCode.trim());
        refund.setNote(note == null || note.isBlank() ? null : note.trim());
        refund.setProofUrl(proofUrl);
        refund.setProcessedAt(LocalDateTime.now());
        refund.setProcessedBy(adminId);
        if (method == RefundMethod.POINTS) {
            if (order.getUser() == null) {
                throw new IllegalStateException(
                        "Đơn này không gắn tài khoản nên không cộng điểm được, hãy chọn hình thức hoàn tiền khác");
            }
            int points = refund.pointsValue();
            creditPoints(order, points,
                    "Hoàn tiền đơn " + order.getOrderCode() + " vào ví điểm (+" + points + " điểm)");
            refund.setStatus(RefundStatus.COMPLETED);
            refunds.save(refund);
            addHistory(refund, RefundHistory.COMPLETED, adminName,
                    "Đã cộng " + points + " điểm vào ví điểm của khách.", proofUrl);
        } else {
            refund.setStatus(RefundStatus.COMPLETED);
            refunds.save(refund);
            addHistory(refund, RefundHistory.COMPLETED, adminName,
                    "Đã chuyển " + formatMoney(refund.getAmount()) + " bằng " + method.label()
                            + (note == null || note.isBlank() ? "" : " — " + note.trim()),
                    proofUrl);
        }
        notifyUser(order, "Shop đã hoàn tiền",
                "Đơn " + order.getOrderCode() + ": shop đã hoàn " + formatMoney(refund.getAmount())
                        + " bằng " + method.label() + ". Mã giao dịch: " + refund.getTransactionCode() + ".");
        return refund;
    }

    /** Cong diem vao vi diem cua chu don (1d = 1 diem). */
    private void creditPoints(Orders order, int points, String description) {
        if (order == null || order.getUser() == null || points <= 0) {
            return;
        }
        User user = users.findById(order.getUser().getId()).orElse(null);
        if (user == null) {
            return;
        }
        int balance = (user.getPointBalance() == null ? 0 : user.getPointBalance()) + points;
        user.setPointBalance(balance);
        users.save(user);
        PointTransaction tx = new PointTransaction();
        tx.setUser(user);
        tx.setOrderId(order.getId());
        tx.setType("REFUND");
        tx.setPoints(points);
        tx.setBalanceAfter(balance);
        tx.setDescription(description);
        pointTransactions.save(tx);
    }

    private void addHistory(OrderRefund refund, String action, String actorName,
                            String note, String proofUrl) {
        RefundHistory row = new RefundHistory();
        row.setRefundId(refund.getId());
        row.setOrderId(refund.getOrderId());
        row.setAction(action);
        row.setActorName(actorName);
        row.setNote(note);
        row.setProofUrl(proofUrl);
        history.save(row);
    }

    private void notifyUser(Orders order, String title, String message) {
        if (order != null && order.getUser() != null) {
            notifications.notify(order.getUser().getId(), "ORDER", title, message, "/account/orders");
        }
    }

    private static String formatMoney(BigDecimal amount) {
        if (amount == null) {
            return "0đ";
        }
        return NumberFormat.getInstance(new Locale("vi", "VN")).format(amount) + "đ";
    }
}
