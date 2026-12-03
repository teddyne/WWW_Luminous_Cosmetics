package com.luminous.controller.payment;

import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.User;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.payment.VietQrService;
import com.luminous.service.shop.CheckoutService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "Payments", description = "Thanh toan: QR VietQR")
@Controller
public class VietQrController {

    private final VietQrService vietQrService;
    private final CheckoutService checkoutService;

    public VietQrController(VietQrService vietQrService, CheckoutService checkoutService) {
        this.vietQrService = vietQrService;
        this.checkoutService = checkoutService;
    }

    private User currentUser(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getUser();
        }
        return null;
    }

    /** Trang ma QR de quet. */
    @GetMapping("/payment/vietqr")
    public String vietqrPage(Authentication auth, @RequestParam String orderCode, Model model) {
        User user = currentUser(auth);
        Orders order = checkoutService.findByCode(orderCode).orElse(null);
        if (order == null || user == null || !order.getUser().getId().equals(user.getId())) {
            return "redirect:/cart";
        }
        Payment payment = checkoutService.paymentOf(order.getId()).orElse(null);
        if (payment == null || payment.getPaymentMethod() != PaymentMethod.BANK_TRANSFER) {
            return "redirect:/checkout/success?orderCode=" + orderCode;
        }
        VietQrService.Account account = vietQrService.account();
        model.addAttribute("order", order);
        model.addAttribute("payment", payment);
        model.addAttribute("paid", payment.getPaymentStatus() == PaymentStatus.PAID);
        model.addAttribute("account", account);
        model.addAttribute("configured", account.configured() && !vietQrService.bankBin().isBlank());
        model.addAttribute("claimed", CheckoutService.isVietqrClaimed(order));
        return "payment/vietqr";
    }

    /** Anh PNG cua ma QR. */
    @Operation(summary = "Anh QR VietQR cua don hang", description = "Can dang nhap. Tra ve anh QR theo ma don. Chua cau hinh ngan hang thi bao loi.")
    @GetMapping("/payment/vietqr/qr")
    public ResponseEntity<byte[]> vietqrImage(Authentication auth, @RequestParam String orderCode) {
        User user = currentUser(auth);
        Orders order = checkoutService.findByCode(orderCode).orElse(null);
        if (order == null || user == null || !order.getUser().getId().equals(user.getId())) {
            return ResponseEntity.status(403).build();
        }
        Payment payment = checkoutService.paymentOf(order.getId()).orElse(null);
        if (payment == null || payment.getPaymentMethod() != PaymentMethod.BANK_TRANSFER
                || payment.getPaymentStatus() == PaymentStatus.PAID) {
            return ResponseEntity.notFound().build();
        }
        byte[] png = vietQrService.qrPng(order.getTotalAmount(), order.getOrderCode());
        if (png == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(png);
    }

    /**
     * Khach bam "Tôi đã chuyển khoản"
     * KHONG doi trang thai thanh toan. Chi admin xac nhan moi chuyen PAID.
     */
    @PostMapping("/payment/vietqr/claimed")
    public String claimed(Authentication auth, @RequestParam String orderCode,
                          @RequestParam(required = false) String bankRef) {
        User user = currentUser(auth);
        if (user != null) {
            checkoutService.markVietqrClaimed(orderCode, user.getId(), bankRef);
        }
        return "redirect:/payment/vietqr?orderCode=" + orderCode;
    }
}
