package com.luminous.controller.payment;

import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.User;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.payment.MomoService;
import com.luminous.service.shop.CheckoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.ResponseBody;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Nhan ket qua tu MoMo sandbox: Return URL (trinh duyet quay ve, GET) +
 * IPN (MoMo goi ngam server-to-server, POST JSON).
 */
@Tag(name = "Payments", description = "Thanh toan: IPN tu cong thanh toan")
@Controller
public class MomoController {

    private static final Logger log = LoggerFactory.getLogger(MomoController.class);

    private final MomoService momoService;
    private final CheckoutService checkoutService;

    public MomoController(MomoService momoService, CheckoutService checkoutService) {
        this.momoService = momoService;
        this.checkoutService = checkoutService;
    }

    private User currentUser(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getUser();
        }
        return null;
    }

    @GetMapping("/payment/momo/return")
    public String momoReturn(@RequestParam Map<String, String> params) {
        String orderCode = resolveOrderCode(params.get("orderId"));
        if (orderCode == null || orderCode.isBlank()) {
            return "redirect:/cart";
        }
        if (!momoService.verifySignature(params)) {
            log.warn("MoMo return chu ky khong khop: orderId={}, resultCode={}, payType={}, transId={}, message={}",
                    params.get("orderId"), params.get("resultCode"), params.get("payType"),
                    params.get("transId"), params.get("message"));
            return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=invalid";
        }
        if ("0".equals(params.get("resultCode"))) {
            BigDecimal amount = parseMomoAmount(params.get("amount"));
            CheckoutService.VnpayConfirm result = checkoutService.confirmMomoPayment(
                    orderCode, amount, params.get("transId"));
            if (result == CheckoutService.VnpayConfirm.NOT_FOUND
                    || result == CheckoutService.VnpayConfirm.INVALID_AMOUNT) {
                return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=invalid";
            }
            return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=success";
        }
        return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=failed";
    }

    /**
     * MoMo goi ngam (server-to-server) de bao ket qua, body JSON
     */
    @Operation(summary = "IPN MoMo (cong thanh toan goi)", description = "CHI MoMo goi ngam (server-to-server). Khong goi tay tu Swagger: tra 200 kem resultCode trong body theo dac ta MoMo, khong phai ma HTTP loi.")
    @PostMapping("/payment/momo/ipn")
    @ResponseBody
    public Map<String, Object> momoIpn(@RequestBody Map<String, Object> body) {
        Map<String, String> params = new HashMap<>();
        if (body != null) {
            for (Map.Entry<String, Object> e : body.entrySet()) {
                params.put(e.getKey(), e.getValue() == null ? "" : String.valueOf(e.getValue()));
            }
        }
        if (!momoService.verifySignature(params)) {
            log.warn("MoMo IPN chu ky khong khop: orderId={}, resultCode={}, payType={}, transId={}",
                    params.get("orderId"), params.get("resultCode"), params.get("payType"),
                    params.get("transId"));
            return Map.of("resultCode", 1, "message", "Invalid signature");
        }
        if (!"0".equals(params.get("resultCode"))) {
            // Giao dich that bai/huy: khong cap nhat don, nhung IPN da nhan xong.
            return Map.of("resultCode", 0, "message", "Received");
        }
        BigDecimal amount = parseMomoAmount(params.get("amount"));
        CheckoutService.VnpayConfirm result = checkoutService.confirmMomoPayment(
                resolveOrderCode(params.get("orderId")), amount, params.get("transId"));
        return switch (result) {
            case SUCCESS, ALREADY_CONFIRMED -> Map.of("resultCode", 0, "message", "Confirm Success");
            case NOT_FOUND -> Map.of("resultCode", 1, "message", "Order not found");
            case INVALID_AMOUNT -> Map.of("resultCode", 1, "message", "Invalid amount");
        };
    }

    /**
     * Thanh toan lai 1 don MoMo chua tra
     */
    @GetMapping("/payment/momo/retry")
    public String momoRetry(Authentication auth, @RequestParam String orderCode) {
        User user = currentUser(auth);
        Orders order = checkoutService.findByCode(orderCode).orElse(null);
        if (order == null || user == null || !order.getUser().getId().equals(user.getId())) {
            return "redirect:/cart";
        }
        Payment payment = checkoutService.paymentOf(order.getId()).orElse(null);
        if (payment == null || payment.getPaymentMethod() != PaymentMethod.MOMO) {
            return "redirect:/checkout/success?orderCode=" + orderCode;
        }
        if (payment.getPaymentStatus() == PaymentStatus.PAID) {
            return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=success";
        }
        if (order.getTotalAmount() == null
                || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return "redirect:/checkout/success?orderCode=" + orderCode;
        }
        try {
            return "redirect:" + momoService.createPaymentUrl(order);
        } catch (IllegalStateException e) {
            log.warn("MoMo retry that bai cho don {}: {}", orderCode, e.getMessage());
            return "redirect:/checkout/success?orderCode=" + orderCode + "&momo=failed";
        }
    }

    private String resolveOrderCode(String momoOrderId) {
        if (momoOrderId == null) {
            return null;
        }
        int dash = momoOrderId.indexOf('-');
        return dash < 0 ? momoOrderId : momoOrderId.substring(0, dash);
    }

    private BigDecimal parseMomoAmount(String momoAmount) {
        if (momoAmount == null || momoAmount.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(momoAmount.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}
