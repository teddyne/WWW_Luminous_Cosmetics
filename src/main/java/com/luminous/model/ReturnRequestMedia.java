package com.luminous.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/** Anh / video bang chung kem theo 1 yeu cau tra hang. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ReturnRequestMedia")
public class ReturnRequestMedia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mediaID")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requestID", nullable = false)
    private ReturnRequest request;

    /** IMAGE / VIDEO. */
    @Column(name = "mediaType", nullable = false, length = 10)
    private String mediaType;

    @Column(name = "mediaUrl", nullable = false, length = 500)
    private String mediaUrl;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
