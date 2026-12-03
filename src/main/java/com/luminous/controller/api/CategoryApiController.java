package com.luminous.controller.api;

import com.luminous.dto.api.CategoryResponse;
import com.luminous.dto.api.PageResponse;
import com.luminous.dto.api.ProductResponse;
import com.luminous.model.enums.CategoryStatus;
import com.luminous.repository.category.CategoryRepository;
import com.luminous.service.product.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.NoSuchElementException;

/** API danh muc (chi doc). Brand khong co API rieng: brand chi la String tren Product, loc qua ?brand= o /api/products. */
@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
@Tag(name = "Categories", description = "Danh sach danh muc, san pham theo danh muc")
public class CategoryApiController {

    private final CategoryRepository categories;
    private final ProductService productService;

    @Operation(summary = "Danh sach danh muc dang ban")
    @ApiResponse(responseCode = "200", description = "Danh sach danh muc")
    @GetMapping
    public ResponseEntity<List<CategoryResponse>> list() {
        return ResponseEntity.ok(categories.findByStatusOrderByIdAsc(CategoryStatus.ACTIVE).stream()
                .map(CategoryResponse::from)
                .toList());
    }

    @Operation(summary = "San pham theo danh muc")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sach san pham trong danh muc"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay danh muc")
    })
    @GetMapping("/{id}/products")
    public ResponseEntity<PageResponse<ProductResponse>> products(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        categories.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy danh mục."));
        var result = productService
                .searchPage(null, null, List.of(id), null, null, null, null, false, page, size)
                .map(card -> ProductResponse.from(card, productService.activeVariantCards(card.getProduct().getId())));
        return ResponseEntity.ok(PageResponse.of(result));
    }
}
