package com.luminous.controller.api;

import com.luminous.dto.api.PageResponse;
import com.luminous.dto.api.ProductResponse;
import com.luminous.dto.ReviewView;
import com.luminous.service.product.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * API san pham (chi doc). Dung lai ProductService cua trang web MVC
 * nen ket qua giong het trang /products, chi khac dinh dang tra ve (JSON).
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
@Tag(name = "Products", description = "Danh sach, chi tiet, danh gia, san pham lien quan")
public class ProductApiController {

    private final ProductService productService;

    @Operation(summary = "Danh sach san pham", description = "Tim kiem + loc + sap xep + phan trang. sort: price_asc, price_desc, best, newest (de trong = moi nhat).")
    @ApiResponse(responseCode = "200", description = "Danh sach san pham")
    @GetMapping
    public ResponseEntity<PageResponse<ProductResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        List<Integer> categoryIds = categoryId == null ? null : List.of(categoryId);
        Page<ProductResponse> result = productService
                .searchPage(q, brand, categoryIds, minPrice, maxPrice, null, sort, false, page, size)
                .map(card -> ProductResponse.from(card, productService.activeVariantCards(card.getProduct().getId())));
        return ResponseEntity.ok(PageResponse.of(result));
    }

    @Operation(summary = "Chi tiet san pham", description = "Kem day du cac bien the (gia, ton kho).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tim thay san pham"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay san pham")
    })
    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> detail(@PathVariable Integer id) {
        var card = productService.detailCard(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm."));
        return ResponseEntity.ok(ProductResponse.from(card, productService.activeVariantCards(id)));
    }

    @Operation(summary = "Danh gia cua san pham", description = "rating 1-5 de loc theo sao; kem tom tat trung binh + so luong theo sao.")
    @ApiResponse(responseCode = "200", description = "Danh sach danh gia")
    @GetMapping("/{id}/reviews")
    public ResponseEntity<Map<String, Object>> reviews(
            @PathVariable Integer id,
            @RequestParam(required = false) Integer rating,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "6") int size) {
        productService.detailCard(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm."));
        Page<ReviewView> reviews = productService.reviewPage(id, rating, page, size);
        return ResponseEntity.ok(Map.of(
                "summary", productService.reviewSummary(id),
                "reviews", PageResponse.of(reviews)));
    }

    @Operation(summary = "San pham lien quan", description = "Cung danh muc, tru san pham dang xem.")
    @ApiResponse(responseCode = "200", description = "Danh sach san pham lien quan")
    @GetMapping("/{id}/related")
    public ResponseEntity<List<ProductResponse>> related(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "8") int limit) {
        var card = productService.detailCard(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sản phẩm."));
        Integer categoryId = card.getProduct().getCategory() != null
                ? card.getProduct().getCategory().getId() : null;
        return ResponseEntity.ok(productService.relatedCards(categoryId, id, limit).stream()
                .map(ProductResponse::from)
                .toList());
    }

    @Operation(summary = "San pham ban chay")
    @ApiResponse(responseCode = "200", description = "Danh sach san pham ban chay")
    @GetMapping("/best-sellers")
    public ResponseEntity<List<ProductResponse>> bestSellers(@RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(productService.bestSellers(limit).stream()
                .map(ProductResponse::from)
                .toList());
    }

    @Operation(summary = "San pham moi nhat")
    @ApiResponse(responseCode = "200", description = "Danh sach san pham moi")
    @GetMapping("/newest")
    public ResponseEntity<List<ProductResponse>> newest(@RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(productService.newest(limit).stream()
                .map(ProductResponse::from)
                .toList());
    }

    @Operation(summary = "San pham dang giam gia")
    @ApiResponse(responseCode = "200", description = "Danh sach san pham dang giam gia")
    @GetMapping("/deals")
    public ResponseEntity<List<ProductResponse>> deals(@RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(productService.deals(limit).stream()
                .map(ProductResponse::from)
                .toList());
    }
}
