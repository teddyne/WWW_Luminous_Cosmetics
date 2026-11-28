package com.luminous.model;

import com.luminous.model.enums.RefundMethod;
import com.luminous.model.enums.ReturnRequestStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/**
 * Yeu cau tra hang cua khach: gui len -> admin duyet/tu choi. Don chi chuyen
 * sang RETURNED (tra kho, tra diem, tao hoan tien) khi admin duyet; truoc do
 * don giu nguyen trang thai cu. Moi don chi co toi da 1 yeu cau PENDING.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ReturnRequest")
public class ReturnRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "requestID")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orderID", nullable = false)
    private Orders order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "userID", nullable = false)
    private User user;

    /** RECEIVED_DAMAGED: da nhan hang nhung hang co van de; NOT_RECEIVED: chua nhan / nhan thieu. */
    @Column(name = "situation", nullable = false, length = 30)
    private String situation;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    /** Hinh thuc hoan tien khach chon luc gui yeu cau (ap dung khi admin duyet). */
    @Enumerated(EnumType.STRING)
    @Column(name = "refundMethod", length = 20)
    private RefundMethod refundMethod;

    /** Chi khi refundMethod = BANK. */
    @Column(name = "refundBankName", length = 100)
    private String refundBankName;

    @Column(name = "refundAccountNumber", length = 50)
    private String refundAccountNumber;

    @Column(name = "refundAccountHolder", length = 100)
    private String refundAccountHolder;

    /** Chi khi refundMethod = MOMO: so dien thoai MoMo (10 so, bat dau bang 0). */
    @Column(name = "refundMomoPhone", length = 20)
    private String refundMomoPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReturnRequestStatus status = ReturnRequestStatus.PENDING;

    /** Ly do admin tu choi (bat buoc khi tu choi). */
    @Column(name = "adminNote", length = 500)
    private String adminNote;

    @Column(name = "reviewedBy")
    private Integer reviewedBy;

    @Column(name = "reviewedAt")
    private LocalDateTime reviewedAt;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updatedAt", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
