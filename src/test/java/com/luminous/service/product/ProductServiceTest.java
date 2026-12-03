package com.luminous.service.product;

import com.luminous.dto.ProductCard;
import com.luminous.model.Category;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.repository.product.ProductRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.repository.review.ReviewRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository products;

    @Mock
    private ProductVariantRepository variants;

    @Mock
    private ReviewRepository reviews;

    @Mock
    private ProductCacheService productCache;

    @InjectMocks
    private ProductService productService;

    private ProductCard createCard() {
        Category category = new Category();
        category.setId(1);

        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");
        product.setBrand("CeraVe");
        product.setCategory(category);

        ProductVariant variant = new ProductVariant();
        variant.setId(1);

        return new ProductCard(
                product, variant, "/test.jpg", 0, 0, 0);
    }

    // TC01: Tim bien the ton tai
    @Test
    void findVariantSuccess() {
        ProductVariant variant = new ProductVariant();
        variant.setId(1);

        when(variants.findById(1))
                .thenReturn(Optional.of(variant));

        assertTrue(productService.findVariant(1).isPresent());
        assertEquals(variant,
                productService.findVariant(1).orElseThrow());
    }

    // TC02: Bien the khong ton tai
    @Test
    void findVariantNotFound() {
        when(variants.findById(999))
                .thenReturn(Optional.empty());

        assertTrue(productService.findVariant(999).isEmpty());
    }

    // TC03: Tim chi tiet san pham khong ton tai
    @Test
    void detailProductNotFound() {
        when(products.findById(999))
                .thenReturn(Optional.empty());

        assertTrue(productService.detailCard(999).isEmpty());
    }

    // TC04: San pham ngung kinh doanh
    @Test
    void detailInactiveProduct() {
        Product product = new Product();
        product.setIsActive(false);

        when(products.findById(1))
                .thenReturn(Optional.of(product));

        assertTrue(productService.detailCard(1).isEmpty());

        verify(productCache, never())
                .putProduct(any());
    }

    // TC05: Tim kiem theo thuong hieu
    @Test
    void filterByBrandSuccess() {
        ProductCard card = createCard();

        List<ProductCard> result =
                productService.filter(
                        List.of(card), "cerave", null);

        assertEquals(1, result.size());
        assertEquals(card, result.get(0));
    }

    // TC06: Loc danh muc khong phu hop
    @Test
    void filterCategoryNotMatched() {
        ProductCard card = createCard();

        List<ProductCard> result =
                productService.filter(
                        List.of(card), "", 999);

        assertTrue(result.isEmpty());
    }

    // TC07: San pham chua co danh gia
    @Test
    void reviewSummaryWithoutReviews() {
        when(reviews.averageRating(1)).thenReturn(null);
        when(reviews.reviewCount(1)).thenReturn(0L);
        when(reviews.countByRating(1)).thenReturn(List.of());

        ProductService.ReviewSummary result =
                productService.reviewSummary(1);

        assertEquals(0.0, result.average(), 0.001);
        assertEquals(0L, result.total());
        assertEquals(0L, result.byStar().get(5).longValue());
    }

    // TC08: Thong ke san pham co danh gia
    @Test
    void reviewSummarySuccess() {
        when(reviews.averageRating(1)).thenReturn(4.5);
        when(reviews.reviewCount(1)).thenReturn(2L);

        when(reviews.countByRating(1)).thenReturn(
                List.of(
                        new Object[]{4, 1L},
                        new Object[]{5, 1L}
                ));

        ProductService.ReviewSummary result =
                productService.reviewSummary(1);

        assertEquals(4.5, result.average(), 0.001);
        assertEquals(2L, result.total());
        assertEquals(1L, result.byStar().get(4).longValue());
        assertEquals(1L, result.byStar().get(5).longValue());
    }
}
