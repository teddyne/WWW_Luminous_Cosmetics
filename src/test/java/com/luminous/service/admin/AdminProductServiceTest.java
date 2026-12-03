package com.luminous.service.admin;

import com.luminous.dto.ProductForm;
import com.luminous.model.Product;
import com.luminous.repository.category.CategoryRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.product.ProductRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.repository.product.ProductMediaRepository;
import com.luminous.repository.product.ProductAttributeRepository;
import com.luminous.service.FileStorageService;
import com.luminous.service.product.ProductCacheService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminProductServiceTest {

    @Mock
    private ProductRepository products;

    @Mock
    private CategoryRepository categories;

    @Mock
    private ProductVariantRepository variants;

    @Mock
    private ProductMediaRepository media;

    @Mock
    private ProductAttributeRepository attributes;

    @Mock
    private OrderDetailRepository orderDetails;

    @Mock
    private FileStorageService files;

    @Mock
    private ProductCacheService productCache;

    @InjectMocks
    private AdminProductService adminProductService;

    private Product product;

    @BeforeEach
    void setUp() {
        product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");
        product.setIsActive(true);
    }

    // TC01: Chuyen san pham sang ngung ban
    @Test
    void disableProductSuccess() {
        when(products.findById(1))
                .thenReturn(Optional.of(product));

        adminProductService.toggleActive(1);

        assertFalse(product.getIsActive());

        verify(products).save(product);
        verify(productCache).evictAll();
    }

    // TC02: Bat lai san pham
    @Test
    void enableProductSuccess() {
        product.setIsActive(false);

        when(products.findById(1))
                .thenReturn(Optional.of(product));

        adminProductService.toggleActive(1);

        assertTrue(product.getIsActive());

        verify(products).save(product);
        verify(productCache).evictAll();
    }

    // TC03: Cap nhat san pham khong ton tai
    @Test
    void toggleProductNotFound() {
        when(products.findById(999))
                .thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> adminProductService.toggleActive(999));

        verify(products, never()).save(any());
    }

    // TC04: Xoa san pham thanh cong
    @Test
    void deleteProductSuccess() {
        when(orderDetails.existsByVariant_Product_Id(1))
                .thenReturn(false);

        adminProductService.delete(1);

        verify(media).deleteByProductId(1);
        verify(attributes).deleteByProductId(1);
        verify(variants).deleteByProductId(1);
        verify(products).deleteById(1);
        verify(productCache).evictAll();
    }

    // TC05: San pham da phat sinh don hang
    @Test
    void deleteProductWithExistingOrders() {
        when(orderDetails.existsByVariant_Product_Id(1))
                .thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> adminProductService.delete(1));

        verify(products, never()).deleteById(any());
        verifyNoInteractions(media, attributes, variants);
    }

    // TC06: Gia khuyen mai cao hon gia ban
    @Test
    void createProductInvalidSalePrice() {
        ProductForm form = new ProductForm();
        form.setName("San pham test");
        form.setCategoryId(1);

        ProductForm.VariantForm variant =
                new ProductForm.VariantForm();

        variant.setSku("SP001");
        variant.setPrice(new BigDecimal("100000"));
        variant.setSalePrice(new BigDecimal("150000"));

        form.setVariants(List.of(variant));

        assertThrows(IllegalArgumentException.class,
                () -> adminProductService.create(
                        form, null, null, null, null));

        verify(products, never()).save(any());
        verifyNoInteractions(categories);
    }
}
