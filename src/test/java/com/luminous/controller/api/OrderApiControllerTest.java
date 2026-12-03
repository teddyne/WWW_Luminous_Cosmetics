package com.luminous.controller.api;

import com.luminous.config.ApiExceptionHandler;
import com.luminous.model.Orders;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.repository.order.OrderRepository;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.shop.CheckoutService;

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

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class OrderApiControllerTest {

    @Mock
    private CheckoutService checkoutService;

    @Mock
    private OrderRepository orders;

    @Mock
    private AdminOrderService adminOrders;

    private MockMvc mockMvc;
    private User user;
    private Orders order;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new OrderApiController(
                        checkoutService, orders, adminOrders))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        user = new User();
        user.setId(1);
        user.setEmail("test@example.com");

        authentication =
                new UsernamePasswordAuthenticationToken(
                        new CustomUserDetails(user),
                        null,
                        List.of());

        order = new Orders();
        order.setId(1);
        order.setOrderCode("HD001");
        order.setUser(user);
        order.setStatus(OrderStatus.PENDING);
        order.setTotalAmount(new BigDecimal("200000"));
    }

    // TC01: Dat hang thanh cong
    @Test
    void createOrderSuccess() throws Exception {
        when(checkoutService.placeOrder(
                user, List.of(1), 1,
                null, null, 0,
                PaymentMethod.COD,
                null, null, null))
                .thenReturn(new CheckoutService.PlacedOrder(
                        order, List.of(),
                        new BigDecimal("200000")));

        when(checkoutService.detailsOf(1))
                .thenReturn(List.of());

        when(checkoutService.paymentOf(1))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/orders")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "selectedVariantIds":[1],
                                "addressId":1,
                                "paymentMethod":"COD"
                            }
                            """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderCode")
                        .value("HD001"))
                .andExpect(jsonPath("$.status")
                        .value("PENDING"));
    }

    // TC02: Dat hang thieu dia chi
    @Test
    void createOrderWithoutAddress() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "selectedVariantIds":[1],
                                "paymentMethod":"COD"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(checkoutService);
    }

    // TC03: Phuong thuc thanh toan khong hop le
    @Test
    void createOrderInvalidPaymentMethod() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "selectedVariantIds":[1],
                                "addressId":1,
                                "paymentMethod":"INVALID"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(checkoutService);
    }

    // TC04: Lay danh sach don hang cua khach
    @Test
    void getMyOrdersSuccess() throws Exception {
        when(orders.findByUserIdOrderByOrderDateDesc(1))
                .thenReturn(List.of(order));

        mockMvc.perform(get("/api/orders")
                        .principal(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderCode")
                        .value("HD001"));
    }

    // TC05: Xem don hang cua nguoi khac
    @Test
    void getOtherUserOrderFailed() throws Exception {
        User otherUser = new User();
        otherUser.setId(999);

        order.setUser(otherUser);

        when(orders.findByOrderCode("HD001"))
                .thenReturn(Optional.of(order));

        mockMvc.perform(get("/api/orders/HD001")
                        .principal(authentication))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(checkoutService);
    }

    // TC06: Don hang chua co thong tin thanh toan
    @Test
    void getPaymentNotFound() throws Exception {
        when(orders.findByOrderCode("HD001"))
                .thenReturn(Optional.of(order));

        when(checkoutService.paymentOf(1))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/orders/HD001/payment")
                        .principal(authentication))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.ok").value(false));
    }

    // TC07: Huy don hang thanh cong
    @Test
    void cancelOrderSuccess() throws Exception {
        when(orders.findByOrderCode("HD001"))
                .thenReturn(Optional.of(order));

        Orders cancelledOrder = new Orders();
        cancelledOrder.setId(1);
        cancelledOrder.setOrderCode("HD001");
        cancelledOrder.setStatus(OrderStatus.CANCELLED);

        when(orders.findById(1))
                .thenReturn(Optional.of(cancelledOrder));

        when(checkoutService.detailsOf(1))
                .thenReturn(List.of());

        when(checkoutService.paymentOf(1))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/orders/HD001/cancel")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"reason":"Khong con nhu cau"}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status")
                        .value("CANCELLED"));

        verify(adminOrders).changeStatus(
                1, "CANCELLED", "Khong con nhu cau");
    }

    // TC08: Khong the huy don dang giao
    @Test
    void cancelShippingOrderFailed() throws Exception {
        order.setStatus(OrderStatus.SHIPPING);

        when(orders.findByOrderCode("HD001"))
                .thenReturn(Optional.of(order));

        mockMvc.perform(post("/api/orders/HD001/cancel")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"reason":"Khong con nhu cau"}
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.ok").value(false));

        verifyNoInteractions(adminOrders);
    }
}