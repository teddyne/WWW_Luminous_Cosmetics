package com.luminous.service.admin;

import com.luminous.dto.OrderCreateForm;
import com.luminous.dto.OrderLineItem;
import com.luminous.dto.OrderRow;
import com.luminous.dto.Vnd;
import com.luminous.model.OrderDetail;
import com.luminous.model.OrderEditHistory;
import com.luminous.model.OrderVoucher;
import com.luminous.model.Voucher;
import com.luminous.model.enums.DiscountType;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.model.enums.ReturnRequestStatus;
import com.luminous.model.enums.VoucherScope;
import com.luminous.model.PointTransaction;
import com.luminous.model.ProductVariant;
import com.luminous.model.enums.SalesChannel;
import com.luminous.model.User;
import com.luminous.repository.UserRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.OrderEditHistoryRepository;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.OrderVoucherRepository;
import com.luminous.repository.order.PaymentRepository;
import com.luminous.repository.order.PointTransactionRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.repository.returns.ReturnRequestRepository;
import com.luminous.repository.voucher.VoucherCategoryRepository;
import com.luminous.repository.voucher.VoucherProductRepository;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.service.ProductImage;
import com.luminous.service.notification.NotificationService;
import com.luminous.service.refund.RefundService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class AdminOrderService {

    public record StatusOption(String value, String label) {
    }

    public record StepItem(String code, String label, String state, LocalDateTime time) {
    }

    private static final List<OrderStatus> STEPS = List.of(
            OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.SHIPPING,
            OrderStatus.DELIVERED, OrderStatus.COMPLETED);

    private final OrderRepository orders;
    private final OrderDetailRepository orderDetails;
    private final UserRepository users;
    private final PointTransactionRepository pointTransactions;
    private final ProductVariantRepository variants;
    private final PaymentRepository payments;
    private final OrderVoucherRepository orderVouchers;
    private final VoucherRepository vouchers;
    private final NotificationService notifications;
    private final RefundService refundService;
    private final ReturnRequestRepository returnRequests;
    private final OrderEditHistoryRepository editHistory;
    private final VoucherCategoryRepository voucherCategories;
    private final VoucherProductRepository voucherProducts;

    public AdminOrderService(OrderRepository orders,
                             OrderDetailRepository orderDetails,
                             UserRepository users,
                             PointTransactionRepository pointTransactions,
                             ProductVariantRepository variants,
                             PaymentRepository payments,
                             OrderVoucherRepository orderVouchers,
                             VoucherRepository vouchers,
                             NotificationService notifications,
                             RefundService refundService,
                             ReturnRequestRepository returnRequests,
                             OrderEditHistoryRepository editHistory,
                             VoucherCategoryRepository voucherCategories,
                             VoucherProductRepository voucherProducts) {
        this.orders = orders;
        this.orderDetails = orderDetails;
        this.users = users;
        this.pointTransactions = pointTransactions;
        this.variants = variants;
        this.payments = payments;
        this.orderVouchers = orderVouchers;
        this.vouchers = vouchers;
        this.notifications = notifications;
        this.refundService = refundService;
        this.returnRequests = returnRequests;
        this.editHistory = editHistory;
        this.voucherCategories = voucherCategories;
        this.voucherProducts = voucherProducts;
    }

    public static String statusLabel(OrderStatus status) {
        return status == null ? null : status.label();
    }

    public static List<OrderStatus> nextStatuses(OrderStatus status) {
        return status == null ? List.of() : status.next();
    }

    public static List<StatusOption> nextStatusOptions(OrderStatus status) {
        return nextStatuses(status).stream()
                .map(code -> new StatusOption(code.name(), statusLabel(code)))
                .toList();
    }

    public static List<StepItem> stepItems(Orders order) {
        int current = STEPS.indexOf(order.getStatus());
        // Don da hoan thanh: buoc cuoi cung cung da xong nen ve tron xanh dac
        // (done). Neu de o dang "current" thi no ve vong tron trang vien xanh
        // (chi dung de danh dau "dang o buoc nay" o don chua xong).
        boolean allDone = current == STEPS.size() - 1;
        List<LocalDateTime> times = Arrays.asList(
                order.getOrderDate(), order.getConfirmedAt(), order.getShippedAt(),
                order.getDeliveredAt(), order.getCompletedAt());
        List<StepItem> items = new ArrayList<>();
        for (int i = 0; i < STEPS.size(); i++) {
            String state = current < 0 ? "todo"
                    : (i < current || (allDone && i == current) ? "done"
                    : (i == current ? "current" : "todo"));
            items.add(new StepItem(STEPS.get(i).name(), STEPS.get(i).label(), state, times.get(i)));
        }
        return items;
    }

    /** Don tra truoc (CK/MoMo/VNPay) chua thanh toan. */
    private boolean isPrepaidUnpaid(Orders order) {
        Payment payment = paymentOf(order.getId());
        return payment != null && payment.getPaymentMethod() != null
                && payment.getPaymentMethod() != PaymentMethod.COD
                && payment.getPaymentStatus() != PaymentStatus.PAID;
    }

    private String unpaidMessage(Orders order) {
        Payment payment = paymentOf(order.getId());
        String method = payment != null && payment.getPaymentMethod() != null
                ? payment.getPaymentMethod().label() : "trả trước";
        return "Đơn hàng chưa thanh toán (" + method + "). Chỉ xác nhận, giao hàng và hoàn thành sau khi khách đã thanh toán.";
    }

    /** Ket qua doi phuong thuc thanh toan. */
    public enum ChangePaymentMethodResult {
        SUCCESS, NOT_FOUND, NOT_ALLOWED, DEADLINE_PASSED
    }

    /**
     * Doi phuong thuc thanh toan cua don PENDING chua tra (khach doi y o trang
     * chi tiet don). Chi doi khi don con PENDING va tien chua tra; doi xong thi
     * xoa bao "da thanh toan" cu + ma giao dich khach nhap (chung thuoc phuong
     * thuc cu, khach bao lai sau khi tra theo phuong thuc moi). Han thanh toan
     * tinh lai theo phuong thuc moi tu ngay dat don (MoMo/VNPay 30 phut, nhu
     * OrderAutoCancelService) nen don cu khong doi sang 2 phuong thuc nay duoc
     * nua khi da qua han; chuyen khoan 24 gio va COD khong tu huy nen doi thoai mai.
     */
    @Transactional
    public ChangePaymentMethodResult changePaymentMethod(Integer orderId, Integer userId, PaymentMethod target) {
        Orders order = orders.findById(orderId).orElse(null);
        if (order == null || order.getUser() == null || !order.getUser().getId().equals(userId)) {
            return ChangePaymentMethodResult.NOT_FOUND;
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            return ChangePaymentMethodResult.NOT_ALLOWED;
        }
        Payment payment = paymentOf(orderId);
        if (payment == null || payment.getPaymentStatus() == PaymentStatus.PAID) {
            return ChangePaymentMethodResult.NOT_ALLOWED;
        }
        if (target == null || target == payment.getPaymentMethod()) {
            return ChangePaymentMethodResult.NOT_ALLOWED;
        }
        LocalDateTime deadline = switch (target) {
            case VNPAY, MOMO -> order.getOrderDate() == null ? null : order.getOrderDate().plusMinutes(30);
            default -> null; // BANK_TRANSFER 24 gio, COD khong tu huy.
        };
        if (deadline != null && LocalDateTime.now().isAfter(deadline)) {
            return ChangePaymentMethodResult.DEADLINE_PASSED;
        }
        payment.setPaymentMethod(target);
        payment.setTransactionCode(null);
        payments.save(payment);
        if (order.getVietqrClaimedAt() != null) {
            order.setVietqrClaimedAt(null);
            order.setUpdatedAt(LocalDateTime.now());
            orders.save(order);
        }
        return ChangePaymentMethodResult.SUCCESS;
    }

    public Payment paymentOf(Integer orderId) {
        return payments.findTopByOrderIdOrderByIdDesc(orderId).orElse(null);
    }

    public String createdByName(Integer adminId) {
        if (adminId == null) {
            return null;
        }
        return users.findById(adminId).map(User::getFullName).orElse(null);
    }

    public String paymentMethodLabel(Integer orderId) {
        Payment payment = paymentOf(orderId);
        if (payment == null || payment.getPaymentMethod() == null) {
            return null;
        }
        return payment.getPaymentMethod().label();
    }

    public String saveBill(Integer orderId) throws IOException {
        Orders order = detail(orderId);
        List<OrderLineItem> items = lines(orderId);
        Payment payment = paymentOf(orderId);
        Path dir = Path.of("bill");
        Files.createDirectories(dir);
        String fileName = order.getOrderCode() + ".html";
        Files.writeString(dir.resolve(fileName),
                billHtml(order, items, payment, paymentMethodLabel(orderId),
                        createdByName(order.getCreatedBy())),
                StandardCharsets.UTF_8);
        return "bill/" + fileName;
    }

    private String billHtml(Orders order, List<OrderLineItem> items, Payment payment,
                            String method, String staff) {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\">");
        h.append("<title>Hóa đơn ").append(esc(order.getOrderCode())).append("</title><style>");
        h.append("body{font-family:Arial,sans-serif;font-size:13px;color:#000;margin:0;padding:10px}");
        h.append(".c{text-align:center}.shop{font-size:18px;font-weight:800;letter-spacing:2px}");
        h.append(".title{font-size:15px;font-weight:800;margin-top:6px}");
        h.append(".row{display:flex;justify-content:space-between;gap:8px}");
        h.append(".sep{border-top:1px dashed #000;margin:8px 0}");
        h.append("table{width:100%;border-collapse:collapse}");
        h.append("th,td{padding:3px 4px;vertical-align:top;text-align:right}");
        h.append("th:first-child,td:first-child{text-align:left}");
        h.append("th{border-bottom:1px dashed #000}.sub{font-size:11px;color:#555}");
        h.append(".total{font-weight:800;font-size:14px}</style></head><body>");
        h.append("<div class=\"c\"><div class=\"shop\">LUMINOUS</div>");
        h.append("<div>Địa chỉ: 12 Nguyễn Văn Bảo, Gò Vấp, TP.HCM</div>");
        h.append("<div>SĐT: 0972606925</div>");
        h.append("<div class=\"title\">HÓA ĐƠN BÁN HÀNG</div></div>");
        h.append("<div class=\"row\"><span>Ngày: ")
                .append(order.getOrderDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .append("</span><span>Số phiếu: ").append(esc(order.getOrderCode())).append("</span></div>");
        h.append("<div class=\"row\"><span>Thu ngân: ").append(esc(staff == null ? "—" : staff))
                .append("</span><span>In lúc: ")
                .append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
                .append("</span></div>");
        h.append("<div class=\"sep\"></div>");
        h.append("<table><thead><tr><th>Mặt hàng</th><th>SL</th><th>Đơn giá</th><th>T.tiền</th></tr></thead><tbody>");
        for (OrderLineItem line : items) {
            h.append("<tr><td><div>").append(esc(line.productName())).append("</div>");
            h.append("<div class=\"sub\">").append(esc(line.variantLabel())).append("</div></td>");
            h.append("<td>").append(line.quantity()).append("</td>");
            h.append("<td>").append(line.unitPriceText()).append("</td>");
            h.append("<td>").append(line.totalPriceText()).append("</td></tr>");
        }
        h.append("</tbody></table><div class=\"sep\"></div>");
        h.append("<div class=\"row\"><span>Tiền hàng</span><span>")
                .append(Vnd.format(order.getSubtotal())).append("</span></div>");
        h.append("<div class=\"row\"><span>Chiết khấu</span><span>-")
                .append(Vnd.format(order.getDiscountAmount())).append("</span></div>");
        h.append("<div class=\"row\"><span>Phí vận chuyển</span><span>")
                .append(Vnd.format(order.getShippingFee())).append("</span></div>");
        h.append("<div class=\"row total\"><span>Tổng cộng</span><span>")
                .append(Vnd.format(order.getTotalAmount())).append("</span></div>");
        if (payment != null && payment.getCashGiven() != null) {
            h.append("<div class=\"row\"><span>Khách đưa</span><span>")
                    .append(Vnd.format(payment.getCashGiven())).append("</span></div>");
        }
        if (payment != null && payment.getChangeAmount() != null) {
            h.append("<div class=\"row\"><span>Trả lại</span><span>")
                    .append(Vnd.format(payment.getChangeAmount())).append("</span></div>");
        }
        h.append("<div class=\"row\"><span>Thanh toán</span><span>")
                .append(esc(method == null ? "—" : method)).append("</span></div>");
        h.append("<div class=\"sep\"></div><div class=\"c\">Xin cảm ơn Quý khách!</div>");
        h.append("</body></html>");
        return h.toString();
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public Page<OrderRow> page(String status, String q, LocalDate from, LocalDate to, String channel, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("orderDate").descending());
        LocalDateTime fromAt = from == null ? null : from.atStartOfDay();
        LocalDateTime toAt = to == null ? null : to.plusDays(1).atStartOfDay();
        Page<Orders> result = orders.findAll(spec(status, q, fromAt, toAt, channel), pageable);
        return result.map(this::toRow);
    }

    private Specification<Orders> spec(String status, String q, LocalDateTime from, LocalDateTime to, String channel) {
        return (root, query, cb) -> {
            List<Predicate> and = new ArrayList<>();
            // Chi hien don chua bi admin an (an chi an khoi man hinh,
            // don van con trong DB, van mo duoc qua link chi tiet).
            and.add(cb.or(cb.isFalse(root.get("adminHidden")), cb.isNull(root.get("adminHidden"))));
            OrderStatus filter = OrderStatus.from(status);
            if (filter != null) {
                and.add(cb.equal(root.get("status"), filter));
            }
            SalesChannel channelFilter = SalesChannel.from(channel);
            if (channelFilter != null) {
                and.add(cb.equal(root.get("salesChannel"), channelFilter));
            }
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase() + "%";
                and.add(cb.or(
                        cb.like(cb.lower(root.get("orderCode")), like),
                        cb.like(cb.lower(root.get("recipientName")), like),
                        cb.like(cb.lower(root.get("recipientPhone")), like)));
            }
            if (from != null) {
                and.add(cb.greaterThanOrEqualTo(root.get("orderDate"), from));
            }
            if (to != null) {
                and.add(cb.lessThan(root.get("orderDate"), to));
            }
            return and.isEmpty() ? null : cb.and(and.toArray(Predicate[]::new));
        };
    }

    @Transactional
    public Integer createOrder(OrderCreateForm form, Integer adminId) {
        User user = null;
        if (form.isWalkIn()) {
            if (form.getWalkInName() == null || form.getWalkInName().isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập tên khách vãng lai");
            }
        } else {
            if (form.getCustomerId() == null) {
                throw new IllegalArgumentException("Chưa chọn khách hàng");
            }
            user = users.findById(form.getCustomerId())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khách hàng"));
        }
        if (form.getVariantIds() == null || form.getVariantIds().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn sản phẩm nào cho đơn hàng");
        }
        List<OrderDetail> details = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (int i = 0; i < form.getVariantIds().size(); i++) {
            Integer variantId = form.getVariantIds().get(i);
            int quantity = form.getQuantities() == null || i >= form.getQuantities().size()
                    || form.getQuantities().get(i) == null ? 1 : form.getQuantities().get(i);
            if (quantity < 1) {
                throw new IllegalArgumentException("Số lượng phải từ 1 trở lên");
            }
            ProductVariant variant = variants.findById(variantId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy biến thể sản phẩm"));
            int stock = variant.getStockQuantity() == null ? 0 : variant.getStockQuantity();
            if (stock < quantity) {
                throw new IllegalArgumentException("Sản phẩm " + variant.getProduct().getName() + " chỉ còn " + stock);
            }
            BigDecimal unit = variant.getSalePrice() != null ? variant.getSalePrice() : variant.getPrice();
            OrderDetail detail = new OrderDetail();
            detail.setVariant(variant);
            detail.setQuantity(quantity);
            detail.setUnitPrice(unit);
            detail.setTotalPrice(unit.multiply(BigDecimal.valueOf(quantity)));
            details.add(detail);
            subtotal = subtotal.add(detail.getTotalPrice());
            // Tru kho nguyen tu: 0 dong = vua het hang (don online mua truoc).
            if (variants.decrementStock(variantId, quantity) == 0) {
                int left = variants.findById(variantId)
                        .map(x -> x.getStockQuantity() == null ? 0 : x.getStockQuantity())
                        .orElse(0);
                throw new IllegalArgumentException("Sản phẩm " + variant.getProduct().getName()
                        + " chỉ còn " + left);
            }
        }
        SalesChannel channel = SalesChannel.from(form.getSalesChannel());
        if (channel == null) {
            channel = SalesChannel.ONLINE;
        }
        boolean store = channel == SalesChannel.STORE;
        PaymentMethod method = PaymentMethod.from(form.getPaymentMethod());
        if (method == null) {
            method = PaymentMethod.COD;
        }
        BigDecimal shipping = form.getShippingFee() == null ? BigDecimal.valueOf(30000) : form.getShippingFee();
        BigDecimal discount = form.getDiscountAmount() == null ? BigDecimal.ZERO : form.getDiscountAmount();
        String address = form.getShippingAddress();
        String recipientName = form.getRecipientName();
        String recipientPhone = form.getRecipientPhone();
        String walkInName = form.getWalkInName() == null ? null : form.getWalkInName().trim();
        String walkInPhone = form.getWalkInPhone() == null ? null : form.getWalkInPhone().trim();
        if (recipientName == null || recipientName.isBlank()) {
            recipientName = form.isWalkIn() ? walkInName
                    : (user == null ? null : user.getFullName());
        }
        if (recipientPhone == null || recipientPhone.isBlank()) {
            recipientPhone = form.isWalkIn() ? walkInPhone
                    : (user == null ? null : user.getPhone());
        }
        if (store) {
            shipping = BigDecimal.ZERO;
            if (address == null || address.isBlank()) {
                address = "12 Nguyễn Văn Bảo, Gò Vấp, TP.HCM";
            }
        } else if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ giao hàng");
        }
        BigDecimal total = subtotal.add(shipping).subtract(discount).max(BigDecimal.ZERO);
        if (method == PaymentMethod.COD && form.getCashGiven() != null
                && form.getCashGiven().compareTo(total) < 0) {
            throw new IllegalArgumentException("Tiền khách đưa phải đủ tổng tiền");
        }
        Orders order = new Orders();
        order.setUser(user);
        order.setOrderCode("DH-TAM");
        order.setOrderDate(LocalDateTime.now());
        order.setSalesChannel(channel);
        order.setCreatedBy(adminId);
        order.setRecipientName(recipientName);
        order.setRecipientPhone(recipientPhone);
        order.setShippingAddress(address);
        order.setSubtotal(subtotal);
        order.setShippingFee(shipping);
        order.setDiscountAmount(discount);
        order.setUsedPoints(0);
        order.setTotalAmount(total);
        order.setStatus(store ? OrderStatus.COMPLETED : OrderStatus.PENDING);
        order.setNote(blankToNull(form.getNote()));
        order.setUpdatedAt(LocalDateTime.now());
        if (store) {
            order.setCompletedAt(LocalDateTime.now());
        }
        orders.save(order);
        order.setOrderCode("DH" + String.format("%06d", order.getId()));
        orders.save(order);
        for (OrderDetail detail : details) {
            detail.setOrderId(order.getId());
            orderDetails.save(detail);
        }
        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setPaymentMethod(method);
        payment.setAmount(total);
        payment.setPaymentStatus(store ? PaymentStatus.PAID : PaymentStatus.PENDING);
        payment.setPaidAt(store ? LocalDateTime.now() : null);
        if (method == PaymentMethod.COD && form.getCashGiven() != null) {
            payment.setCashGiven(form.getCashGiven());
            payment.setChangeAmount(form.getCashGiven().subtract(total));
        }
        payments.save(payment);
        if (store) {
            awardPoints(order);
        }
        return order.getId();
    }

    @Transactional
    public int[] bulkChangeStatus(List<Integer> ids, String newStatus) {
        int updated = 0;
        int skipped = 0;
        OrderStatus target = OrderStatus.from(newStatus);
        for (Integer id : ids) {
            Orders order = orders.findById(id).orElse(null);
            if (order == null || target == null || !nextStatuses(order.getStatus()).contains(target)) {
                skipped++;
                continue;
            }
            try {
                changeStatus(id, target,
                        target == OrderStatus.CANCELLED ? "Đã hủy bởi quản trị viên" : null,
                        order.getVersion());
                updated++;
            } catch (IllegalArgumentException | IllegalStateException
                    | jakarta.persistence.OptimisticLockException e) {
                // Don vua bi nguoi khac doi trang thai -> bo qua don nay.
                skipped++;
            }
        }
        return new int[]{updated, skipped};
    }

    // An hang loat don khoi danh sach admin (khong xoa khoi DB).
    @Transactional
    public int bulkHide(List<Integer> ids) {
        int done = 0;
        for (Integer id : ids) {
            Orders order = orders.findById(id).orElse(null);
            if (order == null || Boolean.TRUE.equals(order.getAdminHidden())) {
                continue;
            }
            order.setAdminHidden(true);
            orders.save(order);
            done++;
        }
        return done;
    }

    public List<User> customers() {
        return users.findAll(Sort.by("fullName").ascending()).stream()
                .filter(user -> user.getRole() != null && "ROLE_CUSTOMER".equals(user.getRole().getName()))
                .toList();
    }

    public record VariantOption(Integer id, String label, BigDecimal price, Integer stock) {
    }

    public List<VariantOption> activeVariants() {
        List<ProductVariant> all = variants.findAll();
        all.sort((a, b) -> a.getProduct().getName().compareToIgnoreCase(b.getProduct().getName()));
        List<VariantOption> result = new ArrayList<>();
        for (ProductVariant variant : all) {
            if (!Boolean.TRUE.equals(variant.getIsActive())
                    || variant.getStockQuantity() == null || variant.getStockQuantity() <= 0) {
                continue;
            }
            String label = variant.getProduct().getName();
            String detail = variant.getSize() != null ? variant.getSize() : variant.getSku();
            if (variant.getShadeName() != null && !variant.getShadeName().isBlank()) {
                detail = detail + " - " + variant.getShadeName();
            }
            BigDecimal price = variant.getSalePrice() != null ? variant.getSalePrice() : variant.getPrice();
            label = label + " - " + detail;
            result.add(new VariantOption(variant.getId(), label, price, variant.getStockQuantity()));
        }
        return result;
    }

    public Orders detail(Integer id) {
        Orders order = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng"));
        if (order.getUser() != null) {
            order.getUser().getFullName();
        }
        return order;
    }

    public List<OrderLineItem> lines(Integer orderId) {
        return orderDetails.findByOrderIdOrderByIdAsc(orderId).stream()
                .map(detail -> {
                    var variant = detail.getVariant();
                    var product = variant.getProduct();
                    String label = variant.getSize() != null ? variant.getSize() : variant.getSku();
                    if (variant.getShadeName() != null && !variant.getShadeName().isBlank()) {
                        label = label + " - " + variant.getShadeName();
                    }
                    return new OrderLineItem(detail.getId(), product.getName(), label, ProductImage.imageFor(product),
                            detail.getQuantity(), detail.getUnitPrice(), detail.getTotalPrice());
                })
                .toList();
    }

    // ---------- Sua so luong / xoa mon trong don (chi don PENDING chua thanh toan) ----------

    /** Don co duoc sua so luong / xoa mon khong (dung de an/hien form o chi tiet don). */
    public boolean canEditItems(Integer orderId) {
        Orders order = orders.findById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING) {
            return false;
        }
        Payment payment = paymentOf(orderId);
        if (payment != null && payment.getPaymentStatus() == PaymentStatus.PAID) {
            return false;
        }
        return returnRequests.findTopByOrderIdAndStatus(orderId, ReturnRequestStatus.PENDING).isEmpty();
    }

    /** Lich su sua don, moi nhat truoc (hien o chi tiet don admin). */
    public List<OrderEditHistory> editHistory(Integer orderId) {
        return editHistory.findByOrderIdOrderByCreatedAtDesc(orderId);
    }

    /** Guard chung: don phai ton tai, con PENDING, chua thanh toan, khong co yeu cau tra hang cho duyet. */
    private Orders editableOrder(Integer orderId, Long expectedVersion) {
        Orders order = orders.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng"));
        if (expectedVersion != null && order.getVersion() != null
                && !expectedVersion.equals(order.getVersion())) {
            throw new IllegalStateException("Đơn hàng đã được xử lý sang trạng thái khác.");
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new IllegalArgumentException("Chỉ sửa được đơn chưa xác nhận (đơn đang ở trạng thái "
                    + statusLabel(order.getStatus()) + ")");
        }
        Payment payment = paymentOf(orderId);
        if (payment != null && payment.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalStateException("Đơn hàng đã thanh toán nên không sửa được số lượng. "
                    + "Vui lòng liên hệ khách hàng để xử lý chênh lệch tiền / hoàn tiền.");
        }
        if (returnRequests.findTopByOrderIdAndStatus(orderId, ReturnRequestStatus.PENDING).isPresent()) {
            throw new IllegalStateException("Đơn đang có yêu cầu trả hàng chờ duyệt nên không sửa được số lượng.");
        }
        return order;
    }

    private OrderDetail detailOfOrder(Integer orderId, Integer detailId) {
        OrderDetail detail = orderDetails.findById(detailId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy mặt hàng trong đơn"));
        if (!orderId.equals(detail.getOrderId())) {
            throw new IllegalArgumentException("Không tìm thấy mặt hàng trong đơn");
        }
        return detail;
    }

    /** Doi so luong 1 mon trong don: tru/tra kho nguyen tu, tinh lai tong tien, ghi lich su. */
    @Transactional
    public void updateItemQuantity(Integer orderId, Integer detailId, int newQuantity,
                                   Integer adminId, String adminName, Long expectedVersion) {
        Orders order = editableOrder(orderId, expectedVersion);
        OrderDetail detail = detailOfOrder(orderId, detailId);
        if (newQuantity < 1) {
            throw new IllegalArgumentException("Số lượng phải từ 1 trở lên. Muốn bỏ món khỏi đơn thì dùng nút Xóa món.");
        }
        int oldQuantity = detail.getQuantity() == null ? 0 : detail.getQuantity();
        if (newQuantity == oldQuantity) {
            throw new IllegalArgumentException("Số lượng mới bằng số lượng hiện tại, không có gì thay đổi.");
        }
        String productName = detail.getVariant() == null ? null : detail.getVariant().getProduct().getName();
        BigDecimal oldTotal = order.getTotalAmount();
        // Tinh tong moi TRUOC khi dong vao kho/tien: tong moi vuot tien khach
        // da dua (cashGiven) thi dung lai ngay, chua thay doi gi.
        TotalsCalc calc = calculateTotals(order, withQuantity(detail, newQuantity));
        checkCashGiven(order, calc.total());
        int delta = newQuantity - oldQuantity;
        if (delta > 0) {
            if (variants.decrementStock(detail.getVariant().getId(), delta) == 0) {
                int left = variants.findById(detail.getVariant().getId())
                        .map(v -> v.getStockQuantity() == null ? 0 : v.getStockQuantity())
                        .orElse(0);
                throw new IllegalArgumentException("Sản phẩm " + productName + " chỉ còn " + left + " sản phẩm trong kho.");
            }
        } else {
            variants.incrementStock(detail.getVariant().getId(), -delta);
        }
        detail.setQuantity(newQuantity);
        detail.setTotalPrice(detail.getUnitPrice().multiply(BigDecimal.valueOf(newQuantity)));
        orderDetails.save(detail);
        recalcTotals(order);
        recordEdit(order, detailId, OrderEditHistory.UPDATE_QUANTITY, productName,
                oldQuantity, newQuantity, oldTotal, order.getTotalAmount(), adminId, adminName);
        notifyItemEdited(order, productName, oldQuantity, newQuantity);
    }

    /** Xoa 1 mon khoi don (chi khi don con hon 1 mon): tra kho, tinh lai tong tien, ghi lich su. */
    @Transactional
    public void removeItem(Integer orderId, Integer detailId,
                           Integer adminId, String adminName, Long expectedVersion) {
        Orders order = editableOrder(orderId, expectedVersion);
        OrderDetail detail = detailOfOrder(orderId, detailId);
        if (orderDetails.countByOrderId(orderId) <= 1) {
            throw new IllegalArgumentException("Đơn hàng phải còn ít nhất 1 sản phẩm. Muốn bỏ hết thì hủy đơn hàng.");
        }
        int oldQuantity = detail.getQuantity() == null ? 0 : detail.getQuantity();
        String productName = detail.getVariant() == null ? null : detail.getVariant().getProduct().getName();
        BigDecimal oldTotal = order.getTotalAmount();
        TotalsCalc calc = calculateTotals(order, withoutDetail(detail));
        checkCashGiven(order, calc.total());
        variants.incrementStock(detail.getVariant().getId(), oldQuantity);
        orderDetails.delete(detail);
        recalcTotals(order);
        recordEdit(order, detailId, OrderEditHistory.REMOVE_ITEM, productName,
                oldQuantity, 0, oldTotal, order.getTotalAmount(), adminId, adminName);
        notifyItemEdited(order, productName, oldQuantity, 0);
    }

    /** Ban sao danh sach dong voi so luong moi cua 1 dong (tinh tong truoc khi luu). */
    private List<OrderDetail> withQuantity(OrderDetail target, int newQuantity) {
        return orderDetails.findByOrderIdOrderByIdAsc(target.getOrderId()).stream()
                .map(d -> {
                    if (!d.getId().equals(target.getId())) {
                        return d;
                    }
                    OrderDetail copy = new OrderDetail();
                    copy.setVariant(d.getVariant());
                    copy.setQuantity(newQuantity);
                    copy.setUnitPrice(d.getUnitPrice());
                    copy.setTotalPrice(d.getUnitPrice().multiply(BigDecimal.valueOf(newQuantity)));
                    return copy;
                })
                .toList();
    }

    /** Danh sach dong khong co dong se xoa (tinh tong truoc khi luu). */
    private List<OrderDetail> withoutDetail(OrderDetail target) {
        return orderDetails.findByOrderIdOrderByIdAsc(target.getOrderId()).stream()
                .filter(d -> !d.getId().equals(target.getId()))
                .toList();
    }

    /** Tong moi vuot tien khach da dua thi chan (chi xay ra khi don COD tai quay co cashGiven). */
    private void checkCashGiven(Orders order, BigDecimal newTotal) {
        Payment payment = paymentOf(order.getId());
        if (payment != null && payment.getCashGiven() != null
                && newTotal.compareTo(payment.getCashGiven()) > 0) {
            throw new IllegalArgumentException("Tổng tiền mới " + Vnd.format(newTotal)
                    + " vượt số tiền khách đã đưa (" + Vnd.format(payment.getCashGiven()) + ").");
        }
    }

    /** Ket qua tinh lai tien cua don: tam tinh, giam gia, diem se dung, tong phai tra. */
    private record TotalsCalc(BigDecimal subtotal, BigDecimal discount, int usedPoints, BigDecimal total) {
    }

    /**
     * Tinh lai tien tu danh sach dong (don gia giu nguyen gia luc dat).
     * Voucher tinh lai dung cong thuc CartService.discountFor: chi tinh lai
     * SO TIEN giam theo tong moi, khong kiem tra lai han/ trang thai/ luot
     * dung (voucher da hop le luc dat don); khong du muc toi thieu thi giam = 0.
     */
    private TotalsCalc calculateTotals(Orders order, List<OrderDetail> details) {
        BigDecimal subtotal = details.stream()
                .map(d -> d.getTotalPrice() == null ? BigDecimal.ZERO : d.getTotalPrice())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discount = BigDecimal.ZERO;
        List<OrderVoucher> used = orderVouchers.findByOrder_Id(order.getId());
        if (!used.isEmpty() && used.get(0).getVoucher() != null) {
            discount = discountForVoucher(used.get(0).getVoucher(), details, subtotal);
        }
        BigDecimal shipping = order.getShippingFee() == null ? BigDecimal.ZERO : order.getShippingFee();
        BigDecimal beforePoints = subtotal.add(shipping).subtract(discount).max(BigDecimal.ZERO);
        int oldUsed = order.getUsedPoints() == null ? 0 : order.getUsedPoints();
        int newUsed = Math.max(0, Math.min(oldUsed, beforePoints.intValue()));
        BigDecimal total = beforePoints.subtract(BigDecimal.valueOf(newUsed)).max(BigDecimal.ZERO);
        return new TotalsCalc(subtotal, discount, newUsed, total);
    }

    /** So tien voucher giam, mirror CartService.discountFor nhung nhan List<OrderDetail>. */
    private BigDecimal discountForVoucher(Voucher voucher, List<OrderDetail> details, BigDecimal subtotal) {
        BigDecimal base = eligibleBase(voucher, details, subtotal);
        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        if (voucher.getMinOrderValue() != null && base.compareTo(voucher.getMinOrderValue()) < 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal discount;
        if (voucher.getDiscountType() == DiscountType.PERCENTAGE) {
            discount = base.multiply(voucher.getDiscountValue())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        } else {
            discount = voucher.getDiscountValue();
        }
        if (voucher.getMaxDiscountAmount() != null && discount.compareTo(voucher.getMaxDiscountAmount()) > 0) {
            discount = voucher.getMaxDiscountAmount();
        }
        if (discount.compareTo(base) > 0) {
            discount = base;
        }
        return discount;
    }

    /** Phan tam tinh voucher duoc phep giam, mirror CartService.eligibleBase. */
    private BigDecimal eligibleBase(Voucher voucher, List<OrderDetail> details, BigDecimal subtotal) {
        if (voucher.getScopeType() == VoucherScope.CATEGORY) {
            Set<Integer> allowed = voucherCategories.findByVoucherId(voucher.getId()).stream()
                    .map(link -> link.getCategory().getId())
                    .collect(Collectors.toSet());
            return details.stream()
                    .filter(d -> d.getVariant() != null && d.getVariant().getProduct() != null
                            && d.getVariant().getProduct().getCategory() != null
                            && allowed.contains(d.getVariant().getProduct().getCategory().getId()))
                    .map(d -> d.getTotalPrice() == null ? BigDecimal.ZERO : d.getTotalPrice())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        if (voucher.getScopeType() == VoucherScope.PRODUCT) {
            Set<Integer> allowed = voucherProducts.findByVoucherId(voucher.getId()).stream()
                    .map(link -> link.getProduct().getId())
                    .collect(Collectors.toSet());
            return details.stream()
                    .filter(d -> d.getVariant() != null && d.getVariant().getProduct() != null
                            && allowed.contains(d.getVariant().getProduct().getId()))
                    .map(d -> d.getTotalPrice() == null ? BigDecimal.ZERO : d.getTotalPrice())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        return subtotal;
    }

    /**
     * Ap dung tong moi vao don (doc lai dong tu DB sau khi sua/xoa): cap nhat
     * subtotal / giam gia voucher / diem da dung / tong tien / Payment.amount.
     * Diem thua (tong moi nho hon diem da dung) thi hoan lai cho khach.
     */
    private void recalcTotals(Orders order) {
        List<OrderDetail> details = orderDetails.findByOrderIdOrderByIdAsc(order.getId());
        TotalsCalc calc = calculateTotals(order, details);
        checkCashGiven(order, calc.total());
        List<OrderVoucher> used = orderVouchers.findByOrder_Id(order.getId());
        if (!used.isEmpty()) {
            used.get(0).setDiscountAmount(calc.discount());
            orderVouchers.save(used.get(0));
        }
        int oldUsed = order.getUsedPoints() == null ? 0 : order.getUsedPoints();
        if (calc.usedPoints() < oldUsed && order.getUser() != null) {
            int excess = oldUsed - calc.usedPoints();
            User user = users.findById(order.getUser().getId()).orElse(null);
            if (user != null) {
                int balance = (user.getPointBalance() == null ? 0 : user.getPointBalance()) + excess;
                user.setPointBalance(balance);
                users.save(user);
                PointTransaction refund = new PointTransaction();
                refund.setUser(user);
                refund.setOrderId(order.getId());
                refund.setType("REFUND");
                refund.setPoints(excess);
                refund.setBalanceAfter(balance);
                refund.setDescription("Hoàn điểm thừa do quản trị viên sửa số lượng đơn " + order.getOrderCode());
                pointTransactions.save(refund);
            }
        }
        order.setSubtotal(calc.subtotal());
        order.setDiscountAmount(calc.discount());
        order.setUsedPoints(calc.usedPoints());
        order.setTotalAmount(calc.total());
        order.setUpdatedAt(LocalDateTime.now());
        orders.save(order);
        Payment payment = paymentOf(order.getId());
        if (payment != null) {
            payment.setAmount(calc.total());
            payments.save(payment);
        }
    }

    private void recordEdit(Orders order, Integer detailId, String action, String productName,
                            int oldQuantity, int newQuantity, BigDecimal oldTotal, BigDecimal newTotal,
                            Integer adminId, String adminName) {
        OrderEditHistory history = new OrderEditHistory();
        history.setOrderId(order.getId());
        history.setOrderDetailId(detailId);
        history.setAdminId(adminId);
        history.setAdminName(adminName);
        history.setAction(action);
        history.setProductName(productName);
        history.setOldQuantity(oldQuantity);
        history.setNewQuantity(newQuantity);
        history.setOldTotalAmount(oldTotal);
        history.setNewTotalAmount(newTotal);
        editHistory.save(history);
    }

    private void notifyItemEdited(Orders order, String productName, int oldQuantity, int newQuantity) {
        if (order.getUser() == null) {
            return;
        }
        String change = newQuantity == 0
                ? "đã xóa \"" + productName + "\" khỏi đơn hàng"
                : "đã đổi số lượng \"" + productName + "\" từ " + oldQuantity + " thành " + newQuantity;
        notifications.notify(order.getUser().getId(), "ORDER",
                "Đơn hàng " + order.getOrderCode() + " đã được cập nhật",
                "Shop " + change + ". Tổng tiền mới: " + Vnd.format(order.getTotalAmount()) + ".",
                "/account/orders");
    }

    @Transactional
    public void changeStatus(Integer id, String newStatus) {
        changeStatus(id, newStatus, null);
    }

    /**
     * Hoan thanh don: CHI dung cho khach xac nhan da nhan hang, job tu dong
     * hoan thanh sau 3 ngay, va don tai quay tao san o trang thai hoan thanh.
     * Admin KHONG goi duoc ham nay tu trang chi tiet don (changeStatus da
     * chan DELIVERED -> COMPLETED). Cong diem 1 diem/1.000d nhu truoc.
     */
    @Transactional
    public void completeOrder(Integer id) {
        Orders order = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng"));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Chỉ hoàn thành được đơn đang ở trạng thái đã giao");
        }
        // Don tra truoc chua thanh toan thi khong hoan thanh (khach bam "Da
        // nhan hang" hay job tu dong sau 3 ngay deu bi chan): chua tra tien
        // ma hoan thanh thi cong diem tich vo ly va don dong lai khi chua thu
        // duoc tien. Khach tra tien truoc bang nut "Thanh toan lai" roi moi
        // xac nhan duoc.
        if (isPrepaidUnpaid(order)) {
            throw new IllegalArgumentException(unpaidMessage(order));
        }
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        orders.save(order);
        awardPoints(order);
        if (order.getUser() != null) {
            notifications.notify(order.getUser().getId(), "ORDER",
                    "Đơn hàng " + order.getOrderCode() + " đã hoàn thành",
                    "Cảm ơn bạn đã mua sắm tại Luminous. Bạn có 3 ngày để đánh giá sản phẩm.",
                    "/account/orders");
        }
    }

    @Transactional
    public void changeStatus(Integer id, String newStatus, String cancelReason) {
        OrderStatus target = OrderStatus.from(newStatus);
        if (target == null) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ");
        }
        changeStatus(id, target, cancelReason, null);
    }

    @Transactional
    public void changeStatus(Integer id, String newStatus, String cancelReason, Long expectedVersion) {
        OrderStatus target = OrderStatus.from(newStatus);
        if (target == null) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ");
        }
        changeStatus(id, target, cancelReason, expectedVersion);
    }

    @Transactional
    public void changeStatus(Integer id, OrderStatus target, String cancelReason) {
        changeStatus(id, target, cancelReason, null);
    }

    @Transactional
    public void changeStatus(Integer id, OrderStatus target, String cancelReason, Long expectedVersion) {
        Orders order = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng"));
        // Khoa lac quan: trang chi tiet mo tu truoc, co nguoi doi truoc.
        if (expectedVersion != null && order.getVersion() != null
                && !expectedVersion.equals(order.getVersion())) {
            throw new IllegalStateException("Đơn hàng đã được xử lý sang trạng thái khác.");
        }
        if (!nextStatuses(order.getStatus()).contains(target)) {
            throw new IllegalArgumentException("Không thể chuyển từ "
                    + statusLabel(order.getStatus()) + " sang " + statusLabel(target));
        }
        // Don tra truoc (CK/MoMo/VNPay) chua thanh toan thi admin khong duoc
        // xac nhan / giao hang: may trang thai chi kiem tra thu tu chuyen,
        // khong kiem tra tien. COD tra khi nhan hang nen khong chan; don tai
        // quay da PAID ngay khi tao; don khong co ban ghi Payment thi khong
        // ket luan duoc nen cho qua. COMPLETED chan o completeOrder() vi
        // changeStatus khong di toi COMPLETED (xem OrderStatus.next).
        if ((target == OrderStatus.CONFIRMED || target == OrderStatus.SHIPPING
                || target == OrderStatus.DELIVERED)
                && isPrepaidUnpaid(order)) {
            throw new IllegalStateException(unpaidMessage(order));
        }
        if (target == OrderStatus.CANCELLED) {
            if (cancelReason == null || cancelReason.isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập lý do hủy đơn hàng");
            }
            order.setCancelReason(cancelReason.trim());
        } else if (target == OrderStatus.RETURNED) {
            // Ly do tra hang: khach tra hang nhap o trang Don mua, admin
            // chuyen tay o trang chi tiet co the de trong.
            if (cancelReason != null && !cancelReason.isBlank()) {
                order.setReturnReason(cancelReason.trim());
            }
        } else if (order.getStatus() == OrderStatus.CANCELLED && target == OrderStatus.PENDING) {
            order.setCancelReason(null);
            order.setCancelledAt(null);
        }
        LocalDateTime now = LocalDateTime.now();
        switch (target) {
            case CONFIRMED -> order.setConfirmedAt(now);
            case SHIPPING -> order.setShippedAt(now);
            case DELIVERED -> order.setDeliveredAt(now);
            case COMPLETED -> order.setCompletedAt(now);
            case CANCELLED -> order.setCancelledAt(now);
            case RETURNED -> order.setReturnedAt(now);
            default -> {
            }
        }
        OrderStatus previous = order.getStatus();
        order.setStatus(target);
        order.setUpdatedAt(LocalDateTime.now());
        orders.save(order);
        // Kho / diem / voucher chi doi khi trang thai that su chuyen
        if (target == OrderStatus.CANCELLED) {
            restoreOrderConsumption(order);
        } else if (target == OrderStatus.RETURNED) {
            // Tra hang: tra kho + tra diem da dung + thu hoi diem tich don
            // (neu don da COMPLETED va da cong diem). Voucher KHONG tra lai
            // (ghi trong modal tra hang): ma da dung thi mat luot.
            restoreStock(order);
            restoreUsedPoints(order);
            revokeEarnedPoints(order);
        } else if (previous == OrderStatus.CANCELLED && target == OrderStatus.PENDING) {
            reconsumeOrderConsumption(order);
        }
        if (target == OrderStatus.COMPLETED) {
            awardPoints(order);
        }
        // Don huy/tra co tra truoc: dam bao co ban ghi hoan tien PENDING de
        // tien khong "mat" am tham (khach chon hinh thuc o modal, admin chon
        // hinh thuc luc bam "Da chuyen tien" neu don do admin huy tay).
        if (target == OrderStatus.CANCELLED || target == OrderStatus.RETURNED) {
            refundService.ensurePendingRefund(order, paymentOf(order.getId()), "Quản trị viên");
        }
        if (order.getUser() != null) {
            String message = switch (target) {
                case CONFIRMED -> "Shop đã xác nhận đơn hàng của bạn.";
                case SHIPPING -> "Đơn hàng của bạn đang được giao.";
                case DELIVERED -> "Đơn hàng của bạn đã giao. Bạn có 3 ngày để xác nhận, trả hàng hoặc đánh giá.";
                case CANCELLED -> "Đơn hàng đã hủy"
                        + (order.getCancelReason() != null ? " (" + order.getCancelReason() + ")" : "") + ".";
                case RETURNED -> "Đơn hàng của bạn đã được chuyển sang trả hàng. Shop sẽ liên hệ để nhận lại hàng, hoàn tiền.";
                default -> "Trạng thái đơn hàng đã cập nhật.";
            };
            notifications.notify(order.getUser().getId(), "ORDER",
                    "Đơn hàng " + order.getOrderCode() + " — " + statusLabel(target),
                    message, "/account/orders");
        }
    }

    // trả kho
    private void restoreStock(Orders order) {
        for (OrderDetail detail : orderDetails.findByOrderIdOrderByIdAsc(order.getId())) {
            if (detail.getVariant() == null || detail.getQuantity() == null || detail.getQuantity() <= 0) {
                continue;
            }
            variants.incrementStock(detail.getVariant().getId(), detail.getQuantity());
        }
    }

    // hủy đơn
    private void restoreOrderConsumption(Orders order) {
        restoreStock(order);
        restoreUsedPoints(order);
        for (OrderVoucher orderVoucher : orderVouchers.findByOrder_Id(order.getId())) {
            if (orderVoucher.getVoucher() != null) {
                vouchers.decrementUsedCount(orderVoucher.getVoucher().getId());
            }
        }
    }

    // Tra lai diem khach da dung de thanh toan don nay (huy don va tra hang
    // deu tra; khong phu thuoc hinh thuc hoan tien).
    private void restoreUsedPoints(Orders order) {
        int usedPoints = order.getUsedPoints() == null ? 0 : order.getUsedPoints();
        if (usedPoints > 0 && order.getUser() != null) {
            User user = users.findById(order.getUser().getId()).orElse(null);
            if (user != null) {
                int balance = (user.getPointBalance() == null ? 0 : user.getPointBalance()) + usedPoints;
                user.setPointBalance(balance);
                users.save(user);
                PointTransaction refund = new PointTransaction();
                refund.setUser(user);
                refund.setOrderId(order.getId());
                refund.setType("REFUND");
                refund.setPoints(usedPoints);
                refund.setBalanceAfter(balance);
                refund.setDescription("Hoàn điểm cho đơn hàng " + order.getOrderCode()
                        + (order.getStatus() == OrderStatus.RETURNED ? " đã trả hàng" : " đã hủy"));
                pointTransactions.save(refund);
            }
        }
    }

    // Don huy/tra KHONG cong diem tich don hang: neu don da COMPLETED va da
    // cong diem tich (total/1000) thi tra hang thu hoi lai so diem do. Neu
    // khach da tieu het diem thi chi thu hoi den het so du (ve 0).
    private void revokeEarnedPoints(Orders order) {
        if (order.getUser() == null) {
            return;
        }
        PointTransaction earn = pointTransactions
                .findFirstByOrderIdAndType(order.getId(), "EARN").orElse(null);
        if (earn == null || earn.getPoints() == null || earn.getPoints() <= 0) {
            return;
        }
        User user = users.findById(order.getUser().getId()).orElse(null);
        if (user == null) {
            return;
        }
        int balance = user.getPointBalance() == null ? 0 : user.getPointBalance();
        int revoke = Math.min(balance, earn.getPoints());
        if (revoke <= 0) {
            return;
        }
        // Cap nhat qua entity (khong dung UPDATE bulk o day de tranh ghi de
        // so du vua cong lai o restoreUsedPoints trong cung transaction).
        user.setPointBalance(balance - revoke);
        users.save(user);
        PointTransaction tx = new PointTransaction();
        tx.setUser(user);
        tx.setOrderId(order.getId());
        tx.setType("REVOKE");
        tx.setPoints(-revoke);
        tx.setBalanceAfter(balance - revoke);
        tx.setDescription("Thu hồi điểm tích từ đơn " + order.getOrderCode() + " do trả hàng");
        pointTransactions.save(tx);
    }

    // Mo lai don da huy (CANCELLED -> PENDING)
    private void reconsumeOrderConsumption(Orders order) {
        for (OrderDetail detail : orderDetails.findByOrderIdOrderByIdAsc(order.getId())) {
            if (detail.getVariant() == null || detail.getQuantity() == null || detail.getQuantity() <= 0) {
                continue;
            }
            if (variants.decrementStock(detail.getVariant().getId(), detail.getQuantity()) == 0) {
                int left = variants.findById(detail.getVariant().getId())
                        .map(v -> v.getStockQuantity() == null ? 0 : v.getStockQuantity())
                        .orElse(0);
                throw new IllegalArgumentException("Sản phẩm " + detail.getVariant().getProduct().getName()
                        + " chỉ còn " + left);
            }
        }
        int usedPoints = order.getUsedPoints() == null ? 0 : order.getUsedPoints();
        if (usedPoints > 0 && order.getUser() != null
                && users.deductPoints(order.getUser().getId(), usedPoints) == 0) {
            throw new IllegalArgumentException("Số điểm không đủ để mở lại đơn hàng");
        }
        for (OrderVoucher orderVoucher : orderVouchers.findByOrder_Id(order.getId())) {
            if (orderVoucher.getVoucher() != null
                    && vouchers.incrementUsedCount(orderVoucher.getVoucher().getId()) == 0) {
                throw new IllegalArgumentException("Mã giảm giá đã hết lượt sử dụng");
            }
        }
    }

    private void awardPoints(Orders order) {
        if (order.getUser() == null) {
            return;
        }
        if (pointTransactions.existsByOrderIdAndType(order.getId(), "EARN")) {
            return;
        }
        int points = order.getTotalAmount().divideToIntegralValue(BigDecimal.valueOf(1000)).intValue();
        if (points <= 0) {
            return;
        }
        User user = users.findById(order.getUser().getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khách hàng"));
        int balance = (user.getPointBalance() == null ? 0 : user.getPointBalance()) + points;
        user.setPointBalance(balance);
        users.save(user);
        PointTransaction transaction = new PointTransaction();
        transaction.setUser(user);
        transaction.setOrderId(order.getId());
        transaction.setType("EARN");
        transaction.setPoints(points);
        transaction.setBalanceAfter(balance);
        transaction.setDescription("Tích điểm từ đơn hàng " + order.getOrderCode());
        pointTransactions.save(transaction);
        notifications.notify(user.getId(), "POINTS",
                "Bạn nhận được " + points + " điểm",
                "Tích điểm từ đơn hàng " + order.getOrderCode() + ". Số dư hiện tại: " + balance + " điểm.",
                "/account/points");
    }

    private OrderRow toRow(Orders order) {
        int items = (int) orderDetails.countByOrderId(order.getId());
        boolean pendingReturn = returnRequests
                .findTopByOrderIdAndStatus(order.getId(), ReturnRequestStatus.PENDING).isPresent();
        return new OrderRow(
                order.getId(),
                order.getOrderCode(),
                order.getUser() == null ? order.getRecipientName() : order.getUser().getFullName(),
                order.getRecipientPhone(),
                order.getOrderDate(),
                order.getTotalAmount(),
                order.getStatus(),
                statusLabel(order.getStatus()),
                items,
                order.getSalesChannel(),
                pendingReturn);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
