package com.luminous.controller.api;

import com.luminous.dto.CartLine;
import com.luminous.dto.api.VoucherResponse;
import com.luminous.model.User;
import com.luminous.model.Voucher;
import com.luminous.model.enums.VoucherApplicableScope;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.service.shop.CartService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** API voucher (chi doc + kiem tra ma). Ap dung that van o buoc dat don (/api/orders, voucherCode). */
@RestController
@RequestMapping("/api/vouchers")
@RequiredArgsConstructor
@Tag(name = "Vouchers", description = "Danh sach voucher, kiem tra ma giam gia")
public class VoucherApiController {

    private final VoucherRepository vouchers;
    private final CartService cartService;

    public record ValidateVoucherRequest(
            @NotBlank(message = "Vui lòng nhập mã giảm giá.") String code) {
    }

    @Operation(summary = "Voucher dang hoat dong", description = "Chi ma dang bat, chua het han.")
    @ApiResponse(responseCode = "200", description = "Danh sach voucher")
    @GetMapping
    public ResponseEntity<List<VoucherResponse>> list() {
        LocalDateTime now = LocalDateTime.now();
        return ResponseEntity.ok(vouchers.findByIsActiveTrueOrderByEndDateAsc().stream()
                .filter(voucher -> voucher.getEndDate() == null || !now.isAfter(voucher.getEndDate()))
                .map(VoucherResponse::from)
                .toList());
    }

    @Operation(summary = "Kiem tra ma giam gia", description = "Kiem tra theo gio hang hien tai cua khach (neu co): ma chi giam phi ship thi bao o message, khong tinh vao discount.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ma hop le, kem so tien duoc giam tren gio hien tai"),
            @ApiResponse(responseCode = "404", description = "Khong co ma nay"),
            @ApiResponse(responseCode = "409", description = "Ma het han, het luot, chua toi thoi gian, khong ap dung cho gio hien tai")
    })
    @PostMapping("/validate")
    public ResponseEntity<Map<String, Object>> validate(@Valid @RequestBody ValidateVoucherRequest request,
                                                        Authentication auth, HttpSession session) {
        if (request == null || request.code() == null || request.code().isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập mã giảm giá.");
        }
        Voucher voucher = cartService.findVoucherByCode(request.code().trim())
                .orElseThrow(() -> new NoSuchElementException("Mã giảm giá không tồn tại."));
        LocalDateTime now = LocalDateTime.now();
        if (!Boolean.TRUE.equals(voucher.getIsActive())) {
            throw new IllegalStateException("Mã giảm giá đã bị vô hiệu hoá.");
        }
        if (voucher.getStartDate() != null && now.isBefore(voucher.getStartDate())) {
            throw new IllegalStateException("Mã giảm giá chưa tới thời gian áp dụng.");
        }
        if (voucher.getEndDate() != null && now.isAfter(voucher.getEndDate())) {
            throw new IllegalStateException("Mã giảm giá đã hết hạn.");
        }
        if (voucher.getUsedCount() != null && voucher.getUsageLimit() != null
                && voucher.getUsedCount() >= voucher.getUsageLimit()) {
            throw new IllegalStateException("Mã giảm giá đã hết lượt sử dụng.");
        }
        // Ma giam phi ship: validateVoucher tra ve cau thong bao (khong phai loi)
        // nen xu ly rieng, khong nem 409.
        if (voucher.getApplicableScope() == VoucherApplicableScope.SHIPPING) {
            return ResponseEntity.ok(Map.of(
                    "voucher", VoucherResponse.from(voucher),
                    "discountAmount", BigDecimal.ZERO,
                    "message", "Mã này chỉ giảm phí vận chuyển, sẽ áp dụng ở bước thanh toán."));
        }
        User user = ApiAuth.currentUser(auth);
        List<CartLine> lines = user != null ? cartService.lines(user) : cartService.guestLines(session);
        String problem = lines.isEmpty() ? null : cartService.validateVoucher(voucher, lines, now);
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        BigDecimal discount = lines.isEmpty() ? BigDecimal.ZERO : cartService.discountFor(voucher, lines);
        return ResponseEntity.ok(Map.of(
                "voucher", VoucherResponse.from(voucher),
                "discountAmount", discount,
                "message", lines.isEmpty()
                        ? "Mã hợp lệ. Số tiền giảm sẽ tính theo giỏ hàng lúc đặt đơn."
                        : "Mã hợp lệ."));
    }
}
