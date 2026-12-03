package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.dto.ProductCard;
import com.luminous.model.Category;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.service.product.ProductService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ProductApiControllerTest {

    @Mock
    private ProductService productService;

    private MockMvc mockMvc;
    private ProductCard card;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(
                        new ProductApiController(productService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        Category category = new Category();
        category.setId(1);
        category.setName("Cham soc da");

        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");
        product.setBrand("CeraVe");
        product.setCategory(category);

        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setPrice(new BigDecimal("100000"));
        variant.setSalePrice(new BigDecimal("80000"));
        variant.setStockQuantity(10);
        variant.setIsActive(true);

        card = new ProductCard(
                product, variant, "/test.jpg", 4.5, 2, 10);
    }

    // TC01: Lay danh sach san pham
    @Test
    void getProductsSuccess() throws Exception {
        when(productService.searchPage(
                null, null, null, null, null,
                null, null, false, 0, 20))
                .thenReturn(new PageImpl<>(
                        List.of(card),
                        PageRequest.of(0, 20), 1));

        when(productService.activeVariantCards(1))
                .thenReturn(List.of(card));

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name")
                        .value("Sua rua mat"));
    }

    // TC02: Tim kiem khong co ket qua
    @Test
    void searchProductsNotMatched() throws Exception {
        when(productService.searchPage(
                "khongtontai", null, null, null, null,
                null, null, false, 0, 20))
                .thenReturn(Page.empty(
                        PageRequest.of(0, 20)));

        mockMvc.perform(get("/api/products")
                        .param("q", "khongtontai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // TC03: Xem chi tiet san pham
    @Test
    void getProductDetailSuccess() throws Exception {
        when(productService.detailCard(1))
                .thenReturn(Optional.of(card));

        when(productService.activeVariantCards(1))
                .thenReturn(List.of(card));

        mockMvc.perform(get("/api/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.brand").value("CeraVe"))
                .andExpect(jsonPath("$.displayPrice").value(80000))
                .andExpect(jsonPath("$.stockQuantity").value(10))
                .andExpect(jsonPath("$.onSale").value(true));
    }

    // TC04: San pham khong ton tai
    @Test
    void getProductDetailNotFound() throws Exception {
        when(productService.detailCard(999999))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/products/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verify(productService, never())
                .activeVariantCards(anyInt());
    }

    // TC05: Lay danh sach danh gia
    @Test
    void getProductReviewsSuccess() throws Exception {
        when(productService.detailCard(1))
                .thenReturn(Optional.of(card));

        when(productService.reviewPage(1, null, 0, 6))
                .thenReturn(Page.empty(
                        PageRequest.of(0, 6)));

        when(productService.reviewSummary(1))
                .thenReturn(new ProductService.ReviewSummary(
                        0.0, 0L, Map.of()));

        mockMvc.perform(get("/api/products/1/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.total").value(0))
                .andExpect(jsonPath("$.reviews.content").isEmpty());
    }

    // TC06: Xem danh gia cua san pham khong ton tai
    @Test
    void getProductReviewsNotFound() throws Exception {
        when(productService.detailCard(999999))
                .thenReturn(Optional.empty());

        mockMvc.perform(
                        get("/api/products/999999/reviews"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verify(productService, never())
                .reviewSummary(anyInt());
    }

    // TC07: Lay san pham lien quan
    @Test
    void getRelatedProductsSuccess() throws Exception {
        when(productService.detailCard(1))
                .thenReturn(Optional.of(card));

        when(productService.relatedCards(1, 1, 8))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/products/1/related"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        verify(productService).relatedCards(1, 1, 8);
    }

    // TC08: Lay san pham dang giam gia
    @Test
    void getDealsSuccess() throws Exception {
        when(productService.deals(8))
                .thenReturn(List.of(card));

        mockMvc.perform(get("/api/products/deals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].onSale").value(true))
                .andExpect(jsonPath("$[0].discountPercent")
                        .value(20));
    }
}