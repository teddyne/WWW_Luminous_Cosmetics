package com.luminous.controller.api;

import com.luminous.dto.DashboardStats;
import com.luminous.dto.OrderRow;
import com.luminous.dto.TopProductRow;
import com.luminous.dto.api.OrderResponse;
import com.luminous.dto.api.PageResponse;
import com.luminous.model.Orders;
import com.luminous.repository.order.OrderRepository;
import com.luminous.service.admin.AdminDashboardService;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.shop.CheckoutService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** API cho admin (chi doc). SecurityConfig chan: chi ROLE_ADMIN moi goi duoc. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "Admin - Orders", description = "Quan ly don hang va thong ke (ADMIN, chi doc)")
public class AdminApiController {

    private final AdminOrderService adminOrders;
    private final AdminDashboardService dashboard;
    private final OrderRepository orders;
    private final CheckoutService checkoutService;

    @Operation(summary = "Danh sach don hang (admin)", description = "status: PENDING, CONFIRMED, SHIPPING, DELIVERED, COMPLETED, CANCELLED, RETURNED. q: tim theo ma don / ten / SDT.")
    @ApiResponse(responseCode = "200", description = "Danh sach don hang")
    @GetMapping("/orders")
    public ResponseEntity<PageResponse<OrderRow>> listOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(PageResponse.of(adminOrders.page(status, q, null, null, null, page, size)));
    }

    @Operation(summary = "Chi tiet don hang (admin)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Chi tiet don hang"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay don hang")
    })
    @GetMapping("/orders/{code}")
    public ResponseEntity<OrderResponse> orderDetail(@PathVariable String code) {
        Orders order = orders.findByOrderCode(code)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng."));
        return ResponseEntity.ok(OrderResponse.detail(
                adminOrders.detail(order.getId()),
                checkoutService.detailsOf(order.getId()),
                checkoutService.paymentOf(order.getId()).orElse(null)));
    }

    @Operation(summary = "Thong ke tong quan (admin)", description = "Doanh thu hom nay (don COMPLETED), so don cho xu ly, khach moi 30 ngay, tong san pham, top 5 ban chay, doanh thu 30 ngay gan nhat.")
    @ApiResponse(responseCode = "200", description = "Thong ke")
    @GetMapping("/stats")
    public ResponseEntity<Map<String, Object>> stats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        LocalDate target = day == null ? LocalDate.now() : day;
        var series = dashboard.revenueSeries("day", target, null, null);
        BigDecimal todayRevenue = series.isEmpty()
                ? BigDecimal.ZERO
                : series.get(series.size() - 1).value();
        DashboardStats stats = dashboard.stats(todayRevenue);
        List<TopProductRow> topSellers = dashboard.topSellers(5);
        return ResponseEntity.ok(Map.of(
                "day", target.toString(),
                "revenueToday", stats.revenue(),
                "pendingOrders", stats.newOrders(),
                "newCustomers30Days", stats.newCustomers(),
                "totalProducts", stats.totalProducts(),
                "topSellers", topSellers,
                "revenueLast30Days", series));
    }
}
