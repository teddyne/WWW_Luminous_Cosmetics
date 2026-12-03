package com.luminous.service.shop;

import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.PaymentMethod;
import com.luminous.model.enums.PaymentStatus;
import com.luminous.repository.order.OrderRepository;
import com.luminous.repository.order.PaymentRepository;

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
class CheckoutServiceTest {

    @Mock
    private CartService cartService;

    @Mock
    private OrderRepository orders;

    @Mock
    private PaymentRepository payments;

    @InjectMocks
    private CheckoutService checkoutService;

    private User user;
    private Orders order;
    private Payment payment;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1);

        order = new Orders();
        order.setId(1);
        order.setOrderCode("HD001");
        order.setStatus(OrderStatus.PENDING);

        payment = new Payment();
        payment.setOrderId(1);
        payment.setAmount(new BigDecimal("200000"));
        payment.setPaymentStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod(PaymentMethod.VNPAY);
    }

    private void mockPayment() {
        when(orders.findByOrderCode("HD001"))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));
    }

    // TC01: Dat hang khi chua dang nhap
    @Test
    void placeOrderWithoutLogin() {
        assertThrows(IllegalArgumentException.class,
                () -> checkoutService.placeOrder(
                        null, List.of(1), 1,
                        null, null, 0, PaymentMethod.COD,
                        null, null, null));

        verifyNoInteractions(orders, payments);
    }

    // TC02: Khong chon san pham
    @Test
    void placeOrderWithoutProducts() {
        assertThrows(IllegalArgumentException.class,
                () -> checkoutService.placeOrder(
                        user, List.of(), 1,
                        null, null, 0, PaymentMethod.COD,
                        null, null, null));

        verifyNoInteractions(orders, payments);
    }

    // TC03: Khong chon phuong thuc thanh toan
    @Test
    void placeOrderWithoutPaymentMethod() {
        assertThrows(IllegalArgumentException.class,
                () -> checkoutService.placeOrder(
                        user, List.of(1), 1,
                        null, null, 0, null,
                        null, null, null));

        verifyNoInteractions(orders, payments);
    }

    // TC04: San pham khong con trong gio
    @Test
    void placeOrderWithEmptyCart() {
        when(cartService.lines(user))
                .thenReturn(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> checkoutService.placeOrder(
                        user, List.of(1), 1,
                        null, null, 0, PaymentMethod.COD,
                        null, null, null));

        verifyNoInteractions(orders, payments);
    }

    // TC05: Thanh toan VNPay thanh cong
    @Test
    void confirmVnpaySuccess() {
        mockPayment();

        CheckoutService.VnpayConfirm result =
                checkoutService.confirmVnpayPayment(
                        "HD001",
                        new BigDecimal("200000"),
                        "VNP001");

        assertEquals(
                CheckoutService.VnpayConfirm.SUCCESS,
                result);

        assertEquals(PaymentStatus.PAID,
                payment.getPaymentStatus());

        assertEquals("VNP001",
                payment.getTransactionCode());

        assertNotNull(payment.getPaidAt());

        verify(payments).save(payment);
    }

    // TC06: So tien thanh toan khong dung
    @Test
    void confirmVnpayInvalidAmount() {
        mockPayment();

        CheckoutService.VnpayConfirm result =
                checkoutService.confirmVnpayPayment(
                        "HD001",
                        new BigDecimal("100000"),
                        "VNP002");

        assertEquals(
                CheckoutService.VnpayConfirm.INVALID_AMOUNT,
                result);

        assertEquals(PaymentStatus.PENDING,
                payment.getPaymentStatus());

        verify(payments, never()).save(any());
    }

    // TC07: Don hang da duoc thanh toan
    @Test
    void confirmVnpayAlreadyPaid() {
        payment.setPaymentStatus(PaymentStatus.PAID);
        mockPayment();

        CheckoutService.VnpayConfirm result =
                checkoutService.confirmVnpayPayment(
                        "HD001",
                        new BigDecimal("200000"),
                        "VNP003");

        assertEquals(
                CheckoutService.VnpayConfirm.ALREADY_CONFIRMED,
                result);

        verify(payments, never()).save(any());
    }

    // TC08: Don hang khong ton tai
    @Test
    void confirmVnpayOrderNotFound() {
        when(orders.findByOrderCode("HD999"))
                .thenReturn(Optional.empty());

        assertEquals(
                CheckoutService.VnpayConfirm.NOT_FOUND,
                checkoutService.confirmVnpayPayment(
                        "HD999",
                        new BigDecimal("200000"),
                        "VNP004"));

        verifyNoInteractions(payments);
    }

    // TC09: Thanh toan MoMo thanh cong
    @Test
    void confirmMomoSuccess() {
        payment.setPaymentMethod(PaymentMethod.MOMO);
        mockPayment();

        assertEquals(
                CheckoutService.VnpayConfirm.SUCCESS,
                checkoutService.confirmMomoPayment(
                        "HD001",
                        new BigDecimal("200000"),
                        "MOMO001"));

        assertEquals(PaymentStatus.PAID,
                payment.getPaymentStatus());

        verify(payments).save(payment);
    }

    // TC10: Admin xac nhan thanh toan VietQR
    @Test
    void confirmBankTransferSuccess() {
        payment.setPaymentMethod(
                PaymentMethod.BANK_TRANSFER);

        when(orders.findById(1))
                .thenReturn(Optional.of(order));

        when(payments.findTopByOrderIdOrderByIdDesc(1))
                .thenReturn(Optional.of(payment));

        assertEquals(
                CheckoutService.BankTransferConfirm.SUCCESS,
                checkoutService.confirmBankTransferPayment(1));

        assertEquals(PaymentStatus.PAID,
                payment.getPaymentStatus());

        assertEquals("VIETQR_MANUAL",
                payment.getTransactionCode());

        verify(payments).save(payment);
    }
}
