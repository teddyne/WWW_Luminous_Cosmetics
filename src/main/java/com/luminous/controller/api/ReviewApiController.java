package com.luminous.controller.api;

import com.luminous.model.OrderDetail;
import com.luminous.model.Orders;
import com.luminous.model.User;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.OrderRepository;
import com.luminous.service.account.CustomerReviewService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * API danh gia san pham. Chi danh gia duoc mon minh DA MUA: orderDetailId
 * phai thuoc ve 1 don cua chinh khach va dung san pham o duong dan.
 * Khong upload anh/video qua API nay (form web moi co); danh gia qua API
 * chi co sao + binh luan. Moi mon trong don chi danh gia 1 lan, +200 diem.
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
@Tag(name = "Reviews", description = "Danh gia san pham da mua")
public class ReviewApiController {

    private final CustomerReviewService reviewService;
    private final OrderDetailRepository orderDetails;
    private final OrderRepository orders;

    public record CreateReviewRequest(
            @NotNull(message = "Thiếu sản phẩm trong đơn cần đánh giá.") Integer orderDetailId,
            @NotNull(message = "Vui lòng chọn số sao từ 1 đến 5.")
            @Min(value = 1, message = "Vui lòng chọn số sao từ 1 đến 5.")
            @Max(value = 5, message = "Vui lòng chọn số sao từ 1 đến 5.") Integer rating,
            String comment,
            Boolean anonymous) {
    }

    @Operation(summary = "Danh gia san pham da mua", description = "rating 1-5. orderDetailId: dong san pham trong don hang cua ban (xem GET /api/orders/{code}).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Da gui danh gia (+200 diem)"),
            @ApiResponse(responseCode = "400", description = "Thieu orderDetailId/rating, rating ngoai 1-5, da danh gia mon nay roi"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay mon nay trong don cua ban")
    })
    @PostMapping("/{id}/reviews")
    public ResponseEntity<Map<String, Object>> createReview(@PathVariable Integer id,
                                                            @Valid @RequestBody CreateReviewRequest request,
                                                            Authentication auth) {
        User user = ApiAuth.requireUser(auth);
        if (request == null || request.orderDetailId() == null) {
            throw new IllegalArgumentException("Thiếu sản phẩm trong đơn cần đánh giá.");
        }
        if (request.rating() == null || request.rating() < 1 || request.rating() > 5) {
            throw new IllegalArgumentException("Vui lòng chọn số sao từ 1 đến 5.");
        }
        OrderDetail detail = orderDetails.findById(request.orderDetailId())
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm trong đơn."));
        if (detail.getVariant() == null || detail.getVariant().getProduct() == null
                || !id.equals(detail.getVariant().getProduct().getId())) {
            throw new NoSuchElementException("Không tìm thấy sản phẩm trong đơn.");
        }
        Orders order = orders.findById(detail.getOrderId())
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm trong đơn."));
        if (order.getUser() == null || !order.getUser().getId().equals(user.getId())) {
            throw new NoSuchElementException("Không tìm thấy sản phẩm trong đơn.");
        }
        var review = reviewService.submitReviewWithMedia(
                user.getId(),
                request.orderDetailId(),
                request.rating().byteValue(),
                request.comment(),
                Boolean.TRUE.equals(request.anonymous()),
                null,
                null);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "ok", true,
                "reviewId", review.getId(),
                "rating", review.getRating(),
                "message", "Cảm ơn bạn đã đánh giá. Bạn được cộng 200 điểm."));
    }
}
