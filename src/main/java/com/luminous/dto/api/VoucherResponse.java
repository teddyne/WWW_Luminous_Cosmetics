package com.luminous.dto.api;

import com.luminous.model.Voucher;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Voucher tra ra JSON (chi cac truong khach can biet de ap dung). */
public record VoucherResponse(
        String code,
        String name,
        String description,
        String discountType,
        BigDecimal discountValue,
        BigDecimal maxDiscountAmount,
        BigDecimal minOrderValue,
        LocalDateTime startDate,
        LocalDateTime endDate,
        boolean active,
        Integer usageLimit,
        Integer usedCount) {

    public static VoucherResponse from(Voucher voucher) {
        return new VoucherResponse(
                voucher.getVoucherCode(),
                voucher.getVoucherName(),
                voucher.getDescription(),
                voucher.getDiscountType() != null ? voucher.getDiscountType().name() : null,
                voucher.getDiscountValue(),
                voucher.getMaxDiscountAmount(),
                voucher.getMinOrderValue(),
                voucher.getStartDate(),
                voucher.getEndDate(),
                Boolean.TRUE.equals(voucher.getIsActive()),
                voucher.getUsageLimit(),
                voucher.getUsedCount());
    }
}
