package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.dto.ProductCard;
import com.luminous.model.Category;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.model.enums.CategoryStatus;
import com.luminous.repository.category.CategoryRepository;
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
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class CategoryApiControllerTest {

    @Mock
    private CategoryRepository categories;

    @Mock
    private ProductService productService;

    private MockMvc mockMvc;
    private Category category;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new CategoryApiController(
                        categories, productService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        category = new Category();
        category.setId(1);
        category.setName("Cham soc da");
        category.setStatus(CategoryStatus.ACTIVE);
    }

    // TC01: Lay danh sach danh muc
    @Test
    void getCategoriesSuccess() throws Exception {
        when(categories.findByStatusOrderByIdAsc(
                CategoryStatus.ACTIVE))
                .thenReturn(List.of(category));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name")
                        .value("Cham soc da"));
    }

    // TC02: Khong co danh muc dang hoat dong
    @Test
    void getEmptyCategories() throws Exception {
        when(categories.findByStatusOrderByIdAsc(
                CategoryStatus.ACTIVE))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    // TC03: Lay san pham theo danh muc
    @Test
    void getCategoryProductsSuccess() throws Exception {
        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");
        product.setCategory(category);

        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setPrice(new BigDecimal("100000"));
        variant.setStockQuantity(10);

        ProductCard card = new ProductCard(
                product, variant, null, 0, 0, 0);

        when(categories.findById(1))
                .thenReturn(Optional.of(category));

        when(productService.searchPage(
                null, null, List.of(1),
                null, null, null, null,
                false, 0, 20))
                .thenReturn(new PageImpl<>(
                        List.of(card),
                        PageRequest.of(0, 20), 1));

        when(productService.activeVariantCards(1))
                .thenReturn(List.of(card));

        mockMvc.perform(get("/api/categories/1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].categoryId")
                        .value(1));
    }

    // TC04: Danh muc khong ton tai
    @Test
    void categoryNotFound() throws Exception {
        when(categories.findById(999999))
                .thenReturn(Optional.empty());

        mockMvc.perform(
                        get("/api/categories/999999/products"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(productService);
    }

    // TC05: Danh muc khong co san pham o trang yeu cau
    @Test
    void getCategoryProductsEmptyPage() throws Exception {
        when(categories.findById(1))
                .thenReturn(Optional.of(category));

        when(productService.searchPage(
                null, null, List.of(1),
                null, null, null, null,
                false, 2, 5))
                .thenReturn(Page.empty(
                        PageRequest.of(2, 5)));

        mockMvc.perform(get("/api/categories/1/products")
                        .param("page", "2")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.content").isEmpty());
    }
}