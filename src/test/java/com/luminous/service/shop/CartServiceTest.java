package com.luminous.service.shop;

import com.luminous.model.ProductVariant;
import com.luminous.repository.cart.CartRepository;
import com.luminous.repository.cart.CartItemRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.repository.voucher.VoucherRepository;
import com.luminous.repository.voucher.VoucherCategoryRepository;
import com.luminous.repository.voucher.VoucherProductRepository;
import com.luminous.service.flashsale.FlashSaleService;
import com.luminous.service.product.ProductService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository carts;

    @Mock
    private CartItemRepository cartItems;

    @Mock
    private ProductVariantRepository variants;

    @Mock
    private ProductService productService;

    @Mock
    private VoucherRepository vouchers;

    @Mock
    private VoucherCategoryRepository voucherCategories;

    @Mock
    private VoucherProductRepository voucherProducts;

    @Mock
    private FlashSaleService flashSales;

    @InjectMocks
    private CartService cartService;

    private MockHttpSession session;
    private ProductVariant variant;

    @BeforeEach
    void setUp() {
        session = new MockHttpSession();

        variant = new ProductVariant();
        variant.setId(1);
        variant.setIsActive(true);
        variant.setStockQuantity(10);
    }

    private void mockAvailableProduct() {
        when(variants.findById(1))
                .thenReturn(Optional.of(variant));

        when(flashSales.flashPrice(1))
                .thenReturn(Optional.empty());
    }

    // TC01: Thêm sản phẩm thành công
    @Test
    void addGuestItemSuccess() {
        mockAvailableProduct();

        assertTrue(cartService.addGuestItem(session, 1, 2));
        assertEquals(2, cartService.countGuestItems(session));
    }

    // TC02: Sản phẩm không tồn tại
    @Test
    void addGuestItemNotFound() {
        when(variants.findById(999))
                .thenReturn(Optional.empty());

        assertFalse(cartService.addGuestItem(session, 999, 1));
        assertEquals(0, cartService.countGuestItems(session));
    }

    // TC03: Sản phẩm hết hàng
    @Test
    void addGuestItemOutOfStock() {
        variant.setStockQuantity(0);

        when(variants.findById(1))
                .thenReturn(Optional.of(variant));

        assertFalse(cartService.addGuestItem(session, 1, 1));
        assertEquals(0, cartService.countGuestItems(session));
    }

    // TC04: Sản phẩm ngừng kinh doanh
    @Test
    void addInactiveProduct() {
        variant.setIsActive(false);

        when(variants.findById(1))
                .thenReturn(Optional.of(variant));

        assertFalse(cartService.addGuestItem(session, 1, 1));
        assertEquals(0, cartService.countGuestItems(session));
    }

    // TC05: Số lượng vượt quá tồn kho
    @Test
    void addQuantityExceedsStock() {
        mockAvailableProduct();

        assertTrue(cartService.addGuestItem(session, 1, 20));
        assertEquals(10, cartService.countGuestItems(session));
    }

    // TC06: Thêm trùng sản phẩm
    @Test
    void addDuplicateProduct() {
        mockAvailableProduct();

        cartService.addGuestItem(session, 1, 2);
        cartService.addGuestItem(session, 1, 3);

        assertEquals(5, cartService.countGuestItems(session));
    }

    // TC07: Cập nhật số lượng
    @Test
    void updateGuestQuantity() {
        mockAvailableProduct();

        cartService.addGuestItem(session, 1, 2);
        cartService.updateGuestQuantity(session, 1, 5);

        assertEquals(5, cartService.countGuestItems(session));
    }

    // TC08: Xóa sản phẩm khỏi giỏ
    @Test
    void removeGuestItem() {
        mockAvailableProduct();

        cartService.addGuestItem(session, 1, 2);
        cartService.removeGuestItem(session, 1);

        assertEquals(0, cartService.countGuestItems(session));
    }
}
