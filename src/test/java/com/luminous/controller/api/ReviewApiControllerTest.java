package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.model.OrderDetail;
import com.luminous.model.Orders;
import com.luminous.model.Product;
import com.luminous.model.ProductVariant;
import com.luminous.model.Review;
import com.luminous.model.User;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.OrderRepository;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.account.CustomerReviewService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ReviewApiControllerTest {

    @Mock
    private CustomerReviewService reviewService;

    @Mock
    private OrderDetailRepository orderDetails;

    @Mock
    private OrderRepository orders;

    private MockMvc mockMvc;
    private Authentication authentication;
    private OrderDetail detail;
    private Orders order;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ReviewApiController(
                        reviewService, orderDetails, orders))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        User user = new User();
        user.setId(1);
        user.setEmail("test@example.com");

        authentication =
                new UsernamePasswordAuthenticationToken(
                        new CustomUserDetails(user),
                        null,
                        List.of());

        Product product = new Product();
        product.setId(1);
        product.setName("Sua rua mat");

        ProductVariant variant = new ProductVariant();
        variant.setId(1);
        variant.setProduct(product);

        detail = new OrderDetail();
        detail.setId(1);
        detail.setOrderId(1);
        detail.setVariant(variant);

        order = new Orders();
        order.setId(1);
        order.setUser(user);
    }

    private void mockPurchasedProduct() {
        when(orderDetails.findById(1))
                .thenReturn(Optional.of(detail));

        when(orders.findById(1))
                .thenReturn(Optional.of(order));
    }

    // TC01: Danh gia san pham thanh cong
    @Test
    void createReviewSuccess() throws Exception {
        mockPurchasedProduct();

        Review review = new Review();
        review.setId(1);
        review.setRating((byte) 5);
        review.setComment("San pham tot");

        when(reviewService.submitReviewWithMedia(
                1, 1, (byte) 5,
                "San pham tot", false,
                null, null))
                .thenReturn(review);

        mockMvc.perform(post("/api/products/1/reviews")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "orderDetailId":1,
                                "rating":5,
                                "comment":"San pham tot",
                                "anonymous":false
                            }
                            """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.reviewId").value(1))
                .andExpect(jsonPath("$.rating").value(5));

        verify(reviewService).submitReviewWithMedia(
                1, 1, (byte) 5,
                "San pham tot", false,
                null, null);
    }

    // TC02: Thieu ma chi tiet don hang
    @Test
    void createReviewMissingOrderDetailId() throws Exception {
        mockMvc.perform(post("/api/products/1/reviews")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "rating":5,
                                "comment":"San pham tot"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(
                reviewService, orderDetails, orders);
    }

    // TC03: So sao vuot qua gioi han
    @Test
    void createReviewInvalidRating() throws Exception {
        mockMvc.perform(post("/api/products/1/reviews")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "orderDetailId":1,
                                "rating":6,
                                "comment":"Test"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(
                reviewService, orderDetails, orders);
    }

    // TC04: Danh gia san pham trong don nguoi khac
    @Test
    void reviewOtherUserOrderFailed() throws Exception {
        User otherUser = new User();
        otherUser.setId(999);

        order.setUser(otherUser);

        mockPurchasedProduct();

        mockMvc.perform(post("/api/products/1/reviews")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "orderDetailId":1,
                                "rating":5,
                                "comment":"Test"
                            }
                            """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(reviewService);
    }

    // TC05: Danh gia trung san pham
    @Test
    void createDuplicateReviewFailed() throws Exception {
        mockPurchasedProduct();

        when(reviewService.submitReviewWithMedia(
                1, 1, (byte) 5,
                "Danh gia lai", false,
                null, null))
                .thenThrow(new IllegalArgumentException(
                        "San pham da duoc danh gia"));

        mockMvc.perform(post("/api/products/1/reviews")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "orderDetailId":1,
                                "rating":5,
                                "comment":"Danh gia lai"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));
    }
}