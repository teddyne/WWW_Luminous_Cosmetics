package com.luminous.service.admin;

import com.luminous.dto.VoucherForm;
import com.luminous.model.Voucher;
import com.luminous.repository.category.CategoryRepository;
import com.luminous.repository.product.ProductRepository;
import com.luminous.repository.voucher.VoucherCategoryRepository;
import com.luminous.repository.voucher.VoucherProductRepository;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.repository.voucher.VoucherTypeRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminVoucherServiceTest {

    @Mock
    private VoucherRepository vouchers;

    @Mock
    private VoucherTypeRepository voucherTypes;

    @Mock
    private VoucherCategoryRepository voucherCategories;

    @Mock
    private VoucherProductRepository voucherProducts;

    @Mock
    private CategoryRepository categories;

    @Mock
    private ProductRepository products;

    @InjectMocks
    private AdminVoucherService adminVoucherService;

    private Voucher voucher;
    private VoucherForm form;

    @BeforeEach
    void setUp() {
        voucher = new Voucher();
        voucher.setId(1);
        voucher.setVoucherCode("SALE10");
        voucher.setIsActive(true);
        voucher.setUsedCount(0);

        form = new VoucherForm();
        form.setVoucherName("Giam gia 10%");
        form.setVoucherCode("SALE10");
        form.setDiscountType("PERCENTAGE");
        form.setDiscountValue(new BigDecimal("10"));

        LocalDateTime now = LocalDateTime.now();

        form.setStartDate(now);
        form.setEndDate(now.plusDays(7));
    }

    // TC01: Tam dung voucher
    @Test
    void disableVoucherSuccess() {
        when(vouchers.findById(1))
                .thenReturn(Optional.of(voucher));

        adminVoucherService.toggleActive(1);

        assertFalse(voucher.getIsActive());

        verify(vouchers).save(voucher);
    }

    // TC02: Xoa voucher chua su dung
    @Test
    void deleteUnusedVoucherSuccess() {
        when(vouchers.findById(1))
                .thenReturn(Optional.of(voucher));

        when(vouchers.countOrderVoucherByVoucherId(1))
                .thenReturn(0L);

        adminVoucherService.delete(1);

        verify(voucherCategories)
                .deleteByVoucherId(1);

        verify(voucherProducts)
                .deleteByVoucherId(1);

        verify(vouchers).delete(voucher);
    }

    // TC03: Khong xoa voucher da su dung
    @Test
    void deleteUsedVoucherFailed() {
        voucher.setUsedCount(5);

        when(vouchers.findById(1))
                .thenReturn(Optional.of(voucher));

        assertThrows(IllegalArgumentException.class,
                () -> adminVoucherService.delete(1));

        verify(vouchers, never()).delete(any(Voucher.class));

        verifyNoInteractions(
                voucherCategories, voucherProducts);
    }

    // TC04: Muc giam gia bang 0
    @Test
    void createVoucherZeroDiscount() {
        form.setDiscountValue(BigDecimal.ZERO);

        assertThrows(IllegalArgumentException.class,
                () -> adminVoucherService.create(form));

        verify(vouchers, never()).save(any());
    }

    // TC05: Muc giam gia vuot qua 100%
    @Test
    void createVoucherExceedsPercentage() {
        form.setDiscountValue(new BigDecimal("150"));

        assertThrows(IllegalArgumentException.class,
                () -> adminVoucherService.create(form));

        verify(vouchers, never()).save(any());
    }

    // TC06: Ngay ket thuc truoc ngay bat dau
    @Test
    void createVoucherInvalidDate() {
        form.setEndDate(
                form.getStartDate().minusDays(1));

        assertThrows(IllegalArgumentException.class,
                () -> adminVoucherService.create(form));

        verify(vouchers, never()).save(any());
    }
}
