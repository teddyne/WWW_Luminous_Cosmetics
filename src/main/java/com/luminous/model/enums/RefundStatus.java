package com.luminous.model.enums;

public enum RefundStatus {

    PENDING("Chờ xử lý"),
    COMPLETED("Đã hoàn tiền");

    private final String label;

    RefundStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static RefundStatus from(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return RefundStatus.valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
