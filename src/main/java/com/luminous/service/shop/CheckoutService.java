package com.luminous.service.shop;

import com.luminous.dto.CartLine;
import com.luminous.model.Address;
import com.luminous.model.Cart;
import com.luminous.model.OrderDetail;
import com.luminous.model.OrderVoucher;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.PointTransaction;
import com.luminous.model.ProductVariant;
import com.luminous.model.User;
import com.luminous.model.Voucher;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.repository.UserRepository;
import com.luminous.repository.address.AddressRepository;
import com.luminous.repository.cart.CartItemRepository;
import com.luminous.repository.cart.CartRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.OrderVoucherRepository;
import com.luminous.repository.order.PaymentRepository;
import com.luminous.repository.order.PointTransactionRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.service.admin.ShopSettingsService;
import com.luminous.service.ai.AiOrderDraftService;
import com.luminous.service.flashsale.FlashSaleService;
import com.luminous.service.notification.NotificationService;
import com.luminous.service.product.ProductCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;


@Service
@Transactional
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    /** Phi van chuyen co dinh cho moi don (chua co bang phi theo khu vuc). */
    public static final BigDecimal SHIPPING_FEE = new BigDecimal("30000");

    private final CartService cartService;
    private final CartRepository carts;
    private final CartItemRepository cartItems;
    private final ProductVariantRepository variants;
    private final AddressRepository addresses;
    private final OrderRepository orders;
    private final OrderDetailRepository orderDetails;
    private final PaymentRepository payments;
    private final OrderVoucherRepository orderVouchers;
    private final PointTransactionRepository pointTransactions;
    private final VoucherRepository vouchers;
    private final UserRepository users;
    private final NotificationService notifications;
    private final IdempotencyService idempotency;
    private final ProductCacheService productCache;
    private final FlashSaleService flashSales;
    private final ShopSettingsService settings;
    private final AiOrderDraftService draftService;
    private final OrderConfirmationMailService orderMail;

    public CheckoutService(CartService cartService,
                           CartRepository carts,
                           CartItemRepository cartItems,
                           ProductVariantRepository variants,
                           AddressRepository addresses,
                           OrderRepository orders,
                           OrderDetailRepository orderDetails,
                           PaymentRepository payments,
                           OrderVoucherRepository orderVouchers,
                           PointTransactionRepository pointTransactions,
                           VoucherRepository vouchers,
                           UserRepository users,
                           NotificationService notifications,
                           IdempotencyService idempotency,
                           ProductCacheService productCache,
                           FlashSaleService flashSales,
                           ShopSettingsService settings,
                           AiOrderDraftService draftService,
                           OrderConfirmationMailService orderMail) {
        this.cartService = cartService;
        this.carts = carts;
        this.cartItems = cartItems;
        this.variants = variants;
        this.addresses = addresses;
        this.orders = orders;
        this.orderDetails = orderDetails;
        this.payments = payments;
        this.orderVouchers = orderVouchers;
        this.pointTransactions = pointTransactions;
        this.vouchers = vouchers;
        this.users = users;
        this.notifications = notifications;
        this.idempotency = idempotency;
        this.productCache = productCache;
        this.flashSales = flashSales;
        this.settings = settings;
        this.draftService = draftService;
        this.orderMail = orderMail;
    }

    /** Phi van chuyen lay tu Cai dat > Van chuyen (mac dinh 30.000đ). */
    public BigDecimal shippingFee() {
        return settings.shippingFee();
    }

    /** Ket qua dat hang: don vua tao + cac dong da dat + tong tien phai tra. */
    public record PlacedOrder(Orders order, List<CartLine> lines, BigDecimal total) {
    }

    /** Cac dong duoc chon de dat hang (chi dong con hang). */
    @Transactional(readOnly = true)
    public List<CartLine> selectedLines(User user, List<Integer> selectedVariantIds) {
        if (user == null || selectedVariantIds == null || selectedVariantIds.isEmpty()) {
            return List.of();
        }
        return cartService.lines(user).stream()
                .filter(l -> l.available()
                        && l.card().variantId() != null
                        && selectedVariantIds.contains(l.card().variantId()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Optional<Orders> findByCode(String orderCode) {
        return orders.findByOrderCode(orderCode);
    }

    @Transactional(readOnly = true)
    public List<OrderDetail> detailsOf(Integer orderId) {
        return orderDetails.findByOrderIdOrderByIdAsc(orderId);
    }

    @Transactional(readOnly = true)
    public Optional<Payment> paymentOf(Integer orderId) {
        return payments.findTopByOrderIdOrderByIdDesc(orderId);
    }

    /** Ket qua xac nhan thanh toan VNPay (Return URL + IPN dung chung). */
    public enum VnpayConfirm {
        SUCCESS, ALREADY_CONFIRMED, NOT_FOUND, INVALID_AMOUNT
    }

    /**
     * Xac nhan 1 don da tra qua VNPay: chi doi Payment PENDING -> PAID
     * (ghi paidAt + ma giao dich VNPay), trang thai don PENDING giu nguyen
     * cho shop xac nhan giao hang. Goi lap lai (IPN goi 2 lan, Return goi
     * sau IPN) chi tra ve ALREADY_CONFIRMED, khong doi DB lan 2.
     */
    public VnpayConfirm confirmVnpayPayment(String orderCode, BigDecimal amount,
                                            String transactionNo) {
        if (orderCode == null || orderCode.isBlank()) {
            return VnpayConfirm.NOT_FOUND;
        }
        Orders order = orders.findByOrderCode(orderCode).orElse(null);
        if (order == null) {
            return VnpayConfirm.NOT_FOUND;
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return VnpayConfirm.NOT_FOUND;
        }
        Payment payment = payments.findTopByOrderIdOrderByIdDesc(order.getId()).orElse(null);
        if (payment == null) {
            return VnpayConfirm.NOT_FOUND;
        }
        if (payment.getPaymentStatus() == PaymentStatus.PAID) {
            return VnpayConfirm.ALREADY_CONFIRMED;
        }
        if (amount == null || amount.compareTo(payment.getAmount()) != 0) {
            return VnpayConfirm.INVALID_AMOUNT;
        }
        payment.setPaymentStatus(PaymentStatus.PAID);
        payment.setPaidAt(LocalDateTime.now());
        payment.setTransactionCode(transactionNo);
        payments.save(payment);
        return VnpayConfirm.SUCCESS;
    }

     //Xac nhan 1 don da tra qua MoMo
    public VnpayConfirm confirmMomoPayment(String orderCode, BigDecimal amount, String transId) {
        return confirmVnpayPayment(orderCode, amount, transId);
    }

    // Ket qua xac nhan admin da nhan tien chuyen khoan (VietQR).
    public enum BankTransferConfirm {
        SUCCESS, ALREADY_CONFIRMED, NOT_FOUND
    }


     //Admin xac nhan da nhan tien chuyen khoan
    public BankTransferConfirm confirmBankTransferPayment(Integer orderId) {
        if (orderId == null) {
            return BankTransferConfirm.NOT_FOUND;
        }
        Orders order = orders.findById(orderId).orElse(null);
        if (order == null || order.getStatus() == OrderStatus.CANCELLED) {
            return BankTransferConfirm.NOT_FOUND;
        }
        Payment payment = payments.findTopByOrderIdOrderByIdDesc(orderId).orElse(null);
        if (payment == null || payment.getPaymentMethod() != PaymentMethod.BANK_TRANSFER) {
            return BankTransferConfirm.NOT_FOUND;
        }
        if (payment.getPaymentStatus() == PaymentStatus.PAID) {
            return BankTransferConfirm.ALREADY_CONFIRMED;
        }
        payment.setPaymentStatus(PaymentStatus.PAID);
        payment.setPaidAt(LocalDateTime.now());
        if (payment.getTransactionCode() == null || payment.getTransactionCode().isBlank()) {
            payment.setTransactionCode("VIETQR_MANUAL");
        }
        payments.save(payment);
        return BankTransferConfirm.SUCCESS;
    }

    // Don da duoc khach bao chuyen khoan hay chua: xem cot vietqr_claimed_at.
    public static boolean isVietqrClaimed(Orders order) {
        return order != null && order.getVietqrClaimedAt() != null;
    }

    //Moc thoi gian khach bao chuyen khoan (dd/MM/yyyy HH:mm) */
    public static String vietqrClaimedAt(Orders order) {
        if (order == null || order.getVietqrClaimedAt() == null) {
            return null;
        }
        return order.getVietqrClaimedAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
    }

    /**
     * Khach bam "Tôi đã chuyển khoản": ghi dau vao ghi chu don (admin thay
     * duoc o trang chi tiet) + luu ma giao dich ngan hang neu khach nhap.
     * Khong doi trang thai thanh toan: chi admin xac nhan moi chuyen PAID.
     */
    public boolean markVietqrClaimed(String orderCode, Integer userId, String bankRef) {
        if (orderCode == null || orderCode.isBlank() || userId == null) {
            return false;
        }
        Orders order = orders.findByOrderCode(orderCode).orElse(null);
        if (order == null || order.getUser() == null || !order.getUser().getId().equals(userId)) {
            return false;
        }
        Payment payment = payments.findTopByOrderIdOrderByIdDesc(order.getId()).orElse(null);
        if (payment == null || payment.getPaymentMethod() != PaymentMethod.BANK_TRANSFER
                || payment.getPaymentStatus() == PaymentStatus.PAID) {
            return false;
        }
        if (!isVietqrClaimed(order)) {
            order.setVietqrClaimedAt(LocalDateTime.now());
            orders.save(order);
            // Bao admin kiem tra tien vao tai khoan roi xac nhan (trang Thong bao admin).
            notifications.notifyShopEvent("ORDER",
                    "Khách đã báo chuyển khoản — " + orderCode,
                    "Đơn " + orderCode + " (" + com.luminous.dto.Vnd.format(payment.getAmount())
                            + "): khách đã bấm \"Tôi đã chuyển khoản\". Kiểm tra tiền vào tài khoản rồi xác nhận.",
                    "/admin/orders/" + order.getId());
        }
        if (bankRef != null && !bankRef.isBlank()) {
            payment.setTransactionCode(bankRef.trim());
            payments.save(payment);
        }
        return true;
    }

    /**
     * Dat hang cho cac dong duoc chon. Tao don o trang thai PENDING + ban ghi
     * thanh toan PENDING; tru kho, tru diem, ghi voucher, xoa khoi gio.
     * Dong thoi: tru kho / luot voucher / diem bang UPDATE nguyen tu (khong
     * doc-sua-ghi); khoa chong trung ngan tao 2 don; gia chot o trang
     * checkout duoc kiem tra lai truoc khi tao don.
     *
     * @param idempotencyKey khoa chong trung do trang checkout sinh (null = khong chan)
     * @param expectedTotal tong truoc khi tru diem ma khach thay o trang checkout
     *                      (tam tinh - giam gia + phi ship); null = khong kiem tra
     */
    public PlacedOrder placeOrder(User user, List<Integer> selectedVariantIds,
                                  Integer addressId, String deliverySlot, String note,
                                  int usePoints, PaymentMethod method, String voucherCode,
                                  String idempotencyKey, BigDecimal expectedTotal) {
        if (user == null) {
            throw new IllegalArgumentException("Bạn cần đăng nhập để đặt hàng.");
        }
        if (selectedVariantIds == null || selectedVariantIds.isEmpty()) {
            throw new IllegalArgumentException("Bạn chưa chọn sản phẩm nào để đặt hàng.");
        }
        if (method == null) {
            throw new IllegalArgumentException("Bạn chưa chọn phương thức thanh toán.");
        }
        List<CartLine> selected = selectedLines(user, selectedVariantIds);
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("Các sản phẩm đã chọn không còn trong giỏ hàng.");
        }
        return placeOrderLines(user, selected, addressId, deliverySlot, note,
                usePoints, method, voucherCode, idempotencyKey, expectedTotal, true);
    }

    /**
     * Dat hang tu don nhap AI: don tao thang tu cac dong cua don nhap, khong
     * doc gio hang va khong xoa gio hang. Don nhap het han hoac da dung roi
     * thi bao loi; dat xong moi danh dau don nhap da dung.
     */
    public PlacedOrder placeOrderFromDraft(User user, Long draftId, jakarta.servlet.http.HttpSession session,
                                           Integer addressId, String deliverySlot, String note,
                                           int usePoints, PaymentMethod method, String voucherCode,
                                           String idempotencyKey, BigDecimal expectedTotal) {
        if (user == null) {
            throw new IllegalArgumentException("Bạn cần đăng nhập để đặt hàng.");
        }
        if (method == null) {
            throw new IllegalArgumentException("Bạn chưa chọn phương thức thanh toán.");
        }
        AiOrderDraftService.DraftView draft = draftService.loadForCheckout(draftId, user, session);
        List<CartLine> lines = draftService.draftLines(draft);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Các sản phẩm trong đơn nháp không còn hàng để đặt.");
        }
        PlacedOrder placed = placeOrderLines(user, lines, addressId, deliverySlot, note,
                usePoints, method, voucherCode, idempotencyKey, expectedTotal, false);
        draftService.markConfirmed(draftId, user, session);
        return placed;
    }

    /**
     * Phan chung cua 2 luong dat hang (tu gio hang va tu don nhap): kiem tra
     * kho/voucher/diem, tru kho, tao don, tru diem. clearCart=true thi xoa cac
     * mon da dat khoi gio hang (chi luong gio hang).
     */
    private PlacedOrder placeOrderLines(User user, List<CartLine> selected,
                                        Integer addressId, String deliverySlot, String note,
                                        int usePoints, PaymentMethod method, String voucherCode,
                                        String idempotencyKey, BigDecimal expectedTotal,
                                        boolean clearCart) {
        // Dia chi phai la cua chinh khach nay.
        Address address = addresses.findByIdAndUserId(addressId, user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Địa chỉ giao hàng không hợp lệ."));

        // Kiem tra lai kho ngay luc dat (kho co the doi tu luc xem gio).
        // Chi la kiem tra som de bao loi dep; quyet dinh that nam o UPDATE
        // nguyen tu phia duoi (decrementStock).
        for (CartLine line : selected) {
            if (!line.available()) {
                throw new IllegalArgumentException("Sản phẩm " + line.card().name() + " đã hết hàng.");
            }
            int stock = line.card().stockQuantity() == null ? 0 : line.card().stockQuantity();
            if (stock < line.quantity()) {
                throw new IllegalArgumentException("Sản phẩm " + line.card().name()
                        + " chỉ còn " + stock + " sản phẩm trong kho.");
            }
        }

        for (CartLine line : selected) {
            Integer variantId = line.card().variantId();
            flashSales.flashPrice(variantId).ifPresent(flash -> {
                if (flash.maxPerCustomer() != null) {
                    long bought = flashSales.boughtByUser(user.getId(), variantId,
                            flashSales.getOrThrow(flash.saleId()));
                    if (bought + line.quantity() > flash.maxPerCustomer()) {
                        throw new IllegalArgumentException("Sản phẩm " + line.card().name()
                                + " trong Flash Sale chỉ được mua tối đa " + flash.maxPerCustomer()
                                + " sản phẩm/khách (bạn đã mua " + bought + " sản phẩm).");
                    }
                }
            });
        }

        // Voucher (neu co) phai hop le voi chinh cac dong duoc chon.
        Voucher applied = null;
        if (voucherCode != null && !voucherCode.isBlank()) {
            applied = cartService.findVoucherByCode(voucherCode.trim()).orElse(null);
            if (applied == null) {
                throw new IllegalArgumentException("Mã giảm giá không tồn tại.");
            }
            String reason = cartService.validateVoucher(applied, selected, LocalDateTime.now());
            if (reason != null) {
                throw new IllegalArgumentException(reason);
            }
        }

        // Tong tien: tam tinh - giam gia + phi ship - diem (1 diem = 1đ).
        CartService.Totals totals = cartService.totals(selected, applied);
        BigDecimal afterDiscount = totals.total().add(shippingFee());
        int balance = user.getPointBalance() == null ? 0 : user.getPointBalance();
        int maxPoints = Math.min(balance, afterDiscount.intValue());
        int pointsUsed = Math.max(0, Math.min(usePoints, maxPoints));
        BigDecimal total = afterDiscount.subtract(BigDecimal.valueOf(pointsUsed));
        if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        // Gia chot: tong truoc khi tru diem phai khop voi tong khach thay luc
        // mo trang checkout; admin doi gia giua chung -> dung lai, bao khach
        // kiem tra lai gio thay vi lang le tinh gia moi.
        if (expectedTotal != null && afterDiscount.compareTo(expectedTotal) != 0) {
            throw new IllegalArgumentException("Giá sản phẩm đã thay đổi, vui lòng kiểm tra lại trước khi đặt.");
        }

        // Chong trung: giu khoa truoc khi tao don. Request lap lai cung khoa
        // thi tra ve don da tao, khong tao don moi, khong tru kho lan 2.
        String orderCode = newOrderCode();
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            if (!idempotency.claim(idempotencyKey, user.getId(), orderCode)) {
                PlacedOrder existing = findPlacedOrder(idempotencyKey, user.getId());
                if (existing != null) {
                    return existing;
                }
                // Khoa mo coi (lan truoc giu khoa roi that bai truoc khi tao
                // don): xoa khoa cu roi giu lai de khach dat lai binh thuong.
                idempotency.deleteStale(idempotencyKey, user.getId());
                // Sinh ma moi: ma cu co the vua trung voi don cua khach khac
                // (trung ma thi claim that bai) nen claim lai phai dung ma moi.
                orderCode = newOrderCode();
                if (!idempotency.claim(idempotencyKey, user.getId(), orderCode)) {
                    throw new IllegalArgumentException("Đơn hàng đang được xử lý, vui lòng thử lại sau.");
                }
            }
        }

        // Tru kho nguyen tu theo tung dong: 0 dong bi anh huong = vua het
        // hang (nguoi khac mua truoc). Cung transaction nen that bai o day
        // se rollback ca don + voucher + diem.
        for (CartLine line : selected) {
            Integer variantId = line.card().variantId();
            if (variants.decrementStock(variantId, line.quantity()) == 0) {
                int left = variants.findById(variantId)
                        .map(x -> x.getStockQuantity() == null ? 0 : x.getStockQuantity())
                        .orElse(0);
                throw new IllegalArgumentException("Sản phẩm " + line.card().name()
                        + " chỉ còn " + left + " sản phẩm trong kho.");
            }
        }

        // Tang luot dung voucher nguyen tu: 0 dong = ma vua het luot.
        if (applied != null && vouchers.incrementUsedCount(applied.getId()) == 0) {
            throw new IllegalArgumentException("Mã giảm giá đã hết lượt sử dụng.");
        }

        // Tru diem nguyen tu: 0 dong = diem vua khong du (bi dung o don khac).
        int balanceAfter = balance - pointsUsed;
        if (pointsUsed > 0 && users.deductPoints(user.getId(), pointsUsed) == 0) {
            throw new IllegalArgumentException("Số điểm không đủ.");
        }

        // Gio giao ghi vao dau note (Orders khong co cot gio giao rieng).
        String fullNote = buildNote(deliverySlot, note);

        Orders order = new Orders();
        order.setUser(user);
        order.setOrderCode(orderCode);
        order.setOrderDate(LocalDateTime.now());
        order.setRecipientName(address.getRecipientName());
        order.setRecipientPhone(address.getPhone());
        order.setShippingAddress(address.fullAddress());
        order.setSubtotal(totals.subtotal());
        order.setShippingFee(shippingFee());
        order.setDiscountAmount(totals.discount());
        order.setUsedPoints(pointsUsed);
        order.setTotalAmount(total);
        order.setStatus(OrderStatus.PENDING);
        order.setNote(fullNote);
        order = orders.save(order);

        for (CartLine line : selected) {
            // Don chi tiet can entity that: lay lai theo id (kho vua tru xong nen chac chan con).
            ProductVariant v = variants.findById(line.card().variantId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Sản phẩm " + line.card().name() + " không còn tồn tại."));
            OrderDetail d = new OrderDetail();
            d.setOrderId(order.getId());
            d.setVariant(v);
            d.setQuantity(line.quantity());
            d.setUnitPrice(line.card().displayPrice() != null
                    ? line.card().displayPrice() : BigDecimal.ZERO);
            d.setTotalPrice(line.lineTotal());
            orderDetails.save(d);
        }

        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setPaymentMethod(method);
        payment.setAmount(total);
        payment.setPaymentStatus(PaymentStatus.PENDING);
        payments.save(payment);

        if (applied != null) {
            OrderVoucher ov = new OrderVoucher();
            ov.setVoucher(applied);
            ov.setUser(user);
            ov.setOrder(order);
            ov.setDiscountAmount(totals.discount());
            orderVouchers.save(ov);
        }

        if (pointsUsed > 0) {
            PointTransaction pt = new PointTransaction();
            pt.setUser(user);
            pt.setOrderId(order.getId());
            pt.setType("SPEND");
            pt.setPoints(-pointsUsed);
            pt.setBalanceAfter(balanceAfter);
            pt.setDescription("Sử dụng điểm cho đơn hàng " + order.getOrderCode());
            pointTransactions.save(pt);
        }

        // Luong gio hang: xoa cac mon da dat khoi gio hang. Luong don nhap
        // khong dung gio hang nen khong xoa gi.
        if (clearCart) {
            Cart cart = carts.findByUserId(user.getId()).orElse(null);
            if (cart != null) {
                for (CartLine line : selected) {
                    cartItems.deleteByCartIdAndVariantId(cart.getId(), line.card().variantId());
                }
            }
        }

        notifications.notify(user.getId(), "ORDER",
                "Đặt hàng thành công — " + order.getOrderCode(),
                "Shop sẽ xác nhận đơn hàng của bạn trong thời gian sớm nhất.",
                "/account/orders");

        // Bao admin: don moi cho duyet (hop thu shop, bam vao mo thang chi tiet don).
        notifications.notifyShopEvent("ORDER",
                "Đơn hàng đã được đặt — " + order.getOrderCode(),
                user.getFullName() + " vừa đặt đơn " + order.getOrderCode() + " ("
                        + com.luminous.dto.Vnd.format(order.getTotalAmount())
                        + "). Mở chi tiết đơn để xác nhận.",
                "/admin/orders/" + order.getId());

        // Email xac nhan cho khach: chi la thong bao phu, don da luu xong.
        // Gui loi (mat SMTP, mail loi) khong duoc phep rollback don hay
        // chan trang success, nen bat het loi o day.
        try {
            orderMail.sendOrderConfirmation(user, order, selected, method);
        } catch (Exception e) {
            log.warn("Khong gui duoc email xac nhan cho don {}: {}", order.getOrderCode(), e.getMessage());
        }

        // Ton kho vua doi -> xoa cache danh sach san pham (best-effort).
        productCache.evictAll();

        return new PlacedOrder(order, selected, total);
    }

    /** Don da tao ung voi 1 khoa chong trung (null neu khoa mo coi). */
    private PlacedOrder findPlacedOrder(String idempotencyKey, Integer userId) {
        return idempotency.find(idempotencyKey, userId)
                .flatMap(k -> orders.findByOrderCode(k.getOrderCode()))
                .map(o -> new PlacedOrder(o, List.of(), o.getTotalAmount()))
                .orElse(null);
    }

    private String buildNote(String deliverySlot, String note) {
        String slot = deliverySlot == null ? "" : deliverySlot.trim();
        String userNote = note == null ? "" : note.trim();
        if (!slot.isBlank() && !userNote.isBlank()) {
            return "Giao: " + slot + "; " + userNote;
        }
        if (!slot.isBlank()) {
            return "Giao: " + slot;
        }
        return userNote.isBlank() ? null : userNote;
    }

    /** Ma don duy nhat, chi gom chu + so de dung lam vnp_TxnRef. */
    private String newOrderCode() {
        // Them mili-giay + random 6 so: ban cu chi co gio den giay + 4 so
        // (9.000 ma/giay) nen 2 khach dat cung giay co the trung ma nhau.
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"));
        int rnd = ThreadLocalRandom.current().nextInt(100000, 1000000);
        return "LM" + ts + rnd;
    }
}
