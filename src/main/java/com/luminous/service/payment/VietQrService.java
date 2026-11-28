package com.luminous.service.payment;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.luminous.service.admin.ShopSettingsService;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;


//Sinh ma VietQR tu tai khoan ngan hang cua shop trong Cai dat > Thanh toan.
@Service
public class VietQrService {

    //Tai khoan nhan tien (tu Cai dat > Thanh toan).
    public record Account(String bankName, String accountNumber, String holderName) {
        public boolean configured() {
            return bankName != null && !bankName.isBlank()
                    && accountNumber != null && !accountNumber.isBlank();
        }
    }

    //Ma BIN cua NAPAS theo ten ngan hang (ten da chuan hoa, khong dau).
    private static final Map<String, String> BANK_BINS = new HashMap<>();
    static {
        BANK_BINS.put("vietcombank", "970436");
        BANK_BINS.put("vcb", "970436");
        BANK_BINS.put("bidv", "970418");
        BANK_BINS.put("vietinbank", "970415");
        BANK_BINS.put("ctg", "970415");
        BANK_BINS.put("agribank", "970405");
        BANK_BINS.put("mbbank", "970422");
        BANK_BINS.put("mb", "970422");
        BANK_BINS.put("techcombank", "970407");
        BANK_BINS.put("tcb", "970407");
        BANK_BINS.put("acb", "970416");
        BANK_BINS.put("vpbank", "970432");
        BANK_BINS.put("tpbank", "970423");
        BANK_BINS.put("sacombank", "970403");
        BANK_BINS.put("hdbank", "970437");
        BANK_BINS.put("shb", "970443");
        BANK_BINS.put("vib", "970441");
        BANK_BINS.put("eximbank", "970431");
        BANK_BINS.put("msb", "970426");
        BANK_BINS.put("ocb", "970448");
        BANK_BINS.put("seabank", "970440");
        BANK_BINS.put("ncb", "970419");
        BANK_BINS.put("vietbank", "970433");
        BANK_BINS.put("kienlongbank", "970452");
        BANK_BINS.put("bvbank", "970454");
        BANK_BINS.put("namabank", "970428");
        BANK_BINS.put("bacabank", "970409");
        BANK_BINS.put("abbank", "970425");
        BANK_BINS.put("scb", "970429");
        BANK_BINS.put("vietabank", "970427");
    }

    private final ShopSettingsService settings;

    public VietQrService(ShopSettingsService settings) {
        this.settings = settings;
    }

    public Account account() {
        var view = settings.view();
        return new Account(view.bankName(), view.bankAccount(), view.bankHolder());
    }

    //Ma BIN cua ngan hang trong cai dat
    public String bankBin() {
        Account account = account();
        if (account.bankName() == null) {
            return "";
        }
        return BANK_BINS.getOrDefault(normalize(account.bankName()), "");
    }

    /**
     * Chuoi payload EMVCo cua ma VietQR dong (so tien + noi dung). Tra rong
     * khi chua cau hinh tai khoan, ngan hang la, hoac thieu so tien/noi dung.
     */
    public String buildPayload(BigDecimal amount, String addInfo) {
        Account account = account();
        String bin = bankBin();
        if (!account.configured() || bin.isBlank() || amount == null || addInfo == null
                || addInfo.isBlank()) {
            return "";
        }
        String amountText = amount.setScale(0, RoundingMode.HALF_UP).toPlainString();
        String beneficiary = tlv("00", bin) + tlv("01", account.accountNumber().trim());
        String merchant = tlv("00", "A000000727") + tlv("01", beneficiary)
                + tlv("02", "QRIBFTTA");
        String payload = tlv("00", "01") + tlv("01", "12") + tlv("38", merchant)
                + tlv("53", "704") + tlv("54", amountText) + tlv("58", "VN")
                + tlv("62", tlv("08", addInfo.trim())) + "6304";
        return payload + String.format("%04X", crc16(payload.getBytes(StandardCharsets.US_ASCII)));
    }

    public byte[] qrPng(BigDecimal amount, String addInfo) {
        String payload = buildPayload(amount, addInfo);
        if (payload.isBlank()) {
            return null;
        }
        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 4);
            BitMatrix matrix = new QRCodeWriter()
                    .encode(payload, BarcodeFormat.QR_CODE, 400, 400, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            return null;
        }
    }

    private static String tlv(String tag, String value) {
        int length = value.getBytes(StandardCharsets.US_ASCII).length;
        return tag + String.format("%02d", length) + value;
    }

    static int crc16(byte[] data) {
        int crc = 0xFFFF;
        for (byte b : data) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF;
            }
        }
        return crc;
    }

    private static String normalize(String s) {
        String noAccent = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccent.toLowerCase().replaceAll("[^a-z0-9]", "");
    }
}
