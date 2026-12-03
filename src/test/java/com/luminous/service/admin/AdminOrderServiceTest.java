package com.luminous.service.admin;

import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.ReturnRequest;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.model.enums.ReturnRequestStatus;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.PaymentRepository;
import com.luminous.repository.returns.ReturnRequestRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminOrderServiceTest {

    @Mock
    private OrderRepository orders;

    @Mock
    private PaymentRepository payments;

    @Mock
    private ReturnRequestRepository returnRequests;

    @InjectMocks
    private AdminOrderService adminOrderService;

    private Orders order;
    private Payment payment;

    @BeforeEach
    void setUp() {
        order = new Orders();
        order.setId(1);
        order.setOrderCode("HD001");
        order.setStatus(OrderStatus.PENDING);

        payment = new Payment();
        payment.setOrderId(1);
        payment.setPaymentMethod(PaymentMethod.COD);
        payment.setPaymentStatus(PaymentStatus.PENDING);
    }

    // TC01: Cho phep sua don chua thanh toan
    @Test
    void canEditPendingOrder() {
        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));

        when(returnRequests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.empty());

        assertTrue(adminOrderService.canEditItems(1));
    }

    // TC02: Khong cho sua don da thanh toan
    @Test
    void cannotEditPaidOrder() {
        payment.setPaymentStatus(PaymentStatus.PAID);

        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));

        assertFalse(adminOrderService.canEditItems(1));
    }

    // TC03: Khong sua don dang co yeu cau tra hang
    @Test
    void cannotEditOrderWithReturnRequest() {
        ReturnRequest request = new ReturnRequest();
        request.setStatus(ReturnRequestStatus.PENDING);

        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));

        when(returnRequests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.of(request));

        assertFalse(adminOrderService.canEditItems(1));
    }

    // TC04: Trang thai don hang khong hop le
    @Test
    void changeOrderInvalidStatus() {
        assertThrows(IllegalArgumentException.class,
                () -> adminOrderService.changeStatus(
                        1, "INVALID_STATUS", null));

        verifyNoInteractions(orders);
    }

    // TC05: Hoan thanh don da giao
    @Test
    void completeDeliveredOrderSuccess() {
        order.setStatus(OrderStatus.DELIVERED);

        // Don khong gan tai khoan khach hang
        order.setUser(null);

        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));

        adminOrderService.completeOrder(1);

        assertEquals(OrderStatus.COMPLETED,
                order.getStatus());

        assertNotNull(order.getCompletedAt());

        verify(orders).save(order);
    }

    // TC06: Khong the hoan thanh don chua giao
    @Test
    void completePendingOrderFailed() {
        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        assertThrows(IllegalArgumentException.class,
                () -> adminOrderService.completeOrder(1));

        assertEquals(OrderStatus.PENDING,
                order.getStatus());

        verify(orders, never()).save(any());
    }
}
