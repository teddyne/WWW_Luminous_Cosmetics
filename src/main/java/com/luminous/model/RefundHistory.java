package com.luminous.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/**
 * Lich su xu ly hoan tien: moi buoc (khach gui yeu cau, shop da chuyen
 * tien...) la 1 dong, de hien timeline o chi tiet don cho ca khach va admin.
 * action: REQUESTED (gui yeu cau) / COMPLETED (da chuyen tien / da cong diem).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "RefundHistory")
public class RefundHistory {

    public static final String REQUESTED = "REQUESTED";
    public static final String COMPLETED = "COMPLETED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "historyID")
    private Integer id;

    @Column(name = "refundID", nullable = false)
    private Integer refundId;

    @Column(name = "orderID", nullable = false)
    private Integer orderId;

    @Column(name = "action", nullable = false, length = 20)
    private String action;

    @Column(name = "actorName", length = 100)
    private String actorName;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "proofUrl", length = 255)
    private String proofUrl;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
