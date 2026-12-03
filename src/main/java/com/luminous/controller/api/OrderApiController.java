package com.luminous.controller.api;

import com.luminous.dto.api.OrderResponse;
import com.luminous.dto.api.PageResponse;
import com.luminous.model.Orders;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.repository.order.OrderRepository;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.shop.CheckoutService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * API don hang cho khach. Dat don dung lai CheckoutService.placeOrder
 * cua trang /checkout/submit (tru kho, tru diem/voucher, chong trung don
 * bang idempotencyKey, chot gia bang expectedTotal) nen logic giong het
 * dat don tren web. Huy don dung AdminOrderService.changeStatus: tra kho,
 * tra diem/voucher, tao ban ghi hoan tien PENDING neu don da tra truoc.
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Tag(name = "Orders", description = "Dat don, xem don, huy don, trang thai thanh toan")
public class OrderApiController {

    private final CheckoutService checkoutService;
    private final OrderRepository orders;
    private final AdminOrderService adminOrders;

    public record CreateOrderRequest(
            @NotEmpty(message = "Bạn chưa chọn sản phẩm nào để đặt hàng.") List<Integer> selectedVariantIds,
            @NotNull(message = "Bạn chưa chọn địa chỉ giao hàng.") Integer addressId,
            String deliverySlot,
            String note,
            @Min(value = 0, message = "Số điểm sử dụng không được âm.") Integer usePoints,
            @NotBlank(message = "Bạn chưa chọn phương thức thanh toán.") String paymentMethod,
            String voucherCode,
            String idempotencyKey,
            BigDecimal expectedTotal) {
    }

    public record CancelOrderRequest(
            @NotBlank(message = "Vui lòng nhập lý do hủy đơn hàng.") String reason) {
    }

    @Operation(summary = "Dat don tu gio hang", description = "selectedVariantIds: cac bien the da chon trong gio. paymentMethod: COD, MOMO, VNPAY, BANK_TRANSFER. addressId: dia chi da luu cua khach.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Dat don thanh cong"),
            @ApiResponse(responseCode = "400", description = "Thieu san pham/dia chi/phuong thuc, het hang, voucher/diem khong hop le"),
            @ApiResponse(responseCode = "409", description = "Trung don (idempotencyKey da dung) hoac kho khong du")
    })
    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(@Valid @RequestBody CreateOrderRequest request,
                                                     Authentication auth) {
        User user = ApiAuth.requireUser(auth);
        if (request == null || request.selectedVariantIds() == null || request.selectedVariantIds().isEmpty()) {
            throw new IllegalArgumentException("Bạn chưa chọn sản phẩm nào để đặt hàng.");
        }
        PaymentMethod method = PaymentMethod.from(request.paymentMethod());
        if (method == null) {
            throw new IllegalArgumentException("Bạn chưa chọn phương thức thanh toán.");
        }
        var placed = checkoutService.placeOrder(
                user,
                request.selectedVariantIds(),
                request.addressId(),
                request.deliverySlot(),
                request.note(),
                request.usePoints() == null ? 0 : request.usePoints(),
                method,
                request.voucherCode(),
                request.idempotencyKey(),
                request.expectedTotal());
        var order = placed.order();
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.detail(
                order,
                checkoutService.detailsOf(order.getId()),
                checkoutService.paymentOf(order.getId()).orElse(null)));
    }

    @Operation(summary = "Don hang cua toi", description = "status: PENDING, CONFIRMED, SHIPPING, DELIVERED, COMPLETED, CANCELLED, RETURNED (de trong = tat ca).")
    @ApiResponse(responseCode = "200", description = "Danh sach don hang")
    @GetMapping
    public ResponseEntity<PageResponse<OrderResponse>> myOrders(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            Authentication auth) {
        User user = ApiAuth.requireUser(auth);
        OrderStatus filter = OrderStatus.from(status);
        List<Orders> all = orders.findByUserIdOrderByOrderDateDesc(user.getId());
        List<OrderResponse> content = all.stream()
                .filter(order -> filter == null || order.getStatus() == filter)
                .map(OrderResponse::summary)
                .toList();
        int safeSize = size <= 0 ? 10 : size;
        int safePage = Math.max(0, page);
        int from = Math.min(safePage * safeSize, content.size());
        int to = Math.min(from + safeSize, content.size());
        return ResponseEntity.ok(PageResponse.of(content.subList(from, to), safePage, safeSize, content.size()));
    }

    @Operation(summary = "Chi tiet don hang", description = "Chi xem duoc don cua chinh minh (admin xem duoc don bat ky).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Chi tiet don hang"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay don hang")
    })
    @GetMapping("/{code}")
    public ResponseEntity<OrderResponse> detail(@PathVariable String code, Authentication auth) {
        Orders order = ownOrder(code, auth);
        return ResponseEntity.ok(OrderResponse.detail(
                order,
                checkoutService.detailsOf(order.getId()),
                checkoutService.paymentOf(order.getId()).orElse(null)));
    }

    @Operation(summary = "Trang thai thanh toan cua don", description = "Phuong thuc, so tien, ma giao dich, luc tra.")
    @ApiResponse(responseCode = "404", description = "Khong tim thay don hang hoac don chua co ban ghi thanh toan")
    @GetMapping("/{code}/payment")
    public ResponseEntity<OrderResponse.PaymentResponse> payment(@PathVariable String code, Authentication auth) {
        Orders order = ownOrder(code, auth);
        var payment = checkoutService.paymentOf(order.getId())
                .orElseThrow(() -> new NoSuchElementException("Đơn hàng chưa có thông tin thanh toán."));
        return ResponseEntity.ok(new OrderResponse.PaymentResponse(
                payment.getPaymentMethod() != null ? payment.getPaymentMethod().name() : null,
                payment.getPaymentMethod() != null ? payment.getPaymentMethod().label() : null,
                payment.getPaymentStatus() != null ? payment.getPaymentStatus().name() : null,
                payment.getAmount(),
                payment.getTransactionCode(),
                payment.getPaidAt()));
    }

    @Operation(summary = "Huy don hang", description = "Chi huy duoc don PENDING/CONFIRMED. Huy xong tra kho + tra diem/voucher da dung; don da tra truoc thi co ban ghi hoan tien PENDING (xem trang thai thanh toan).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Da huy don"),
            @ApiResponse(responseCode = "400", description = "Thieu ly do huy"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay don hang"),
            @ApiResponse(responseCode = "409", description = "Don da qua giai doan huy")
    })
    @PostMapping("/{code}/cancel")
    public ResponseEntity<OrderResponse> cancel(@PathVariable String code,
                                                @Valid @RequestBody(required = false) CancelOrderRequest request,
                                                Authentication auth) {
        Orders order = ownOrder(code, auth);
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new IllegalStateException("Đơn này đã qua giai đoạn hủy, vui lòng liên hệ shop.");
        }
        String reason = request == null ? null : request.reason();
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do hủy đơn hàng.");
        }
        adminOrders.changeStatus(order.getId(), "CANCELLED", reason.trim());
        Orders updated = orders.findById(order.getId())
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng."));
        return ResponseEntity.ok(OrderResponse.detail(
                updated,
                checkoutService.detailsOf(updated.getId()),
                checkoutService.paymentOf(updated.getId()).orElse(null)));
    }

    /** Don cua chinh minh; admin duoc xem don bat ky. Khong phai don cua minh thi tra 404 (khong lo thong tin). */
    private Orders ownOrder(String code, Authentication auth) {
        User user = ApiAuth.requireUser(auth);
        Orders order = orders.findByOrderCode(code)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng."));
        if (!ApiAuth.isAdmin(auth)
                && (order.getUser() == null || !order.getUser().getId().equals(user.getId()))) {
            throw new NoSuchElementException("Không tìm thấy đơn hàng.");
        }
        return order;
    }
}
