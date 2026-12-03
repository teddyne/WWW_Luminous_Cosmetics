package com.luminous.service.account;

import com.luminous.model.OrderDetail;
import com.luminous.model.PointTransaction;
import com.luminous.model.Review;
import com.luminous.model.User;
import com.luminous.repository.UserRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.order.PointTransactionRepository;
import com.luminous.repository.review.ReviewMediaRepository;
import com.luminous.repository.review.ReviewRepository;
import com.luminous.service.FileStorageService;
import com.luminous.service.notification.NotificationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerReviewServiceTest {

    @Mock
    private ReviewRepository reviews;

    @Mock
    private ReviewMediaRepository reviewMedia;

    @Mock
    private OrderDetailRepository orderDetails;

    @Mock
    private UserRepository users;

    @Mock
    private PointTransactionRepository pointTransactions;

    @Mock
    private FileStorageService fileStorage;

    @Mock
    private NotificationService notifications;

    @InjectMocks
    private CustomerReviewService reviewService;

    private OrderDetail detail;
    private User user;

    @BeforeEach
    void setUp() {
        detail = new OrderDetail();
        detail.setId(1);
        detail.setOrderId(1);

        user = new User();
        user.setId(1);
        user.setPointBalance(100);
    }

    private void mockOrderDetail() {
        when(orderDetails.findById(1))
                .thenReturn(Optional.of(detail));
    }

    // TC01: Danh gia hop le
    @Test
    void submitReviewSuccess() {
        mockOrderDetail();

        Review result = reviewService.submitReviewWithMedia(
                1, 1, (byte) 5,
                "San pham tot", false,
                List.of(), null);

        assertNotNull(result);
        assertEquals((byte) 5,
                result.getRating().byteValue());

        assertEquals("San pham tot",
                result.getComment());

        assertTrue(result.getIsVisible());

        verify(reviews).save(any(Review.class));
    }

    // TC02: Khong tim thay chi tiet don hang
    @Test
    void reviewOrderDetailNotFound() {
        when(orderDetails.findById(999))
                .thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 999, (byte) 5,
                        "Tot", false, List.of(), null));

        verify(reviews, never()).save(any());
    }

    // TC03: Danh gia 0 sao
    @Test
    void reviewRatingBelowMinimum() {
        mockOrderDetail();

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 1, (byte) 0,
                        "Test", false, List.of(), null));

        verify(reviews, never()).save(any());
    }

    // TC04: Danh gia tren 5 sao
    @Test
    void reviewRatingAboveMaximum() {
        mockOrderDetail();

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 1, (byte) 6,
                        "Test", false, List.of(), null));

        verify(reviews, never()).save(any());
    }

    // TC05: Khong chon so sao
    @Test
    void reviewWithoutRating() {
        mockOrderDetail();

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 1, null,
                        "Test", false, List.of(), null));

        verify(reviews, never()).save(any());
    }

    // TC06: Danh gia trung san pham
    @Test
    void submitDuplicateReview() {
        mockOrderDetail();

        when(reviews.existsByOrderDetailIdAndUserId(1, 1))
                .thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 1, (byte) 5,
                        "Danh gia lai", false,
                        List.of(), null));

        verify(reviews, never()).save(any());
    }

    // TC07: Cong 200 diem thuong
    @Test
    void rewardReviewPoints() {
        mockOrderDetail();

        when(users.findById(1))
                .thenReturn(Optional.of(user));

        reviewService.submitReviewWithMedia(
                1, 1, (byte) 5,
                "San pham tot", false,
                List.of(), null);

        assertEquals(300,
                user.getPointBalance());

        verify(users).save(user);

        verify(pointTransactions)
                .save(any(PointTransaction.class));
    }

    // TC08: Tai anh sai dinh dang
    @Test
    void reviewInvalidImageType() {
        mockOrderDetail();

        MockMultipartFile file = new MockMultipartFile(
                "images",
                "test.txt",
                "text/plain",
                "invalid image".getBytes()
        );

        assertThrows(IllegalArgumentException.class,
                () -> reviewService.submitReviewWithMedia(
                        1, 1, (byte) 5,
                        "Test", false,
                        List.of(file), null));

        verifyNoInteractions(fileStorage);
        verifyNoInteractions(pointTransactions);
    }
}
