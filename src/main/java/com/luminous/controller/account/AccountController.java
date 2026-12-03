package com.luminous.controller.account;

import com.luminous.dto.OrderLineItem;
import com.luminous.dto.PasswordForm;
import com.luminous.dto.ProfileForm;
import com.luminous.dto.ReturnForm;
import com.luminous.dto.ReviewBatchForm;
import com.luminous.dto.RoutineStep;
import com.luminous.model.Notification;
import com.luminous.model.OrderDetail;
import com.luminous.model.OrderRefund;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.Review;
import com.luminous.model.SkinQuizResult;
import com.luminous.model.SkinRoutine;
import com.luminous.model.User;
import com.luminous.model.Voucher;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.model.enums.RefundMethod;
import com.luminous.repository.UserRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.PointTransactionRepository;
import com.luminous.repository.review.ReviewMediaRepository;
import com.luminous.repository.review.ReviewRepository;
import com.luminous.repository.skinquiz.SkinQuizResultRepository;
import com.luminous.repository.skinquiz.SkinRoutineRepository;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.FileStorageService;
import com.luminous.service.ProductImage;
import com.luminous.service.account.CustomerReviewService;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.admin.OrderAutoCompleteService;
import com.luminous.service.auth.VerificationService;
import com.luminous.service.notification.NotificationService;
import com.luminous.service.refund.RefundService;
import com.luminous.service.returns.ReturnRequestService;
import com.luminous.service.shop.CartService;
import com.luminous.service.shop.CheckoutService;
import com.luminous.service.skinquiz.SkinQuizService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Tag(name = "Account", description = "Tai khoan: doi so dien thoai bang OTP")
@Controller
@RequestMapping("/account")
public class AccountController {

    public record OrderTab(String key, String label) {
    }

    public static final List<OrderTab> TABS = List.of(
            new OrderTab("ALL", "Tất cả"),
            new OrderTab("PENDING_PAYMENT", "Chờ thanh toán"),
            new OrderTab("PENDING_CONFIRM", "Chờ xác nhận"),
            new OrderTab("SHIPPING", "Đang giao hàng"),
            new OrderTab("COMPLETED", "Hoàn thành"),
            new OrderTab("CANCELLED", "Đã hủy"),
            new OrderTab("RETURNED", "Trả hàng"));

    private static OrderTab tabOf(String key) {
        return TABS.stream().filter(t -> t.key().equals(key)).findFirst().orElse(TABS.get(0));
    }

    /**
     * Nhan trang thai hien cho khach: phai khop voi tab Don mua, khong dung
     * thang OrderStatus.label() vi PENDING o do ghi san "Chờ xác nhận" nen
     * don chua tra lai mang nhan cua tab khac. PENDING + chua tra + tra
     * truoc (CK/MoMo/VNPay) -> "Chờ thanh toán"; PENDING da tra, COD, hoac
     * khach da bao da tra tien (cho shop xac nhan tien vao) -> "Chờ xác nhận";
     * cac trang thai khac giu nhan goc.
     */
    public static String displayStatusLabel(Orders order, Payment payment) {
        if (order.getStatus() == OrderStatus.PENDING) {
            boolean paid = payment != null && payment.getPaymentStatus() == PaymentStatus.PAID;
            boolean cod = payment != null && payment.getPaymentMethod() == PaymentMethod.COD;
            boolean claimed = CheckoutService.isVietqrClaimed(order);
            return (paid || cod || claimed) ? "Chờ xác nhận" : "Chờ thanh toán";
        }
        return order.getStatus().label();
    }

    private static boolean matchesTab(OrderTab tab, Orders order, Map<Integer, Payment> paymentsByOrder) {
        Payment payment = paymentsByOrder.get(order.getId());
        return switch (tab.key()) {
            case "ALL" -> true;
            case "PENDING_PAYMENT" -> order.getStatus() == OrderStatus.PENDING
                    && payment != null
                    && payment.getPaymentStatus() == PaymentStatus.PENDING
                    && payment.getPaymentMethod() != PaymentMethod.COD
                    && !CheckoutService.isVietqrClaimed(order);
            case "PENDING_CONFIRM" -> (order.getStatus() == OrderStatus.PENDING
                    && payment != null
                    && (payment.getPaymentStatus() == PaymentStatus.PAID
                    || payment.getPaymentMethod() == PaymentMethod.COD
                    || CheckoutService.isVietqrClaimed(order)))
                    || order.getStatus() == OrderStatus.CONFIRMED;
            case "SHIPPING" -> order.getStatus() == OrderStatus.SHIPPING
                    || order.getStatus() == OrderStatus.DELIVERED;
            case "COMPLETED" -> order.getStatus() == OrderStatus.COMPLETED;
            case "CANCELLED" -> order.getStatus() == OrderStatus.CANCELLED;
            case "RETURNED" -> order.getStatus() == OrderStatus.RETURNED;
            default -> true;
        };
    }

    public record OrderCard(Orders order, List<OrderLineItem> lines,
                            LocalDateTime reviewDeadline,
                            boolean canReview, boolean canReturn,
                            boolean canConfirmReceived, boolean allReviewed,
                            Payment payment, boolean claimed, String claimedAt,
                            OrderRefund refund, boolean refundable,
                            String statusLabel, boolean returnPending) {
    }

    /** Ly do huy don trong modal huy don (theo mau Shopee). */
    public static final List<String> CANCEL_REASONS = List.of(
            "Muốn thay đổi địa chỉ giao hàng",
            "Muốn nhập/thay đổi mã Voucher",
            "Muốn thay đổi sản phẩm đơn hàng (size, số lượng...)",
            "Thủ tục thanh toán quá rắc rối",
            "Tìm thấy giá rẻ hơn ở chỗ khác",
            "Đổi ý, không muốn mua nữa",
            "Lý do khác");

    /** Tinh huong tra hang o buoc 1 modal tra hang (theo mau Shopee). */
    public static final String SITUATION_RECEIVED_DAMAGED = "RECEIVED_DAMAGED";
    public static final String SITUATION_NOT_RECEIVED = "NOT_RECEIVED";

    /** Ly do tra hang khi da nhan hang nhung hang co van de. */
    public static final List<String> RETURN_REASONS_DAMAGED = List.of(
            "Sản phẩm bị lỗi / hỏng",
            "Giao sai sản phẩm",
            "Sản phẩm không giống mô tả",
            "Sản phẩm hết hạn / gần hết hạn",
            "Lý do khác");

    /** Ly do tra hang khi chua nhan hang hoac nhan thieu hang. */
    public static final List<String> RETURN_REASONS_NOT_RECEIVED = List.of(
            "Chưa nhận được hàng",
            "Nhận thiếu hàng",
            "Lý do khác");

    public record RefundOption(String value, String label) {
    }

    /** Hinh thuc hoan tien: VNPAY chi hien khi don goc tra bang VNPay. */
    public static final List<RefundOption> REFUND_METHODS = List.of(
            new RefundOption("POINTS", "Hoàn vào ví điểm (nhận ngay)"),
            new RefundOption("BANK", "Chuyển khoản ngân hàng"),
            new RefundOption("MOMO", "Ví MoMo"),
            new RefundOption("VNPAY", "Hoàn về VNPay"));

    /** Gia tri "Lý do khác" trong ca 2 danh sach ly do (huy don + tra hang). */
    public static final String OTHER_REASON = "Lý do khác";

    private final UserRepository users;
    private final OrderRepository orders;
    private final OrderDetailRepository orderDetails;
    private final ReviewRepository reviews;
    private final ReviewMediaRepository reviewMedia;
    private final CustomerReviewService reviewService;
    private final AdminOrderService adminOrders;
    private final NotificationService notifications;
    private final VoucherRepository vouchers;
    private final PointTransactionRepository pointTransactions;
    private final VerificationService verification;
    private final CartService cartService;
    private final FileStorageService fileStorage;
    private final SkinQuizService skinService;
    private final SkinQuizResultRepository quizResults;
    private final SkinRoutineRepository routines;
    private final PasswordEncoder passwords;
    private final RefundService refunds;
    private final ReturnRequestService returnService;

    public AccountController(UserRepository users,
                             OrderRepository orders,
                             OrderDetailRepository orderDetails,
                             ReviewRepository reviews,
                             ReviewMediaRepository reviewMedia,
                             CustomerReviewService reviewService,
                             AdminOrderService adminOrders,
                             NotificationService notifications,
                             VoucherRepository vouchers,
                             PointTransactionRepository pointTransactions,
                             VerificationService verification,
                             CartService cartService,
                             FileStorageService fileStorage,
                             SkinQuizService skinService,
                             SkinQuizResultRepository quizResults,
                             SkinRoutineRepository routines,
                             PasswordEncoder passwords,
                             RefundService refunds,
                             ReturnRequestService returnService) {
        this.users = users;
        this.orders = orders;
        this.orderDetails = orderDetails;
        this.reviews = reviews;
        this.reviewMedia = reviewMedia;
        this.reviewService = reviewService;
        this.adminOrders = adminOrders;
        this.notifications = notifications;
        this.vouchers = vouchers;
        this.pointTransactions = pointTransactions;
        this.verification = verification;
        this.cartService = cartService;
        this.fileStorage = fileStorage;
        this.skinService = skinService;
        this.quizResults = quizResults;
        this.routines = routines;
        this.passwords = passwords;
        this.refunds = refunds;
        this.returnService = returnService;
    }

    private User currentUser(CustomUserDetails details) {
        return users.findById(details.getUser().getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản"));
    }

    @GetMapping
    public String account() {
        return "redirect:/account/profile";
    }

    // ---------- Ho so ----------

    @GetMapping("/profile")
    public String profile(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        User user = currentUser(details);
        if (!model.containsAttribute("profileForm")) {
            ProfileForm form = new ProfileForm();
            form.setFullName(user.getFullName());
            form.setPhone(user.getPhone());
            form.setGender(user.getGender() == null ? "" : user.getGender());
            if (user.getDateOfBirth() != null) {
                form.setBirthDay(String.valueOf(user.getDateOfBirth().getDayOfMonth()));
                form.setBirthMonth(String.valueOf(user.getDateOfBirth().getMonthValue()));
                form.setBirthYear(String.valueOf(user.getDateOfBirth().getYear()));
            }
            model.addAttribute("profileForm", form);
        }
        model.addAttribute("user", user);
        model.addAttribute("accountMenu", "profile");
        return "account/profile";
    }

    @PostMapping("/profile")
    public String updateProfile(@Valid @ModelAttribute("profileForm") ProfileForm form,
                                BindingResult result,
                                @AuthenticationPrincipal CustomUserDetails details,
                                Model model,
                                RedirectAttributes redirect) {
        User user = currentUser(details);
        // Ngay sinh: de trong ca 3 o = giu nguyen; nhap 1 o thi phai nhap du 3 o va dung ngay.
        boolean anyDob = (form.getBirthDay() != null && !form.getBirthDay().isBlank())
                || (form.getBirthMonth() != null && !form.getBirthMonth().isBlank())
                || (form.getBirthYear() != null && !form.getBirthYear().isBlank());
        LocalDate dob = user.getDateOfBirth();
        if (anyDob && !result.hasErrors()) {
            if (form.getBirthDay() == null || form.getBirthDay().isBlank()
                    || form.getBirthMonth() == null || form.getBirthMonth().isBlank()
                    || form.getBirthYear() == null || form.getBirthYear().isBlank()) {
                result.rejectValue("birthDay", "dob.incomplete", "Vui lòng chọn đủ ngày, tháng, năm sinh");
            } else {
                try {
                    dob = LocalDate.of(Integer.parseInt(form.getBirthYear()),
                            Integer.parseInt(form.getBirthMonth()),
                            Integer.parseInt(form.getBirthDay()));
                    if (dob.isAfter(LocalDate.now())) {
                        result.rejectValue("birthDay", "dob.future", "Ngày sinh không được ở tương lai");
                    }
                } catch (DateTimeException | NumberFormatException e) {
                    result.rejectValue("birthDay", "dob.invalid", "Ngày sinh không hợp lệ (ví dụ: tháng 2 không có ngày 30)");
                }
            }
        }
        if (result.hasErrors()) {
            model.addAttribute("user", user);
            model.addAttribute("accountMenu", "profile");
            return "account/profile";
        }
        // So dien thoai KHONG luu tu form Ho so: doi sdt qua muc rieng
        // "Doi so dien thoai" (xac thuc bang ma OTP gui toi so moi).
        user.setFullName(form.getFullName().trim());
        user.setGender(form.getGender() == null || form.getGender().isBlank() ? null : form.getGender());
        user.setDateOfBirth(dob);
        user.setUpdatedAt(LocalDateTime.now());
        users.save(user);
        redirect.addFlashAttribute("saved", true);
        return "redirect:/account/profile";
    }

    /** Tai anh dai dien: luu vao uploads/avatars, hien qua /uploads/** co san. */
    @PostMapping("/profile/avatar")
    public String updateAvatar(@RequestParam("avatar") MultipartFile avatar,
                               @AuthenticationPrincipal CustomUserDetails details,
                               RedirectAttributes redirect) {
        User user = currentUser(details);
        try {
            String url = fileStorage.store(avatar, "avatars", "user-" + user.getId());
            if (url == null) {
                redirect.addFlashAttribute("avatarError", "Vui lòng chọn một ảnh để tải lên");
                return "redirect:/account/profile";
            }
            user.setAvtUrl(url);
            user.setUpdatedAt(LocalDateTime.now());
            users.save(user);
            redirect.addFlashAttribute("saved", true);
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("avatarError", e.getMessage());
        }
        return "redirect:/account/profile";
    }

    // ---------- Doi so dien thoai (xac thuc bang ma OTP gui toi so moi) ----------

    /** Gui ma 6 so toi so dien thoai moi (tra ve JSON cho nut "Gui ma" o trang Ho so). */
    @Operation(summary = "Gui ma OTP doi so dien thoai", description = "Can dang nhap + CSRF token. Sai dinh dang: 400. Trung so: 409. Gui lai qua nhanh: 429.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Da gui ma"),
            @ApiResponse(responseCode = "400", description = "Sai dinh dang so dien thoai"),
            @ApiResponse(responseCode = "409", description = "So dien thoai da ton tai"),
            @ApiResponse(responseCode = "429", description = "Gui lai qua nhanh")
    })
    @PostMapping("/profile/phone/send-code")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendPhoneChangeCode(
            @RequestParam String newPhone,
            @AuthenticationPrincipal CustomUserDetails details) {
        String phone = newPhone == null ? "" : newPhone.trim();
        if (!phone.matches("^0\\d{9}$")) {
            return ResponseEntity.badRequest().body(Map.of("ok", false,
                    "error", "Số điện thoại phải bắt đầu bằng 0 và đủ 10 số"));
        }
        User user = currentUser(details);
        if (phone.equals(user.getPhone())) {
            return ResponseEntity.status(409).body(Map.of("ok", false, "error", "Đây đã là số điện thoại hiện tại của bạn"));
        }
        if (users.existsByPhone(phone)) {
            return ResponseEntity.status(409).body(Map.of("ok", false, "error", "Số điện thoại này đã được đăng ký"));
        }
        VerificationService.SendResult result =
                verification.sendCode(phone, VerificationService.Purpose.CHANGE_PHONE);
        if (!result.ok()) {
            // Gui lai qua nhanh (cooldown) -> 429; con lai (vd chi gui qua email) -> 400.
            int status = result.message() != null && result.message().startsWith("Vui lòng đợi") ? 429 : 400;
            return ResponseEntity.status(status).body(Map.of("ok", false, "error", result.message()));
        }
        return ResponseEntity.ok(Map.of("ok", true, "message", result.message()));
    }

    /** Xac nhan doi so: nhap dung ma OTP thi doi sdt (email ao phone_... doi theo). */
    @PostMapping("/profile/phone")
    public String changePhone(@RequestParam String newPhone,
                              @RequestParam String code,
                              @AuthenticationPrincipal CustomUserDetails details,
                              RedirectAttributes redirect) {
        String phone = newPhone == null ? "" : newPhone.trim();
        User user = currentUser(details);
        if (!phone.matches("^0\\d{9}$")) {
            redirect.addFlashAttribute("phoneError", "Số điện thoại phải bắt đầu bằng 0 và đủ 10 số");
            return "redirect:/account/profile";
        }
        if (phone.equals(user.getPhone())) {
            redirect.addFlashAttribute("phoneError", "Đây đã là số điện thoại hiện tại của bạn");
            return "redirect:/account/profile";
        }
        if (users.existsByPhone(phone)) {
            redirect.addFlashAttribute("phoneError", "Số điện thoại này đã được đăng ký");
            return "redirect:/account/profile";
        }
        if (!verification.verify(phone, code, VerificationService.Purpose.CHANGE_PHONE)) {
            redirect.addFlashAttribute("phoneError", "Mã xác thực không đúng hoặc đã hết hạn, vui lòng gửi lại mã mới");
            return "redirect:/account/profile";
        }
        String oldPhone = user.getPhone();
        user.setPhone(phone);
        // Tai khoan dang ky bang sdt co email ao phone_<sdt cu>@luminous.vn: doi theo sdt moi.
        if (oldPhone != null && ("phone_" + oldPhone + "@luminous.vn").equals(user.getEmail())) {
            user.setEmail("phone_" + phone + "@luminous.vn");
        }
        user.setUpdatedAt(LocalDateTime.now());
        users.save(user);
        redirect.addFlashAttribute("phoneChanged", phone);
        return "redirect:/account/profile";
    }

    // ---------- Doi mat khau ----------

    @GetMapping("/change-password")
    public String changePasswordForm(Model model) {
        if (!model.containsAttribute("passwordForm")) {
            model.addAttribute("passwordForm", new PasswordForm());
        }
        model.addAttribute("accountMenu", "change-password");
        return "account/change-password";
    }

    @PostMapping("/change-password")
    public String changePassword(@Valid @ModelAttribute("passwordForm") PasswordForm form,
                                 BindingResult result,
                                 @AuthenticationPrincipal CustomUserDetails details,
                                 Model model,
                                 RedirectAttributes redirect) {
        User user = currentUser(details);
        if (!result.hasErrors() && !passwords.matches(form.getCurrentPassword(), user.getPassword())) {
            result.rejectValue("currentPassword", "mismatch", "Mật khẩu hiện tại không đúng");
        }
        if (!result.hasErrors() && !form.getNewPassword().equals(form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "mismatch", "Mật khẩu nhập lại không khớp");
        }
        if (result.hasErrors()) {
            model.addAttribute("accountMenu", "change-password");
            return "account/change-password";
        }
        user.setPassword(passwords.encode(form.getNewPassword()));
        users.save(user);
        redirect.addFlashAttribute("changed", true);
        return "redirect:/account/change-password";
    }

    // ---------- Ket qua trac nghiem ----------

    @GetMapping("/skin-result")
    @Transactional(readOnly = true)
    public String skinResult(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        User user = currentUser(details);
        SkinQuizResult result = quizResults.findFirstByUserIdOrderByCompletedAtDesc(user.getId()).orElse(null);
        SkinRoutine routine = routines.findByUserId(user.getId()).orElse(null);
        model.addAttribute("user", user);
        model.addAttribute("result", result);
        model.addAttribute("routine", routine);
        model.addAttribute("accountMenu", "skin-result");
        if (routine != null) {
            model.addAttribute("skin", skinService.skinInfo(routine.getSkinType()));
            model.addAttribute("goalLabels", skinService.goalLabels(
                    routine.getGoals() == null || routine.getGoals().isBlank()
                            ? List.of() : List.of(routine.getGoals().split(","))));
            model.addAttribute("budgetLabel", skinService.budgetLabel(routine.getBudget()));
            List<RoutineStep> steps = skinService.loadSteps(routine);
            model.addAttribute("stepCount", steps.size());
            model.addAttribute("totalPriceText", NumberFormat.getInstance(new Locale("vi", "VN"))
                    .format(skinService.totalPrice(steps)) + "đ");
        } else if (result != null) {
            model.addAttribute("skin", skinService.skinInfo(result.getSkinType()));
        }
        return "account/skin-result";
    }

    // ---------- Don mua ----------

    @GetMapping("/orders")
    @Transactional(readOnly = true)
    public String myOrders(@RequestParam(defaultValue = "ALL") String tab,
                           @AuthenticationPrincipal CustomUserDetails details,
                           Model model) {
        User user = currentUser(details);
        OrderTab activeTab = tabOf(tab);
        List<Orders> all = orders.findByUserIdOrderByOrderDateDesc(user.getId());

        Map<Integer, Payment> paymentsByOrder = new LinkedHashMap<>();
        for (Orders order : all) {
            paymentsByOrder.put(order.getId(), adminOrders.paymentOf(order.getId()));
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        for (OrderTab t : TABS) {
            counts.put(t.key(), all.stream().filter(o -> matchesTab(t, o, paymentsByOrder)).count());
        }
        List<Orders> filtered = all.stream()
                .filter(o -> matchesTab(activeTab, o, paymentsByOrder)).toList();
        List<OrderCard> cards = new ArrayList<>();
        for (Orders order : filtered) {
            cards.add(cardOf(order, user.getId(), paymentsByOrder.get(order.getId())));
        }
        model.addAttribute("user", user);
        model.addAttribute("tabs", TABS);
        model.addAttribute("activeTab", activeTab);
        model.addAttribute("tabCounts", counts);
        model.addAttribute("orderCards", cards);
        // Du lieu cho modal huy don + modal tra hang (fragment account/fragments).
        model.addAttribute("cancelReasons", CANCEL_REASONS);
        model.addAttribute("refundMethods", REFUND_METHODS);
        model.addAttribute("returnReasonsDamaged", RETURN_REASONS_DAMAGED);
        model.addAttribute("returnReasonsNotReceived", RETURN_REASONS_NOT_RECEIVED);
        model.addAttribute("accountMenu", "orders");
        return "account/orders";
    }

    /** Chi tiet 1 don: bam vao ma don (hoac "Xem chi tiet") o trang Don mua. */
    @GetMapping("/orders/{id}")
    @Transactional(readOnly = true)
    public String orderDetail(@PathVariable Integer id,
                              @AuthenticationPrincipal CustomUserDetails details,
                              Model model) {
        Orders order = ownOrder(id, details);
        User user = currentUser(details);
        Payment payment = adminOrders.paymentOf(order.getId());
        model.addAttribute("user", user);
        model.addAttribute("card", cardOf(order, user.getId(), payment));
        // Thanh trang thai 5 buoc giong trang chi tiet don ben admin
        // (AdminOrderService.stepItems): label + moc thoi gian + trang thai
        // done/current/todo cua tung buoc. Nhan vien tao: don online thuong
        // khong co (hien "—"), don tai quay co ten admin tao.
        model.addAttribute("stepItems", AdminOrderService.stepItems(order));
        model.addAttribute("createdByName", adminOrders.createdByName(order.getCreatedBy()));
        model.addAttribute("paymentMethodLabel", adminOrders.paymentMethodLabel(order.getId()));
        model.addAttribute("refundable", RefundService.isRefundable(order, payment));
        refunds.refundOf(order.getId()).ifPresent(refund -> {
            model.addAttribute("refund", refund);
            model.addAttribute("refundHistory", refunds.historyOf(refund.getId()));
        });
        model.addAttribute("cancelReasons", CANCEL_REASONS);
        model.addAttribute("refundMethods", REFUND_METHODS);
        model.addAttribute("returnReasonsDamaged", RETURN_REASONS_DAMAGED);
        model.addAttribute("returnReasonsNotReceived", RETURN_REASONS_NOT_RECEIVED);
        model.addAttribute("paymentMethods", List.of(PaymentMethod.values()));
        returnService.latestFor(order.getId()).ifPresent(request -> {
            model.addAttribute("returnRequest", request);
            model.addAttribute("returnRequestMedia", returnService.mediaOf(request.getId()));
        });
        model.addAttribute("accountMenu", "orders");
        return "account/order-detail";
    }

    /** Doi phuong thuc thanh toan: chi don PENDING chua tra. */
    @PostMapping("/orders/{id}/payment-method")
    public String changePaymentMethod(@PathVariable Integer id,
                                      @RequestParam String method,
                                      @AuthenticationPrincipal CustomUserDetails details,
                                      RedirectAttributes redirect) {
        PaymentMethod target = PaymentMethod.from(method);
        var result = adminOrders.changePaymentMethod(id, details.getUser().getId(), target);
        switch (result) {
            case SUCCESS -> redirect.addFlashAttribute("orderOk",
                    "Đã đổi phương thức thanh toán thành " + target.label() + ".");
            case DEADLINE_PASSED -> redirect.addFlashAttribute("orderError",
                    "Đơn đã quá hạn thanh toán " + (target == null ? "bằng phương thức này" : target.label())
                            + ", chỉ đổi sang chuyển khoản ngân hàng hoặc COD được.");
            default -> redirect.addFlashAttribute("orderError",
                    "Không đổi được phương thức thanh toán của đơn này.");
        }
        return "redirect:/account/orders/" + id;
    }

    /**
     * Co nut gi tren the don: han 3 ngay tinh tu ngay giao (don tai quay:
     * ngay hoan thanh). Trong han thi duoc danh gia / tra hang / xac nhan
     * da nhan; het han thi don tu hoan thanh, khong danh gia / tra hang nua.
     */
    private OrderCard cardOf(Orders order, Integer userId, Payment payment) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deadline = OrderAutoCompleteService.reviewDeadline(order);
        boolean withinWindow = OrderAutoCompleteService.isWithinReviewWindow(order, now);
        boolean deliveredOrCompleted = order.getStatus() == OrderStatus.DELIVERED
                || order.getStatus() == OrderStatus.COMPLETED;
        List<OrderDetail> details = orderDetails.findByOrderIdOrderByIdAsc(order.getId());
        boolean allReviewed = true;
        if (!details.isEmpty()) {
            List<Integer> detailIds = details.stream().map(OrderDetail::getId).toList();
            var reviewedIds = reviews.findByOrderDetailIdIn(detailIds).stream()
                    .filter(r -> userId.equals(r.getUserId()))
                    .map(r -> r.getOrderDetail().getId())
                    .collect(java.util.stream.Collectors.toSet());
            allReviewed = reviewedIds.size() >= details.size();
        }
        return new OrderCard(order, linesOf(order.getId()), deadline,
                deliveredOrCompleted && withinWindow && !allReviewed,
                deliveredOrCompleted && withinWindow,
                order.getStatus() == OrderStatus.DELIVERED && withinWindow,
                allReviewed, payment,
                CheckoutService.isVietqrClaimed(order),
                CheckoutService.vietqrClaimedAt(order),
                refunds.refundOf(order.getId()).orElse(null),
                RefundService.isRefundable(order, payment),
                displayStatusLabel(order, payment),
                returnService.pendingFor(order.getId()).isPresent());
    }

    private List<OrderLineItem> linesOf(Integer orderId) {
        return orderDetails.findByOrderIdOrderByIdAsc(orderId).stream()
                .map(detail -> {
                    var variant = detail.getVariant();
                    var product = variant.getProduct();
                    String label = variant.getSize() != null ? variant.getSize() : variant.getSku();
                    if (variant.getShadeName() != null && !variant.getShadeName().isBlank()) {
                        label = label + " - " + variant.getShadeName();
                    }
                    return new OrderLineItem(detail.getId(), product.getName(), label,
                            ProductImage.imageFor(product),
                            detail.getQuantity(), detail.getUnitPrice(), detail.getTotalPrice());
                })
                .toList();
    }

    private Orders ownOrder(Integer id, CustomUserDetails details) {
        return orders.findByIdAndUserId(id, details.getUser().getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng của bạn"));
    }

    /**
     * Huy don: chi khi don chua giao (PENDING / CONFIRMED), chon ly do o modal.
     * 1 giao dich: doi trang thai (tra kho/diem/voucher + tao ban ghi hoan tien
     * PENDING neu don da tra) roi ap hinh thuc hoan tien khach da chon.
     */
    // Chu y: KHONG danh @Transactional o day. changeStatus va
    // applyCustomerChoice moi ham la 1 giao dich rieng. Neu controller giu
    // transaction ma bat loi (vd loi validate) roi tra ve binh thuong thi
    // luc commit Spring thay transaction da danh dau rollback-only va nem
    // UnexpectedRollbackException -> trang 500 thay cho thong bao loi dep.
    @PostMapping("/orders/{id}/cancel")
    public String cancelOrder(@PathVariable Integer id,
                              @RequestParam String reason,
                              @RequestParam(required = false) String customReason,
                              @RequestParam(required = false) String refundMethod,
                              @RequestParam(required = false) String refundBankName,
                              @RequestParam(required = false) String refundAccountNumber,
                              @RequestParam(required = false) String refundAccountHolder,
                              @RequestParam(required = false) String refundMomoPhone,
                              @AuthenticationPrincipal CustomUserDetails details,
                              RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            redirect.addFlashAttribute("orderError", "Đơn này đã qua giai đoạn hủy, vui lòng liên hệ shop");
            return "redirect:/account/orders";
        }
        String finalReason;
        try {
            finalReason = resolveReason(reason, customReason);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
            return "redirect:/account/orders";
        }
        Payment payment = adminOrders.paymentOf(order.getId());
        boolean refundable = RefundService.isRefundable(order, payment);
        RefundMethod method = refundable ? RefundMethod.from(refundMethod) : null;
        if (refundable && method == null) {
            redirect.addFlashAttribute("orderError", "Vui lòng chọn hình thức hoàn tiền");
            return "redirect:/account/orders";
        }
        try {
            adminOrders.changeStatus(id, "CANCELLED", finalReason);
            if (refundable) {
                refunds.applyCustomerChoice(order, payment, method,
                        refundBankName, refundAccountNumber, refundAccountHolder, refundMomoPhone);
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
            return "redirect:/account/orders";
        }
        if (refundable && method == RefundMethod.POINTS) {
            redirect.addFlashAttribute("orderOk", "Đã hủy đơn " + order.getOrderCode()
                    + ". Tiền hoàn đã được cộng vào ví điểm của bạn.");
        } else if (refundable) {
            redirect.addFlashAttribute("orderOk", "Đã hủy đơn " + order.getOrderCode()
                    + ". Yêu cầu hoàn tiền đã được ghi nhận, shop sẽ chuyển tiền và cập nhật chứng từ.");
        } else {
            redirect.addFlashAttribute("orderOk", "Đã hủy đơn " + order.getOrderCode());
        }
        return "redirect:/account/orders?tab=CANCELLED";
    }

    /** Ly do cuoi cung luu vao DB: muc co san, hoac chu khach tu nhap khi chon "Lý do khác". */
    private static String resolveReason(String reason, String customReason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng chọn lý do");
        }
        String value = reason.trim();
        if (OTHER_REASON.equals(value)) {
            if (customReason == null || customReason.isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập lý do của bạn");
            }
            if (customReason.trim().length() > 500) {
                throw new IllegalArgumentException("Lý do tối đa 500 ký tự");
            }
            return customReason.trim();
        }
        return value;
    }

    /** Ly do tra hang: phai thuoc danh sach cua dung tinh huong da chon. */
    private static String resolveReturnReason(String situation, String reason, String customReason) {
        if (!SITUATION_RECEIVED_DAMAGED.equals(situation) && !SITUATION_NOT_RECEIVED.equals(situation)) {
            throw new IllegalArgumentException("Vui lòng chọn tình huống bạn đang gặp");
        }
        List<String> allowed = SITUATION_RECEIVED_DAMAGED.equals(situation)
                ? RETURN_REASONS_DAMAGED : RETURN_REASONS_NOT_RECEIVED;
        if (reason == null || !allowed.contains(reason.trim())) {
            throw new IllegalArgumentException("Vui lòng chọn lý do trả hàng");
        }
        return resolveReason(reason, customReason);
    }

    /** Da nhan hang: don DELIVERED -> COMPLETED, chi trong 3 ngay sau khi giao. */
    @PostMapping("/orders/{id}/confirm-received")
    public String confirmReceived(@PathVariable Integer id,
                                  @AuthenticationPrincipal CustomUserDetails details,
                                  RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (order.getStatus() != OrderStatus.DELIVERED) {
            redirect.addFlashAttribute("orderError", "Đơn này chưa ở trạng thái đã giao");
            return "redirect:/account/orders";
        }
        if (!OrderAutoCompleteService.isWithinReviewWindow(order, LocalDateTime.now())) {
            redirect.addFlashAttribute("orderError", "Đã hết hạn 3 ngày xác nhận, đơn sẽ tự hoàn thành");
            return "redirect:/account/orders";
        }
        try {
            adminOrders.completeOrder(id);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
            return "redirect:/account/orders";
        }
        redirect.addFlashAttribute("orderOk", "Cảm ơn bạn đã xác nhận! Đơn " + order.getOrderCode() + " đã hoàn thành.");
        return "redirect:/account/orders?tab=COMPLETED";
    }

    /** Form yeu cau tra hang / hoan tien (du phong khi khong dung modal): chon tinh huong + ly do + hinh thuc hoan tien. */
    @GetMapping("/orders/{id}/return")
    @Transactional(readOnly = true)
    public String returnForm(@PathVariable Integer id,
                             @AuthenticationPrincipal CustomUserDetails details,
                             Model model, RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (!canReturn(order)) {
            redirect.addFlashAttribute("orderError", "Đơn này đã hết hạn trả hàng (3 ngày sau khi giao)");
            return "redirect:/account/orders";
        }
        if (returnService.pendingFor(order.getId()).isPresent()) {
            redirect.addFlashAttribute("orderError", "Đơn này đang có yêu cầu trả hàng chờ duyệt");
            return "redirect:/account/orders/" + id;
        }
        addReturnFormAttributes(model, order);
        return "account/return-form";
    }

    /**
     * Gui yeu cau tra hang: don DELIVERED / COMPLETED trong 3 ngay -> chi tao
     * ban ghi yeu cau PENDING (kem bang chung), don GIU NGUYEN trang thai cho
     * toi khi admin duyet. Duyet xong don moi sang RETURNED (tra kho/diem,
     * tao hoan tien). Khach huy yeu cau duoc khi con PENDING.
     */
    @PostMapping("/orders/{id}/return")
    public String returnOrder(@PathVariable Integer id,
                              @Valid @ModelAttribute("returnForm") ReturnForm form,
                              BindingResult result,
                              @RequestParam(value = "evidence", required = false) MultipartFile[] evidence,
                              @AuthenticationPrincipal CustomUserDetails details,
                              Model model, RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (!canReturn(order)) {
            redirect.addFlashAttribute("orderError", "Đơn này đã hết hạn trả hàng (3 ngày sau khi giao)");
            return "redirect:/account/orders";
        }
        if (result.hasErrors()) {
            addReturnFormAttributes(model, order);
            return "account/return-form";
        }
        String finalReason;
        try {
            finalReason = resolveReturnReason(form.getSituation(), form.getReason(), form.getCustomReason());
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
            return "redirect:/account/orders/" + id;
        }
        try {
            returnService.submit(order, currentUser(details), form, finalReason, evidence);
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
            return "redirect:/account/orders/" + id;
        }
        redirect.addFlashAttribute("orderOk", "Đã gửi yêu cầu trả hàng cho đơn " + order.getOrderCode()
                + ". Shop sẽ duyệt và liên hệ với bạn.");
        return "redirect:/account/orders/" + id;
    }

    /** Khach huy yeu cau tra hang cua minh khi con cho duyet. */
    @PostMapping("/orders/{id}/return/cancel")
    public String cancelReturnRequest(@PathVariable Integer id,
                                      @AuthenticationPrincipal CustomUserDetails details,
                                      RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        try {
            returnService.cancel(order.getId(), details.getUser().getId());
            redirect.addFlashAttribute("orderOk",
                    "Đã hủy yêu cầu trả hàng cho đơn " + order.getOrderCode() + ".");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("orderError", e.getMessage());
        }
        return "redirect:/account/orders/" + id;
    }

    private void addReturnFormAttributes(Model model, Orders order) {
        Payment payment = adminOrders.paymentOf(order.getId());
        model.addAttribute("order", order);
        model.addAttribute("lines", linesOf(order.getId()));
        if (!model.containsAttribute("returnForm")) {
            model.addAttribute("returnForm", new ReturnForm());
        }
        model.addAttribute("returnReasonsDamaged", RETURN_REASONS_DAMAGED);
        model.addAttribute("returnReasonsNotReceived", RETURN_REASONS_NOT_RECEIVED);
        model.addAttribute("refundMethods", REFUND_METHODS);
        model.addAttribute("refundable", RefundService.isRefundable(order, payment));
        model.addAttribute("paymentMethod", payment == null ? null : payment.getPaymentMethod());
        model.addAttribute("reviewDeadline", OrderAutoCompleteService.reviewDeadline(order));
        model.addAttribute("accountMenu", "orders");
    }

    private boolean canReturn(Orders order) {
        boolean deliveredOrCompleted = order.getStatus() == OrderStatus.DELIVERED
                || order.getStatus() == OrderStatus.COMPLETED;
        return deliveredOrCompleted
                && OrderAutoCompleteService.isWithinReviewWindow(order, LocalDateTime.now());
    }

    /** Trang danh gia don: moi san pham trong don danh gia 1 lan, +200 diem / san pham. */
    public record ReviewLine(Integer detailId, String productName, String variantLabel,
                             String imageUrl, Integer quantity, Review review,
                             List<String> imageUrls, List<String> videoUrls) {
    }

    @GetMapping("/orders/{id}/review")
    @Transactional(readOnly = true)
    public String reviewForm(@PathVariable Integer id,
                             @AuthenticationPrincipal CustomUserDetails details,
                             Model model, RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (!canReview(order)) {
            redirect.addFlashAttribute("orderError", "Đơn này đã hết hạn đánh giá (3 ngày sau khi giao)");
            return "redirect:/account/orders";
        }
        User user = currentUser(details);
        List<OrderDetail> orderDetailsList = orderDetails.findByOrderIdOrderByIdAsc(order.getId());
        List<Integer> detailIds = orderDetailsList.stream().map(OrderDetail::getId).toList();
        Map<Integer, Review> reviewedByDetail = detailIds.isEmpty() ? Map.of()
                : reviews.findByOrderDetailIdIn(detailIds).stream()
                        .filter(r -> user.getId().equals(r.getUserId()))
                        .collect(java.util.stream.Collectors.toMap(
                                r -> r.getOrderDetail().getId(), r -> r, (a, b) -> a));
        List<Integer> reviewedIds = reviewedByDetail.values().stream().map(Review::getId).toList();
        Map<Integer, List<String>> imagesByReview = new java.util.HashMap<>();
        Map<Integer, List<String>> videosByReview = new java.util.HashMap<>();
        if (!reviewedIds.isEmpty()) {
            var mediaByReview = reviewMedia.findByReviewIdIn(reviewedIds).stream()
                    .collect(java.util.stream.Collectors.groupingBy(m -> m.getReview().getId()));
            for (var e : mediaByReview.entrySet()) {
                imagesByReview.put(e.getKey(), e.getValue().stream()
                        .filter(m -> "IMAGE".equals(m.getMediaType()))
                        .map(com.luminous.model.ReviewMedia::getMediaUrl).toList());
                videosByReview.put(e.getKey(), e.getValue().stream()
                        .filter(m -> "VIDEO".equals(m.getMediaType()))
                        .map(com.luminous.model.ReviewMedia::getMediaUrl).toList());
            }
        }
        List<ReviewLine> lines = orderDetailsList.stream().map(detail -> {
            var variant = detail.getVariant();
            var product = variant.getProduct();
            String label = variant.getSize() != null ? variant.getSize() : variant.getSku();
            if (variant.getShadeName() != null && !variant.getShadeName().isBlank()) {
                label = label + " - " + variant.getShadeName();
            }
            Review done = reviewedByDetail.get(detail.getId());
            return new ReviewLine(detail.getId(), product.getName(), label,
                    ProductImage.imageFor(product), detail.getQuantity(), done,
                    done == null ? List.of() : imagesByReview.getOrDefault(done.getId(), List.of()),
                    done == null ? List.of() : videosByReview.getOrDefault(done.getId(), List.of()));
        }).toList();
        model.addAttribute("user", user);
        model.addAttribute("order", order);
        model.addAttribute("reviewLines", lines);
        ReviewBatchForm batchForm = new ReviewBatchForm();
        lines.forEach(l -> {
            ReviewBatchForm.ReviewItemForm item = new ReviewBatchForm.ReviewItemForm();
            item.setDetailId(l.detailId());
            item.setShowName(true);
            batchForm.getItems().add(item);
        });
        model.addAttribute("reviewBatchForm", batchForm);
        model.addAttribute("reviewDeadline", OrderAutoCompleteService.reviewDeadline(order));
        model.addAttribute("accountMenu", "orders");
        return "account/review-form";
    }

    /**
     * Gui danh gia ca don 1 lan (kieu Shopee): chi gui nhung san pham da chon
     * sao; moi san pham 1 lan, +200 diem / san pham; kem toi da 5 anh + 1 video.
     */
    @PostMapping("/orders/{id}/review")
    public String submitReviews(@PathVariable Integer id,
                                @ModelAttribute("reviewBatchForm") ReviewBatchForm form,
                                @AuthenticationPrincipal CustomUserDetails details,
                                RedirectAttributes redirect) {
        Orders order = ownOrder(id, details);
        if (!canReview(order)) {
            redirect.addFlashAttribute("orderError", "Đơn này đã hết hạn đánh giá (3 ngày sau khi giao)");
            return "redirect:/account/orders";
        }
        int done = 0;
        String lastError = null;
        for (ReviewBatchForm.ReviewItemForm item : form.getItems()) {
            if (item.getRating() == null) {
                continue;
            }
            OrderDetail detail = orderDetails.findById(item.getDetailId()).orElse(null);
            if (detail == null || !id.equals(detail.getOrderId())) {
                continue;
            }
            try {
                reviewService.submitReviewWithMedia(details.getUser().getId(), item.getDetailId(),
                        item.getRating(), item.getComment(), !item.isShowName(),
                        item.getImages(), item.getVideo());
                done++;
            } catch (IllegalArgumentException e) {
                lastError = e.getMessage();
            }
        }
        if (done == 0) {
            redirect.addFlashAttribute("orderError",
                    lastError != null ? lastError : "Vui lòng chọn sao cho ít nhất 1 sản phẩm");
            return "redirect:/account/orders/" + id + "/review";
        }
        // Ve trang chi tiet don + hien hop "Danh gia thanh cong"; bam OK thi
        // ve trang Don mua (xem popup o account/order-detail.html).
        redirect.addFlashAttribute("reviewSuccess", true);
        redirect.addFlashAttribute("reviewSuccessCount", done);
        redirect.addFlashAttribute("reviewSuccessPoints", done * CustomerReviewService.REVIEW_REWARD_POINTS);
        return "redirect:/account/orders/" + id;
    }

    private boolean canReview(Orders order) {
        boolean deliveredOrCompleted = order.getStatus() == OrderStatus.DELIVERED
                || order.getStatus() == OrderStatus.COMPLETED;
        return deliveredOrCompleted
                && OrderAutoCompleteService.isWithinReviewWindow(order, LocalDateTime.now());
    }

    /** Mua lai: them moi san pham trong don vao gio (moi loai 1 cai), bien the het hang thi bo qua. */
    @PostMapping("/orders/{id}/buy-again")
    public String buyAgain(@PathVariable Integer id,
                           @AuthenticationPrincipal CustomUserDetails details) {
        User user = currentUser(details);
        Orders order = ownOrder(id, details);
        orderDetails.findByOrderIdOrderByIdAsc(order.getId()).stream()
                .map(detail -> detail.getVariant().getId())
                .distinct()
                .forEach(variantId -> cartService.addItem(user, variantId, 1));
        return "redirect:/cart";
    }

    // ---------- Thong bao / Kho Voucher / Diem Thuong ----------

    @GetMapping("/notifications")
    public String notifications(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        User user = currentUser(details);
        notifications.ensureSeededFromOrders(user);
        model.addAttribute("user", user);
        model.addAttribute("notificationList", notifications.listForUser(user.getId()));
        model.addAttribute("unread", notifications.unreadCount(user.getId()));
        model.addAttribute("accountMenu", "notifications");
        return "account/notifications";
    }

    /** Danh dau tat ca la da doc. */
    @PostMapping("/notifications/read-all")
    public String readAllNotifications(@AuthenticationPrincipal CustomUserDetails details) {
        notifications.markAllRead(details.getUser().getId());
        return "redirect:/account/notifications";
    }

    /** Xoa nhieu thong bao da chon (chi xoa thong bao cua chinh tai khoan). */
    @PostMapping("/notifications/delete")
    public String deleteNotifications(@AuthenticationPrincipal CustomUserDetails details,
                                      @RequestParam(required = false) List<Integer> ids) {
        notifications.deleteForUser(details.getUser().getId(), ids);
        return "redirect:/account/notifications";
    }

    /** Bam vao 1 thong bao: danh dau da doc roi mo link cua no. */
    @GetMapping("/notifications/{id}/open")
    public String openNotification(@PathVariable Integer id,
                                   @AuthenticationPrincipal CustomUserDetails details) {
        Notification n = notifications.listForUser(details.getUser().getId()).stream()
                .filter(x -> id.equals(x.getId())).findFirst().orElse(null);
        if (n == null) {
            return "redirect:/account/notifications";
        }
        notifications.markRead(details.getUser().getId(), id);
        return "redirect:" + (n.getLink() != null && n.getLink().startsWith("/") ? n.getLink() : "/account/notifications");
    }

    /** Kho Voucher: cac ma giam gia dang mo (khach tu nhap ma o trang thanh toan). */
    @GetMapping("/vouchers")
    public String vouchers(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        User user = currentUser(details);
        LocalDateTime now = LocalDateTime.now();
        List<Voucher> all = vouchers.findByIsActiveTrueOrderByEndDateAsc();
        List<Voucher> available = new ArrayList<>();
        List<Voucher> expired = new ArrayList<>();
        for (Voucher v : all) {
            boolean outOfDate = (v.getStartDate() != null && v.getStartDate().isAfter(now))
                    || (v.getEndDate() != null && v.getEndDate().isBefore(now));
            boolean outOfStock = v.getUsageLimit() != null && v.getUsedCount() != null
                    && v.getUsedCount() >= v.getUsageLimit();
            (outOfDate || outOfStock ? expired : available).add(v);
        }
        model.addAttribute("user", user);
        model.addAttribute("availableVouchers", available);
        model.addAttribute("expiredVouchers", expired);
        model.addAttribute("accountMenu", "vouchers");
        return "account/vouchers";
    }

    /** Dung ngay 1 voucher: luu ma vao session roi sang gio hang de thanh toan. */
    @PostMapping("/vouchers/{id}/use")
    public String useVoucher(@PathVariable Integer id, HttpSession session,
                             RedirectAttributes redirect) {
        Voucher v = vouchers.findById(id).orElse(null);
        if (v == null || !Boolean.TRUE.equals(v.getIsActive())) {
            redirect.addFlashAttribute("voucherError", "Voucher này không còn hiệu lực");
            return "redirect:/account/vouchers";
        }
        session.setAttribute(CartService.SESSION_VOUCHER_CODE, v.getVoucherCode());
        redirect.addFlashAttribute("voucherOk", "Đã áp mã " + v.getVoucherCode() + " cho đơn hàng tiếp theo");
        return "redirect:/cart";
    }

    /** Diem Thuong: so du + lich su cong/tru diem + cach kiem diem. */
    @GetMapping("/points")
    public String points(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        User user = currentUser(details);
        model.addAttribute("user", user);
        model.addAttribute("pointBalance", user.getPointBalance() == null ? 0 : user.getPointBalance());
        model.addAttribute("pointHistory",
                pointTransactions.findByUserIdOrderByCreatedAtDesc(user.getId()));
        model.addAttribute("accountMenu", "points");
        return "account/points";
    }
}
