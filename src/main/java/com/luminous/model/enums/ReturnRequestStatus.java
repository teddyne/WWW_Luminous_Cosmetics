package com.luminous.model.enums;

/** Trang thai yeu cau tra hang (khach gui -> admin duyet). */
public enum ReturnRequestStatus {

    PENDING("Chờ duyệt"),
    APPROVED("Đã duyệt"),
    REJECTED("Đã từ chối"),
    CANCELLED("Đã hủy");

    private final String label;

    ReturnRequestStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static ReturnRequestStatus from(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return ReturnRequestStatus.valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
