package com.luminous.service.returns;

import com.luminous.dto.ReturnForm;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.ReturnRequest;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.model.enums.ReturnRequestStatus;
import com.luminous.repository.returns.ReturnRequestRepository;
import com.luminous.repository.returns.ReturnRequestMediaRepository;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.notification.NotificationService;
import com.luminous.service.refund.RefundService;
import com.luminous.service.FileStorageService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReturnRequestServiceTest {

    @Mock
    private ReturnRequestRepository requests;

    @Mock
    private ReturnRequestMediaRepository media;

    @Mock
    private AdminOrderService adminOrders;

    @Mock
    private RefundService refunds;

    @Mock
    private NotificationService notifications;

    @Mock
    private FileStorageService fileStorage;

    @InjectMocks
    private ReturnRequestService returnService;

    private User user;
    private Orders order;
    private ReturnForm form;
    private ReturnRequest request;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1);

        order = new Orders();
        order.setId(1);
        order.setOrderCode("HD001");
        order.setUser(user);
        order.setStatus(OrderStatus.DELIVERED);

        form = new ReturnForm();
        form.setSituation("NOT_RECEIVED");
        form.setReason("Chua nhan duoc hang");

        request = new ReturnRequest();
        request.setId(1);
        request.setOrder(order);
        request.setUser(user);
        request.setReason("Chua nhan duoc hang");
        request.setStatus(ReturnRequestStatus.PENDING);
    }

    // TC01: Gui yeu cau thanh cong
    @Test
    void submitReturnSuccess() {
        when(requests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.empty());

        ReturnRequest result = returnService.submit(
                order, user, form,
                "Chua nhan duoc hang", null);

        assertNotNull(result);
        assertEquals(ReturnRequestStatus.PENDING,
                result.getStatus());

        assertEquals(OrderStatus.DELIVERED,
                order.getStatus());

        verify(requests).save(any(ReturnRequest.class));
    }

    // TC02: Gui yeu cau trung
    @Test
    void submitDuplicateRequest() {
        when(requests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.of(request));

        assertThrows(IllegalStateException.class,
                () -> returnService.submit(
                        order, user, form,
                        "Tra hang", null));

        verify(requests, never()).save(any());
    }

    // TC03: Hang hong nhung thieu minh chung
    @Test
    void submitWithoutEvidence() {
        form.setSituation("RECEIVED_DAMAGED");

        assertThrows(IllegalArgumentException.class,
                () -> returnService.submit(
                        order, user, form,
                        "Hang bi hong", null));

        verify(requests, never()).save(any());
    }

    // TC04: Thieu phuong thuc hoan tien
    @Test
    void submitWithoutRefundMethod() {
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal("200000"));
        payment.setPaymentStatus(PaymentStatus.PAID);

        when(adminOrders.paymentOf(1))
                .thenReturn(payment);

        form.setRefundMethod(null);

        assertThrows(IllegalArgumentException.class,
                () -> returnService.submit(
                        order, user, form,
                        "Tra hang", null));

        verify(requests, never()).save(any());
    }

    // TC05: Khach huy yeu cau thanh cong
    @Test
    void cancelReturnSuccess() {
        when(requests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.of(request));

        ReturnRequest result = returnService.cancel(1, 1);

        assertEquals(ReturnRequestStatus.CANCELLED,
                result.getStatus());

        verify(requests).save(request);
    }

    // TC06: Huy yeu cau cua nguoi khac
    @Test
    void cancelOtherUserRequest() {
        when(requests.findTopByOrderIdAndStatus(
                1, ReturnRequestStatus.PENDING))
                .thenReturn(Optional.of(request));

        assertThrows(IllegalArgumentException.class,
                () -> returnService.cancel(1, 999));

        verify(requests, never()).save(any());
    }

    // TC07: Admin duyet yeu cau thanh cong
    @Test
    void approveReturnSuccess() {
        when(requests.findById(1))
                .thenReturn(Optional.of(request));

        when(requests.save(request))
                .thenReturn(request);

        ReturnRequest result =
                returnService.approve(1, 10, "Admin");

        assertEquals(ReturnRequestStatus.APPROVED,
                result.getStatus());

        assertEquals(10, result.getReviewedBy());

        verify(adminOrders).changeStatus(
                1, "RETURNED", "Chua nhan duoc hang");

        verify(requests).save(request);
    }

    // TC08: Tu choi nhung khong nhap ly do
    @Test
    void rejectWithoutReason() {
        when(requests.findById(1))
                .thenReturn(Optional.of(request));

        assertThrows(IllegalArgumentException.class,
                () -> returnService.reject(
                        1, 10, "Admin", ""));

        assertEquals(ReturnRequestStatus.PENDING,
                request.getStatus());

        verify(requests, never()).save(any());
    }
}
