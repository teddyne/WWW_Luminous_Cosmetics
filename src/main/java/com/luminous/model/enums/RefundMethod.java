package com.luminous.model.enums;

public enum RefundMethod {

    POINTS("Hoàn vào ví điểm"),
    BANK("Chuyển khoản ngân hàng"),
    MOMO("Ví MoMo"),
    VNPAY("Hoàn về VNPay");

    private final String label;

    RefundMethod(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static RefundMethod from(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return RefundMethod.valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
