package com.luminous.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/** Thong bao: ca nhan cua 1 tai khoan (scope USER), hoac su kien chung cua shop cho trang quan tri (scope ADMIN). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "Notification")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "notificationID")
    private Integer id;

    /** Nguoi nhan. NULL = thong bao chung cua shop (scope ADMIN), khong gan tai khoan nao. */
    @Column(name = "userID")
    private Integer userId;

    /** USER: thong bao ca nhan cua 1 tai khoan; ADMIN: su kien chung cua shop cho trang quan tri. */
    @Column(name = "scope", nullable = false, length = 20)
    private String scope = "USER";

    /** ORDER / POINTS / REVIEW / RETURN / SYSTEM. */
    @Column(name = "notificationType", nullable = false)
    private String type;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "content", columnDefinition = "TEXT")
    private String message;

    /** Duong dan mo khi bam vao thong bao, vi du /account/orders. */
    @Column(name = "actionUrl")
    private String link;

    @Column(name = "isRead", nullable = false)
    private Boolean isRead = false;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
