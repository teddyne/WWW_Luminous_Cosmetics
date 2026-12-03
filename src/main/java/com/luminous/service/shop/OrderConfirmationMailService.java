package com.luminous.service.shop;

import com.luminous.dto.CartLine;
import com.luminous.dto.Vnd;
import com.luminous.model.Orders;
import com.luminous.model.User;
import com.luminous.model.enums.PaymentMethod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Gui email xac nhan sau khi dat hang thanh cong. Chi la thong bao phu:
 * khong bao gio nem loi ra ngoai, de loi gui mail khong lam hong don
 * (don da luu xong van giu nguyen, trang success van hien binh thuong).
 */
@Service
public class OrderConfirmationMailService {

    private static final Logger log = LoggerFactory.getLogger(OrderConfirmationMailService.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ObjectProvider<JavaMailSender> mailSenders;
    private final String mailFrom;

    public OrderConfirmationMailService(
            ObjectProvider<JavaMailSender> mailSenders,
            @Value("${spring.mail.username:}") String mailFrom) {
        this.mailSenders = mailSenders;
        this.mailFrom = mailFrom == null ? "" : mailFrom.trim();
    }

    /** @return true neu da gui mail that, false neu bo qua (khong co email that / chua cau hinh SMTP) hoac gui loi. */
    public boolean sendOrderConfirmation(User user, Orders order, List<CartLine> lines, PaymentMethod method) {
        if (user == null || order == null || !user.hasRealEmail()) {
            return false;
        }
        String email = user.getEmail().trim();
        JavaMailSender sender = mailSenders.getIfAvailable();
        if (sender == null || mailFrom.isBlank()) {
            log.warn("Email xac nhan don {}: chua cau hinh SMTP, bo qua gui mail toi {}", order.getOrderCode(), email);
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(mailFrom);
            message.setTo(email);
            message.setSubject("Đặt hàng thành công — " + order.getOrderCode());
            message.setText(buildText(user, order, lines, method));
            sender.send(message);
        } catch (MailException e) {
            log.warn("Gui email xac nhan don {} toi {} that bai: {}", order.getOrderCode(), email, e.getMessage());
            return false;
        }
        log.info("Da gui email xac nhan don {} toi {}", order.getOrderCode(), email);
        return true;
    }

    private String buildText(User user, Orders order, List<CartLine> lines, PaymentMethod method) {
        String name = user.getFullName() != null && !user.getFullName().isBlank() ? user.getFullName().trim() : "bạn";
        StringBuilder text = new StringBuilder();
        text.append("Chào ").append(name).append(",\n\n");
        text.append("Cảm ơn bạn đã đặt hàng tại Luminous. Đơn hàng của bạn đã được ghi nhận:\n\n");
        text.append("Mã đơn: ").append(order.getOrderCode()).append('\n');
        if (order.getOrderDate() != null) {
            text.append("Ngày đặt: ").append(order.getOrderDate().format(DATE_FMT)).append('\n');
        }
        text.append("Người nhận: ").append(order.getRecipientName()).append('\n');
        text.append("Điện thoại: ").append(order.getRecipientPhone()).append('\n');
        text.append("Địa chỉ giao: ").append(order.getShippingAddress()).append("\n\n");
        text.append("Sản phẩm:\n");
        if (lines != null) {
            for (CartLine line : lines) {
                if (line == null || line.card() == null) {
                    continue;
                }
                String size = line.card().sizeLabel();
                text.append("- ").append(line.card().name());
                if (size != null && !size.isBlank()) {
                    text.append(" (").append(size).append(')');
                }
                text.append(" x").append(line.quantity())
                        .append(": ").append(Vnd.format(line.lineTotal())).append('\n');
            }
        }
        text.append("\nTạm tính: ").append(Vnd.format(order.getSubtotal())).append('\n');
        text.append("Phí vận chuyển: ").append(Vnd.format(order.getShippingFee())).append('\n');
        text.append("Giảm giá: ").append(Vnd.format(order.getDiscountAmount())).append('\n');
        int pointsUsed = order.getUsedPoints() == null ? 0 : order.getUsedPoints();
        if (pointsUsed > 0) {
            text.append("Điểm đã dùng: ").append(pointsUsed).append(" điểm\n");
        }
        text.append("Tổng tiền: ").append(Vnd.format(order.getTotalAmount())).append('\n');
        text.append("Phương thức thanh toán: ")
                .append(method == null ? "Chưa chọn" : method.label()).append("\n\n");
        text.append("Shop sẽ xác nhận đơn hàng của bạn trong thời gian sớm nhất.\n");
        text.append("Bạn có thể xem đơn hàng tại mục Đơn mua trong tài khoản của mình.\n\n");
        text.append("Luminous");
        return text.toString();
    }
}
