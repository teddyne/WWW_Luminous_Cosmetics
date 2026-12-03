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
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Lich su admin sua so luong / xoa mon trong don hang (chi don PENDING
 * chua thanh toan). Moi lan sua/xoa la 1 dong, de hien o chi tiet don admin:
 * admin nao, luc nao, mon nao, tu so luong bao nhieu thanh bao nhieu, tong
 * tien don tu bao nhieu thanh bao nhieu.
 * action: UPDATE_QUANTITY (doi so luong) / REMOVE_ITEM (xoa mon khoi don).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "OrderEditHistory")
public class OrderEditHistory {

    public static final String UPDATE_QUANTITY = "UPDATE_QUANTITY";
    public static final String REMOVE_ITEM = "REMOVE_ITEM";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "orderEditID")
    private Long id;

    @Column(name = "orderID", nullable = false)
    private Integer orderId;

    @Column(name = "orderDetailID")
    private Integer orderDetailId;

    @Column(name = "adminID")
    private Integer adminId;

    @Column(name = "adminName", length = 100)
    private String adminName;

    @Column(name = "action", nullable = false, length = 30)
    private String action;

    @Column(name = "productName", length = 200)
    private String productName;

    @Column(name = "oldQuantity")
    private Integer oldQuantity;

    @Column(name = "newQuantity")
    private Integer newQuantity;

    @Column(name = "oldTotalAmount", precision = 12, scale = 2)
    private BigDecimal oldTotalAmount;

    @Column(name = "newTotalAmount", precision = 12, scale = 2)
    private BigDecimal newTotalAmount;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "createdAt", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
