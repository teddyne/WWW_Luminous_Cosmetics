package com.luminous.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/** Form yeu cau tra hang / hoan tien (modal tra hang o trang Don mua + trang form rieng). */
@Getter
@Setter
public class ReturnForm {

    /** RECEIVED_DAMAGED: da nhan hang nhung hang co van de; NOT_RECEIVED: chua nhan / nhan thieu. */
    private String situation;

    @NotBlank(message = "Vui lòng chọn lý do trả hàng")
    private String reason;

    /** Ly do tu nhap khi chon "Lý do khác". */
    private String customReason;

    /** Ghi chu them (tinh trang san pham, dia chi nhan lai hang...). */
    private String note;

    /** POINTS: hoan vao vi diem (nhan ngay); BANK: chuyen khoan; MOMO: vi MoMo; VNPAY: hoan ve VNPay. */
    private String refundMethod;

    /** Chi khi refundMethod = BANK. */
    private String refundBankName;
    private String refundAccountNumber;
    private String refundAccountHolder;

    /** Chi khi refundMethod = MOMO: so dien thoai MoMo (10 so, bat dau bang 0). */
    private String refundMomoPhone;
}
