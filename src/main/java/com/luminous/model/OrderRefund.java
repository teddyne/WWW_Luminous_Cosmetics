package com.luminous.model;

import com.luminous.model.enums.RefundMethod;
import com.luminous.model.enums.RefundStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Yeu cau hoan tien cua 1 don hang da huy / tra hang.
 * Moi don chi co toi da 1 ban ghi (don huy hoac tra thi tien chi hoan 1 lan).
 * - POINTS: cong ngay vao vi diem (1d = 1 diem), trang thai COMPLETED ngay.
 * - BANK / MOMO / VNPAY: shop chuyen tay, admin bam "Da chuyen tien" moi
 *   chuyen sang COMPLETED, kem ma giao dich + anh chung tu.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "OrderRefund")
public class OrderRefund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "refundID")
    private Integer id;

    @Column(name = "orderID", nullable = false, unique = true)
    private Integer orderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", length = 20)
    private RefundMethod method;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RefundStatus status = RefundStatus.PENDING;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "bankName", length = 100)
    private String bankName;

    @Column(name = "accountNumber", length = 50)
    private String accountNumber;

    @Column(name = "accountHolder", length = 100)
    private String accountHolder;

    @Column(name = "momoPhone", length = 20)
    private String momoPhone;

    @Column(name = "requestedAt", nullable = false, updatable = false)
    private LocalDateTime requestedAt = LocalDateTime.now();

    @Column(name = "processedAt")
    private LocalDateTime processedAt;

    @Column(name = "processedBy")
    private Integer processedBy;

    @Column(name = "transactionCode", length = 100)
    private String transactionCode;

    @Column(name = "proofUrl", length = 255)
    private String proofUrl;

    @Column(name = "note", length = 500)
    private String note;

    public boolean isCompleted() {
        return status == RefundStatus.COMPLETED;
    }

    /** So diem tuong ung khi hoan vao vi diem (1d = 1 diem, bo phan le). */
    public int pointsValue() {
        if (amount == null) {
            return 0;
        }
        return amount.intValue();
    }
}
