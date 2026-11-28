package com.luminous.controller.shop;

import com.luminous.controller.account.AccountController;
import com.luminous.dto.CartLine;
import com.luminous.model.Address;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.User;
import com.luminous.model.Voucher;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.repository.address.AddressRepository;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.admin.ShopSettingsService;
import com.luminous.service.ai.AiOrderDraftService;
import com.luminous.service.payment.MomoService;
import com.luminous.service.payment.VnpayService;
import com.luminous.service.shop.CartService;
import com.luminous.service.shop.CheckoutService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Controller
public class CheckoutController {

    private static final Logger log = LoggerFactory.getLogger(CheckoutController.class);

    /** Cac khung gio giao khach duoc chon (luu vao dau Orders.note). */
    private static final List<String> DELIVERY_SLOTS = List.of(
            "Giờ hành chính (08:00–17:00)",
            "Buổi sáng (08:00–12:00)",
            "Buổi chiều (13:00–17:00)",
            "Buổi tối (18:00–20:00)");

    private final CheckoutService checkoutService;
    private final CartService cartService;
    private final AddressRepository addresses;
    private final ShopSettingsService settings;
    private final VnpayService vnpayService;
    private final MomoService momoService;
    private final AiOrderDraftService draftService;

    public CheckoutController(CheckoutService checkoutService,
                              CartService cartService,
                              AddressRepository addresses,
                              ShopSettingsService settings,
                              VnpayService vnpayService,
                              MomoService momoService,
                              AiOrderDraftService draftService) {
        this.checkoutService = checkoutService;
        this.cartService = cartService;
        this.addresses = addresses;
        this.settings = settings;
        this.vnpayService = vnpayService;
        this.momoService = momoService;
        this.draftService = draftService;
    }

    /** Lay User dang dang nhap (giong CartController). */
    private User currentUser(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getUser();
        }
        return null;
    }

    @GetMapping("/checkout")
    public String view(Authentication auth, HttpSession session,
                       @RequestParam(required = false) List<Integer> selectedVariantIds,
                       @RequestParam(required = false) Integer addressId,
                       @RequestParam(required = false) Long draftId,
                       Model model) {
        User user = currentUser(auth);
        if (user == null) {
            return "redirect:/login";
        }
        // Khach vang lai vua dang nhap sau khi bam Dat hang o chat AI: chuyen
        // gio tam trong session vao gio tai khoan truoc khi doc dong hang.
        cartService.mergeGuestCart(user, session);
        List<CartLine> lines;
        List<Integer> selectedIds = selectedVariantIds;
        if (draftId != null) {
            // Don nhap AI: doc thang cac dong cua don nhap, khong dung gio hang.
            AiOrderDraftService.DraftView draft;
            try {
                draft = draftService.loadForCheckout(draftId, user, session);
            } catch (IllegalArgumentException e) {
                return "redirect:/cart";
            }
            lines = draftService.draftLines(draft);
            if (lines.isEmpty()) {
                return "redirect:/cart";
            }
            selectedIds = lines.stream()
                    .map(l -> l.card().getVariant().getId())
                    .toList();
        } else {
            lines = checkoutService.selectedLines(user, selectedVariantIds);
            if (lines.isEmpty()) {
                return "redirect:/cart";
            }
        }

        // Ma giam gia mang tu gio sang, phai hop le voi chinh cac dong duoc chon.
        String code = (String) session.getAttribute(CartService.SESSION_VOUCHER_CODE);
        Voucher applied = null;
        String voucherError = null;
        if (code != null && !code.isBlank()) {
            applied = cartService.findVoucherByCode(code).orElse(null);
            if (applied == null) {
                session.removeAttribute(CartService.SESSION_VOUCHER_CODE);
            } else {
                voucherError = cartService.validateVoucher(applied, lines, LocalDateTime.now());
                if (voucherError != null) {
                    applied = null;
                }
            }
        }

        CartService.Totals totals = cartService.totals(lines, applied);
        BigDecimal afterDiscount = totals.total().add(checkoutService.shippingFee());
        int balance = user.getPointBalance() == null ? 0 : user.getPointBalance();
        int pointsMax = Math.min(balance, afterDiscount.intValue());

        List<Address> myAddresses = addresses.findByUserIdOrderByIsDefaultDescIdAsc(user.getId());
        Integer selectedAddressId = addressId;
        if (selectedAddressId == null && !myAddresses.isEmpty()) {
            selectedAddressId = myAddresses.get(0).getId();
        }

        model.addAttribute("lines", lines);
        model.addAttribute("selectedVariantIds", selectedIds);
        model.addAttribute("draftId", draftId);
        model.addAttribute("addresses", myAddresses);
        model.addAttribute("selectedAddressId", selectedAddressId);
        model.addAttribute("deliverySlots", DELIVERY_SLOTS);
        model.addAttribute("appliedVoucher", applied);
        model.addAttribute("voucherError", voucherError);
        model.addAttribute("subtotalText", CartLine.formatVnd(totals.subtotal()));
        model.addAttribute("discountText", CartLine.formatVnd(totals.discount()));
        model.addAttribute("shippingText", CartLine.formatVnd(checkoutService.shippingFee()));
        model.addAttribute("totalText", CartLine.formatVnd(afterDiscount));
        model.addAttribute("totalValue", afterDiscount);
        // Khoa chong trung: sinh moi moi lan mo trang; bam Dat hang 2 lan
        // (double-click / F5) cung chi tao 1 don.
        model.addAttribute("idempotencyKey", UUID.randomUUID().toString());
        model.addAttribute("pointBalance", balance);
        model.addAttribute("pointsMax", pointsMax);
        model.addAttribute("vnpayEnabled", vnpayService.isConfigured());
        model.addAttribute("momoEnabled", momoService.isConfigured());
        return "checkout/checkout";
    }

    @PostMapping("/checkout/submit")
    public String submit(Authentication auth, HttpSession session, HttpServletRequest request,
                         @RequestParam(defaultValue = "place") String action,
                         @RequestParam(required = false) List<Integer> selectedVariantIds,
                         @RequestParam(required = false) Integer addressId,
                         @RequestParam(required = false) Long draftId,
                         @RequestParam(required = false) String deliverySlot,
                         @RequestParam(required = false) String note,
                         @RequestParam(defaultValue = "0") int usePoints,
                         @RequestParam(required = false) String paymentMethod,
                         @RequestParam(required = false) String voucherCode,
                         @RequestParam(required = false) String idempotencyKey,
                         @RequestParam(required = false) BigDecimal expectedTotal,
                         @RequestParam(required = false) String recipientName,
                         @RequestParam(required = false) String phone,
                         @RequestParam(required = false) String province,
                         @RequestParam(required = false) String ward,
                         @RequestParam(required = false) String detailAddress,
                         @RequestParam(defaultValue = "false") boolean isDefault,
                         RedirectAttributes redirect) {
        User user = currentUser(auth);
        if (user == null) {
            return "redirect:/login";
        }
        // Don nhap het han giua chung (mo trang checkout lau qua 30 phut):
        // bao loi roi ve gio hang thay vi tao don tu don nhap het han.
        if (draftId != null) {
            try {
                draftService.loadForCheckout(draftId, user, session);
            } catch (IllegalArgumentException e) {
                redirect.addFlashAttribute("checkoutError", e.getMessage());
                return "redirect:/cart";
            }
        }
        String back = backToCheckout(selectedVariantIds, null, draftId);

        switch (action) {
            case "apply-voucher" -> {
                List<CartLine> lines = resolveLines(user, session, selectedVariantIds, draftId);
                if (voucherCode == null || voucherCode.isBlank()) {
                    redirect.addFlashAttribute("voucherApplyError", "Bạn chưa nhập mã giảm giá.");
                } else {
                    Voucher v = cartService.findVoucherByCode(voucherCode.trim()).orElse(null);
                    if (v == null) {
                        redirect.addFlashAttribute("voucherApplyError", "Mã giảm giá không tồn tại.");
                    } else {
                        String reason = cartService.validateVoucher(v, lines, LocalDateTime.now());
                        if (reason != null) {
                            redirect.addFlashAttribute("voucherApplyError", reason);
                        } else {
                            session.setAttribute(CartService.SESSION_VOUCHER_CODE, v.getVoucherCode());
                        }
                    }
                    redirect.addFlashAttribute("voucherCode", voucherCode.trim());
                }
                return "redirect:/checkout" + back;
            }
            case "remove-voucher" -> {
                session.removeAttribute(CartService.SESSION_VOUCHER_CODE);
                return "redirect:/checkout" + back;
            }
            case "add-address" -> {
                if (isBlank(recipientName) || isBlank(phone) || isBlank(province)
                        || isBlank(ward) || isBlank(detailAddress)) {
                    redirect.addFlashAttribute("checkoutError", "Bạn cần nhập đủ họ tên, số điện thoại và địa chỉ.");
                    return "redirect:/checkout" + back;
                }
                List<Address> mine = addresses.findByUserIdOrderByIsDefaultDescIdAsc(user.getId());
                if (mine.isEmpty()) {
                    isDefault = true;
                }
                if (isDefault) {
                    for (Address old : mine) {
                        if (Boolean.TRUE.equals(old.getIsDefault())) {
                            old.setIsDefault(false);
                            addresses.save(old);
                        }
                    }
                }
                Address a = new Address();
                a.setUser(user);
                a.setRecipientName(recipientName.trim());
                a.setPhone(phone.trim());
                a.setProvince(province.trim());
                // Tu 01/07/2025 khong con cap huyen: luu chuoi rong (cot district
                // trong DB la NOT NULL nen khong de null duoc); fullAddress()
                // bo qua phan rong nen dia chi hien ra van sach.
                a.setDistrict("");
                a.setWard(ward.trim());
                a.setDetailAddress(detailAddress.trim());
                a.setIsDefault(isDefault);
                a = addresses.save(a);
                return "redirect:/checkout" + backToCheckout(selectedVariantIds, a.getId(), draftId);
            }
            case "edit-address" -> {
                Address target = addressId == null ? null
                        : addresses.findByIdAndUserId(addressId, user.getId()).orElse(null);
                if (target == null) {
                    redirect.addFlashAttribute("checkoutError", "Không tìm thấy địa chỉ cần sửa.");
                    return "redirect:/checkout" + back;
                }
                if (isBlank(recipientName) || isBlank(phone) || isBlank(province)
                        || isBlank(ward) || isBlank(detailAddress)) {
                    redirect.addFlashAttribute("checkoutError", "Bạn cần nhập đủ họ tên, số điện thoại và địa chỉ.");
                    return "redirect:/checkout" + back;
                }
                List<Address> mine = addresses.findByUserIdOrderByIsDefaultDescIdAsc(user.getId());
                if (mine.size() == 1) {
                    isDefault = true;
                }
                if (isDefault) {
                    for (Address old : mine) {
                        if (!old.getId().equals(target.getId()) && Boolean.TRUE.equals(old.getIsDefault())) {
                            old.setIsDefault(false);
                            addresses.save(old);
                        }
                    }
                }
                target.setRecipientName(recipientName.trim());
                target.setPhone(phone.trim());
                target.setProvince(province.trim());
                target.setDistrict("");
                target.setWard(ward.trim());
                target.setDetailAddress(detailAddress.trim());
                target.setIsDefault(isDefault);
                addresses.save(target);
                return "redirect:/checkout" + backToCheckout(selectedVariantIds, target.getId(), draftId);
            }
            case "delete-address" -> {
                Address target = addressId == null ? null
                        : addresses.findByIdAndUserId(addressId, user.getId()).orElse(null);
                if (target != null) {
                    boolean wasDefault = Boolean.TRUE.equals(target.getIsDefault());
                    addresses.delete(target);
                    if (wasDefault) {
                        List<Address> remaining = addresses.findByUserIdOrderByIsDefaultDescIdAsc(user.getId());
                        if (!remaining.isEmpty() && !Boolean.TRUE.equals(remaining.get(0).getIsDefault())) {
                            remaining.get(0).setIsDefault(true);
                            addresses.save(remaining.get(0));
                        }
                    }
                }
                return "redirect:/checkout" + back;
            }
            default -> {
                // Dat hang (action=place).
            }
        }

        PaymentMethod method = PaymentMethod.from(paymentMethod);
        boolean allowed = (method == PaymentMethod.COD && settings.paymentCodEnabled())
                || (method == PaymentMethod.BANK_TRANSFER && settings.paymentBankingEnabled())
                || (method == PaymentMethod.VNPAY && vnpayService.isConfigured())
                || (method == PaymentMethod.MOMO && momoService.isConfigured());
        if (!allowed) {
            redirect.addFlashAttribute("checkoutError",
                    "Phương thức thanh toán này hiện không được cửa hàng hỗ trợ.");
            return "redirect:/checkout" + back;
        }

        if (method == PaymentMethod.MOMO && expectedTotal != null
                && expectedTotal.compareTo(BigDecimal.ZERO) > 0
                && expectedTotal.compareTo(BigDecimal.valueOf(1000)) < 0) {
            redirect.addFlashAttribute("checkoutError",
                    "Đơn dưới 1.000đ không thanh toán được bằng Ví MoMo, vui lòng chọn phương thức khác.");
            return "redirect:/checkout" + back;
        }

        String code = (String) session.getAttribute(CartService.SESSION_VOUCHER_CODE);
        CheckoutService.PlacedOrder placed;
        try {
            placed = draftId != null
                    ? checkoutService.placeOrderFromDraft(user, draftId, session, addressId,
                            deliverySlot, note, usePoints, method, code, idempotencyKey, expectedTotal)
                    : checkoutService.placeOrder(user, selectedVariantIds, addressId,
                            deliverySlot, note, usePoints, method, code, idempotencyKey, expectedTotal);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("checkoutError", e.getMessage());
            return "redirect:/checkout" + back;
        }
        session.removeAttribute(CartService.SESSION_VOUCHER_CODE);

        if (method == PaymentMethod.BANK_TRANSFER) {
            // Don 0đ (diem tru het) thi khong can chuyen khoan: ve success luon.
            if (placed.total() == null || placed.total().compareTo(BigDecimal.ZERO) <= 0) {
                return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
            }
            return "redirect:/payment/vietqr?orderCode=" + placed.order().getOrderCode();
        }

        if (method == PaymentMethod.VNPAY) {
            if (placed.total() == null || placed.total().compareTo(BigDecimal.ZERO) <= 0) {
                return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
            }
            try {
                String payUrl = vnpayService.createPaymentUrl(placed.order(),
                        VnpayService.clientIp(request), null);
                return "redirect:" + payUrl;
            } catch (IllegalStateException e) {
                // Khoa chua cau hinh: don da tao (PENDING), khach bam
                // "Thanh toan lai" o trang success khi nao co khoa.
                return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
            }
        }

        if (method == PaymentMethod.MOMO) {
            if (placed.total() == null || placed.total().compareTo(BigDecimal.ZERO) <= 0) {
                return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
            }
            // MoMo: goi API tao thanh toan truoc de lay payUrl roi moi redirect
            // (khac VNPay: tu tao URL bang GET, khong can goi API).
            try {
                String payUrl = momoService.createPaymentUrl(placed.order());
                return "redirect:" + payUrl;
            } catch (IllegalStateException e) {
                // Khoa chua cau hinh / MoMo tu choi / goi API loi: don da tao
                // (PENDING), khach bam "Thanh toan lai" o trang success sau.
                // Ghi ly do ra log de biet chinh xac vi sao.
                log.warn("MoMo tao thanh toan that bai cho don {}: {}",
                        placed.order().getOrderCode(), e.getMessage());
                return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
            }
        }
        return "redirect:/checkout/success?orderCode=" + placed.order().getOrderCode();
    }

    /** Trang xac nhan sau khi dat hang. Tham so vnpay/momo do cong thanh toan gui kem. */
    @GetMapping("/checkout/success")
    public String success(Authentication auth, @RequestParam String orderCode,
                          @RequestParam(required = false) String vnpay,
                          @RequestParam(required = false) String momo, Model model) {
        User user = currentUser(auth);
        Orders order = checkoutService.findByCode(orderCode).orElse(null);
        if (order == null || user == null || !order.getUser().getId().equals(user.getId())) {
            return "redirect:/cart";
        }
        Payment payment = checkoutService.paymentOf(order.getId()).orElse(null);
        boolean paid = payment != null && payment.getPaymentStatus() == PaymentStatus.PAID;
        String message;
        if (paid) {
            message = ("success".equals(momo) || "success".equals(vnpay))
                    ? "Thanh toán thành công. Cảm ơn bạn đã mua hàng tại LUMINOUS!" : null;
        } else {
            message = switch (momo == null ? "" : momo) {
                case "success" -> "Thanh toán thành công. Cảm ơn bạn đã mua hàng tại LUMINOUS!";
                case "failed" -> "Thanh toán chưa thành công. Đơn vẫn ở trạng thái chờ thanh toán,"
                        + " bạn có thể thử lại bằng nút bên dưới.";
                case "invalid" -> "Không xác minh được kết quả trả về từ MoMo."
                        + " Đơn vẫn ở trạng thái chờ thanh toán.";
                default -> switch (vnpay == null ? "" : vnpay) {
                    case "success" -> "Thanh toán thành công. Cảm ơn bạn đã mua hàng tại LUMINOUS!";
                    case "failed" -> "Thanh toán chưa thành công. Đơn vẫn ở trạng thái chờ thanh toán,"
                            + " bạn có thể thử lại bằng nút bên dưới.";
                    case "invalid" -> "Không xác minh được kết quả trả về từ VNPay."
                            + " Đơn vẫn ở trạng thái chờ thanh toán.";
                    default -> null;
                };
            };
        }
        fillSuccessModel(order, message, model);
        return "checkout/success";
    }

    /** Model chung cho trang xac nhan. */
    public void fillSuccessModel(Orders order, String message, Model model) {
        Payment payment = checkoutService.paymentOf(order.getId()).orElse(null);
        model.addAttribute("order", order);
        model.addAttribute("details", checkoutService.detailsOf(order.getId()));
        model.addAttribute("payment", payment);
        // Nhan trang thai khop voi tab Don mua (PENDING chua tra thi ghi
        // "Cho thanh toan", khong phai "Cho xac nhan" nhu OrderStatus.label()).
        model.addAttribute("statusLabel", AccountController.displayStatusLabel(order, payment));
        model.addAttribute("paid", payment != null && payment.getPaymentStatus() == PaymentStatus.PAID);
        model.addAttribute("message", message);
        model.addAttribute("orderCode", order.getOrderCode());

        //don chua tra thi cho thanh toan lai
        model.addAttribute("canRetryVnpay", payment != null
                && payment.getPaymentMethod() == PaymentMethod.VNPAY
                && payment.getPaymentStatus() == PaymentStatus.PENDING);
        model.addAttribute("canRetryMomo", payment != null
                && payment.getPaymentMethod() == PaymentMethod.MOMO
                && payment.getPaymentStatus() == PaymentStatus.PENDING);
        model.addAttribute("canPayVietqr", payment != null
                && payment.getPaymentMethod() == PaymentMethod.BANK_TRANSFER
                && payment.getPaymentStatus() == PaymentStatus.PENDING);
    }

    /** Dong hang de tinh voucher/tong tien: don nhap thi lay tu don nhap, khong thi lay tu gio hang. */
    private List<CartLine> resolveLines(User user, HttpSession session,
                                        List<Integer> selectedVariantIds, Long draftId) {
        if (draftId != null) {
            AiOrderDraftService.DraftView draft = draftService.loadForCheckout(draftId, user, session);
            return draftService.draftLines(draft);
        }
        return checkoutService.selectedLines(user, selectedVariantIds);
    }

    private String backToCheckout(List<Integer> selectedVariantIds, Integer addressId, Long draftId) {
        List<String> params = new ArrayList<>();
        if (selectedVariantIds != null) {
            for (Integer id : selectedVariantIds) {
                params.add("selectedVariantIds=" + id);
            }
        }
        if (draftId != null) {
            params.add("draftId=" + draftId);
        }
        if (addressId != null) {
            params.add("addressId=" + addressId);
        }
        return params.isEmpty() ? "" : "?" + String.join("&", params);
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
