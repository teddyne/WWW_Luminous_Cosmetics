package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.dto.CartLine;
import com.luminous.dto.ProductCard;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.model.Voucher;
import com.luminous.repository.voucher.VoucherRepository;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class VoucherApiControllerTest {

    @Mock
    private VoucherRepository vouchers;

    @Mock
    private CartService cartService;

    private MockMvc mockMvc;
    private Voucher voucher;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new VoucherApiController(
                        vouchers, cartService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        voucher = new Voucher();
        voucher.setId(1);
        voucher.setVoucherCode("SALE10");
        voucher.setVoucherName("Giam gia 10%");
        voucher.setDiscountValue(new BigDecimal("10"));
        voucher.setIsActive(true);
        voucher.setUsedCount(0);
        voucher.setUsageLimit(100);

        voucher.setStartDate(
                LocalDateTime.now().minusDays(1));

        voucher.setEndDate(
                LocalDateTime.now().plusDays(7));
    }

    // TC01: Lay danh sach voucher con han
    @Test
    void getActiveVouchersSuccess() throws Exception {
        Voucher expired = new Voucher();
        expired.setId(2);
        expired.setVoucherCode("OLD10");
        expired.setIsActive(true);
        expired.setEndDate(
                LocalDateTime.now().minusDays(1));

        when(vouchers.findByIsActiveTrueOrderByEndDateAsc())
                .thenReturn(List.of(expired, voucher));

        mockMvc.perform(get("/api/vouchers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code")
                        .value("SALE10"))
                .andExpect(jsonPath("$[0].active")
                        .value(true));
    }

    // TC02: Kiem tra voucher hop le
    @Test
    void validateVoucherSuccess() throws Exception {
        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");

        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setStockQuantity(10);
        variant.setPrice(new BigDecimal("100000"));

        ProductCard card = new ProductCard(
                product, variant, null, 0, 0, 0);

        CartLine line = new CartLine(
                card, 2, new BigDecimal("200000"));

        List<CartLine> lines = List.of(line);

        when(cartService.findVoucherByCode("SALE10"))
                .thenReturn(Optional.of(voucher));

        when(cartService.guestLines(any()))
                .thenReturn(lines);

        when(cartService.validateVoucher(
                eq(voucher), eq(lines), any(LocalDateTime.class)))
                .thenReturn(null);

        when(cartService.discountFor(voucher, lines))
                .thenReturn(new BigDecimal("20000"));

        mockMvc.perform(post("/api/vouchers/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"code":"SALE10"}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.voucher.code")
                        .value("SALE10"))
                .andExpect(jsonPath("$.discountAmount")
                        .value(20000));
    }

    // TC03: Khong nhap ma giam gia
    @Test
    void validateEmptyVoucherCode() throws Exception {
        mockMvc.perform(post("/api/vouchers/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"code":""}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(cartService);
    }

    // TC04: Voucher khong ton tai
    @Test
    void validateVoucherNotFound() throws Exception {
        when(cartService.findVoucherByCode("INVALID"))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/vouchers/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"code":"INVALID"}
                            """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));
    }

    // TC05: Voucher het han
    @Test
    void validateExpiredVoucher() throws Exception {
        voucher.setStartDate(
                LocalDateTime.now().minusDays(7));

        voucher.setEndDate(
                LocalDateTime.now().minusDays(1));

        when(cartService.findVoucherByCode("SALE10"))
                .thenReturn(Optional.of(voucher));

        mockMvc.perform(post("/api/vouchers/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"code":"SALE10"}
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.ok").value(false));
    }

    // TC06: Voucher het luot su dung
    @Test
    void validateVoucherUsageLimitReached() throws Exception {
        voucher.setUsedCount(100);
        voucher.setUsageLimit(100);

        when(cartService.findVoucherByCode("SALE10"))
                .thenReturn(Optional.of(voucher));

        mockMvc.perform(post("/api/vouchers/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"code":"SALE10"}
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.ok").value(false));

        verify(cartService, never())
                .discountFor(any(), anyList());
    }
}