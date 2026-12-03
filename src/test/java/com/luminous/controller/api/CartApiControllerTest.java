package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.dto.CartLine;
import com.luminous.dto.ProductCard;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.service.product.ProductService;
import com.luminous.service.shop.CartService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class CartApiControllerTest {

    @Mock
    private CartService cartService;

    @Mock
    private ProductService productService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new CartApiController(
                        cartService, productService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    // TC01: Lay so luong gio hang
    @Test
    void getCartCountSuccess() throws Exception {
        when(cartService.countGuestItems(any()))
                .thenReturn(3);

        mockMvc.perform(get("/api/cart/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    // TC02: Xem gio hang trong
    @Test
    void getEmptyCartSuccess() throws Exception {
        when(cartService.guestLines(any()))
                .thenReturn(List.of());

        when(cartService.totals(anyList(), isNull()))
                .thenReturn(new CartService.Totals(
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO));

        mockMvc.perform(get("/api/cart"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(0))
                .andExpect(jsonPath("$.total").value(0));
    }

    // TC03: Them san pham thanh cong
    @Test
    void addItemSuccess() throws Exception {
        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");

        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setIsActive(true);
        variant.setStockQuantity(10);
        variant.setPrice(new BigDecimal("100000"));

        ProductCard card = new ProductCard(
                product, variant, null, 0, 0, 0);

        CartLine line = new CartLine(
                card, 2, new BigDecimal("200000"));

        when(productService.findVariant(1))
                .thenReturn(Optional.of(variant));

        when(cartService.addGuestItem(any(), eq(1), eq(2)))
                .thenReturn(true);

        when(cartService.guestLines(any()))
                .thenReturn(List.of(line));

        when(cartService.totals(anyList(), isNull()))
                .thenReturn(new CartService.Totals(
                        new BigDecimal("200000"),
                        BigDecimal.ZERO,
                        new BigDecimal("200000")));

        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"variantId":1,"quantity":2}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.total").value(200000));

        verify(cartService)
                .addGuestItem(any(), eq(1), eq(2));
    }

    // TC04: Thieu ma san pham
    @Test
    void addItemMissingVariantId() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"quantity":2}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(cartService, productService);
    }

    // TC05: So luong bang 0
    @Test
    void addItemInvalidQuantity() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"variantId":1,"quantity":0}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(cartService, productService);
    }

    // TC06: San pham khong ton tai
    @Test
    void addItemNotFound() throws Exception {
        when(productService.findVariant(999999))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"variantId":999999,"quantity":1}
                            """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(cartService);
    }

    // TC07: San pham het hang
    @Test
    void addItemOutOfStock() throws Exception {
        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setStockQuantity(0);

        when(productService.findVariant(1))
                .thenReturn(Optional.of(variant));

        when(cartService.addGuestItem(any(), eq(1), eq(1)))
                .thenReturn(false);

        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"variantId":1,"quantity":1}
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.ok").value(false));
    }

    // TC08: JSON sai dinh dang
    @Test
    void addItemInvalidJson() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(cartService, productService);
    }
}