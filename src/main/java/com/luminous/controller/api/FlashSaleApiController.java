package com.luminous.controller.api;

import com.luminous.dto.api.FlashSaleResponse;
import com.luminous.model.FlashSale;
import com.luminous.service.flashsale.FlashSaleCardBuilder;
import com.luminous.service.flashsale.FlashSaleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.NoSuchElementException;

/** API Flash Sale (chi doc). Gia flash tinh theo dung luat cua web (gia thap nhat khi trung chuong trinh). */
@RestController
@RequestMapping("/api/flash-sales")
@RequiredArgsConstructor
@Tag(name = "Flash Sales", description = "Chuong trinh Flash Sale dang dien ra")
public class FlashSaleApiController {

    private final FlashSaleService flashSaleService;
    private final FlashSaleCardBuilder cardBuilder;

    @Operation(summary = "Chuong trinh Flash Sale dang live")
    @ApiResponse(responseCode = "200", description = "Danh sach chuong trinh dang dien ra")
    @GetMapping
    public ResponseEntity<List<FlashSaleResponse>> liveSales() {
        return ResponseEntity.ok(flashSaleService.activeSales().stream()
                .map(sale -> FlashSaleResponse.from(sale, cardBuilder.build(sale)))
                .toList());
    }

    @Operation(summary = "San pham cua 1 chuong trinh Flash Sale", description = "1 the / san pham (gom cac bien the lai, lay bien the gia flash thap nhat lam dai dien).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sach san pham flash sale"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay chuong trinh")
    })
    @GetMapping("/{id}/products")
    public ResponseEntity<FlashSaleResponse> products(@PathVariable Integer id) {
        FlashSale sale;
        try {
            sale = flashSaleService.getOrThrow(id);
        } catch (IllegalArgumentException e) {
            throw new NoSuchElementException("Không tìm thấy chương trình Flash Sale.");
        }
        return ResponseEntity.ok(FlashSaleResponse.from(sale, cardBuilder.build(sale)));
    }
}
