package com.luminous.controller.api;

import com.luminous.dto.CartLine;
import com.luminous.dto.api.CartResponse;
import com.luminous.model.User;
import com.luminous.service.product.ProductService;
import com.luminous.service.shop.CartService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * API gio hang. Dang nhap thi dung gio cua user, khach thi dung gio guest
 * theo session (giong trang /cart). Them/sua/xoa deu tra ve toan bo gio
 * sau khi doi de client khoi goi lai GET.
 */
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
@Tag(name = "Cart", description = "Gio hang: xem, them, sua so luong, xoa")
public class CartApiController {

    private final CartService cartService;
    private final ProductService productService;

    public record AddItemRequest(
            @NotNull(message = "Thiếu sản phẩm cần thêm vào giỏ.") Integer variantId,
            @Min(value = 1, message = "Số lượng phải từ 1 trở lên.") Integer quantity) {
    }

    public record UpdateQuantityRequest(
            @NotNull(message = "Thiếu số lượng.")
            @Min(value = 1, message = "Số lượng phải từ 1 trở lên.") Integer quantity) {
    }

    @Operation(summary = "Xem gio hang")
    @ApiResponse(responseCode = "200", description = "Gio hang hien tai")
    @GetMapping
    public ResponseEntity<CartResponse> view(Authentication auth, HttpSession session) {
        return ResponseEntity.ok(currentCart(auth, session));
    }

    @Operation(summary = "So luong san pham trong gio", description = "De hien huy hieu tren icon gio hang.")
    @ApiResponse(responseCode = "200", description = "Tong so luong")
    @GetMapping("/count")
    public ResponseEntity<Map<String, Object>> count(Authentication auth, HttpSession session) {
        User user = ApiAuth.currentUser(auth);
        int count = user != null ? cartService.countItems(user) : cartService.countGuestItems(session);
        return ResponseEntity.ok(Map.of("count", count));
    }

    @Operation(summary = "Them san pham vao gio", description = "quantity vang thi mac dinh 1. Trung variant thi cong don (toi da = ton kho).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Da them vao gio"),
            @ApiResponse(responseCode = "400", description = "Thieu variantId"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay bien the"),
            @ApiResponse(responseCode = "409", description = "San pham het hang")
    })
    @PostMapping("/items")
    public ResponseEntity<CartResponse> addItem(@Valid @RequestBody AddItemRequest request,
                                                Authentication auth, HttpSession session) {
        if (request == null || request.variantId() == null) {
            throw new IllegalArgumentException("Thiếu sản phẩm cần thêm vào giỏ.");
        }
        productService.findVariant(request.variantId())
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm."));
        int qty = request.quantity() == null ? 1 : Math.max(1, request.quantity());
        User user = ApiAuth.currentUser(auth);
        boolean ok = user != null
                ? cartService.addItem(user, request.variantId(), qty)
                : cartService.addGuestItem(session, request.variantId(), qty);
        if (!ok) {
            throw new IllegalStateException("Sản phẩm đã hết hàng.");
        }
        return ResponseEntity.ok(currentCart(auth, session));
    }

    @Operation(summary = "Doi so luong 1 dong", description = "So luong kep trong [1, ton kho]; het hang thi dong bi xoa.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Da doi so luong"),
            @ApiResponse(responseCode = "404", description = "Dong nay khong co trong gio")
    })
    @PutMapping("/items/{variantId}")
    public ResponseEntity<CartResponse> updateQuantity(@PathVariable Integer variantId,
                                                       @Valid @RequestBody UpdateQuantityRequest request,
                                                       Authentication auth, HttpSession session) {
        if (request == null || request.quantity() == null) {
            throw new IllegalArgumentException("Thiếu số lượng.");
        }
        User user = ApiAuth.currentUser(auth);
        boolean ok = user != null
                ? cartService.updateQuantity(user, variantId, request.quantity())
                : updateGuestQuantity(session, variantId, request.quantity());
        if (!ok) {
            throw new NoSuchElementException("Sản phẩm không có trong giỏ hàng.");
        }
        return ResponseEntity.ok(currentCart(auth, session));
    }

    @Operation(summary = "Xoa 1 dong khoi gio")
    @ApiResponse(responseCode = "200", description = "Da xoa")
    @DeleteMapping("/items/{variantId}")
    public ResponseEntity<CartResponse> removeItem(@PathVariable Integer variantId,
                                                   Authentication auth, HttpSession session) {
        User user = ApiAuth.currentUser(auth);
        if (user != null) {
            cartService.removeItem(user, variantId);
        } else {
            cartService.removeGuestItem(session, variantId);
        }
        return ResponseEntity.ok(currentCart(auth, session));
    }

    @Operation(summary = "Xoa het gio hang")
    @ApiResponse(responseCode = "200", description = "Gio hang da trong")
    @DeleteMapping
    public ResponseEntity<CartResponse> clear(Authentication auth, HttpSession session) {
        User user = ApiAuth.currentUser(auth);
        List<Integer> variantIds = currentLines(auth, session).stream()
                .map(line -> line.card().variantId())
                .filter(id -> id != null)
                .toList();
        if (user != null) {
            cartService.removeItems(user, variantIds);
        } else {
            cartService.removeGuestItems(session, variantIds);
        }
        return ResponseEntity.ok(currentCart(auth, session));
    }

    private List<CartLine> currentLines(Authentication auth, HttpSession session) {
        User user = ApiAuth.currentUser(auth);
        return user != null ? cartService.lines(user) : cartService.guestLines(session);
    }

    private CartResponse currentCart(Authentication auth, HttpSession session) {
        List<CartLine> lines = currentLines(auth, session);
        return CartResponse.from(lines, cartService.totals(lines, null));
    }

    /** Guest khong co ham updateQuantity tra boolean trong CartService nen tu kiem tra dong ton tai. */
    private boolean updateGuestQuantity(HttpSession session, Integer variantId, int quantity) {
        boolean exists = cartService.guestLines(session).stream()
                .anyMatch(line -> variantId.equals(line.card().variantId()));
        if (!exists) {
            return false;
        }
        cartService.updateGuestQuantity(session, variantId, quantity);
        return true;
    }
}
