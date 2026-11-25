package vn.edu.uit.bankingapp.utils;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.model.TransferRequest;

/**
 * Tạo và đọc mã QR nhận tiền theo chuẩn VietQR (EMVCo của NAPAS) — app ngân hàng khác cũng đọc được.
 * Mỗi trường gồm: mã 2 số + độ dài 2 số + giá trị, cuối cùng là mã kiểm tra CRC16 (trường 63).
 * Vẫn đọc được mã cũ dạng bankingapp://pay?acc=... của các bản app trước.
 */
public final class QrCodes {

    private static final String SCHEME = "bankingapp";
    private static final String HOST = "pay";
    private static final String NAPAS_GUID = "A000000727";

    private QrCodes() {}

    /** Mã QR nhận tiền vào tài khoản Banking App; amount = 0 thì người chuyển tự nhập số tiền. */
    public static String payload(String accountDigits, String name, long amount, String note) {
        String beneficiary = field("00", Banks.INTERNAL.bin) + field("01", accountDigits);
        String merchant = field("00", NAPAS_GUID) + field("01", beneficiary) + field("02", "QRIBFTTA");
        StringBuilder s = new StringBuilder()
                .append(field("00", "01"))
                .append(field("01", amount > 0 ? "12" : "11"))   // 12: mã có sẵn số tiền, 11: mã dùng nhiều lần
                .append(field("38", merchant))
                .append(field("53", "704"))                      // VND
                .append(amount > 0 ? field("54", String.valueOf(amount)) : "")
                .append(field("58", "VN"));
        String clean = ascii(note);
        if (!clean.isEmpty()) s.append(field("62", field("08", clean.length() > 50 ? clean.substring(0, 50) : clean)));
        s.append("6304");
        return s.append(crc16(s.toString())).toString();
    }

    /** Đọc nội dung QR; không phải mã chuyển khoản hợp lệ (hoặc ngân hàng chưa hỗ trợ) thì trả về null. */
    @Nullable
    public static TransferRequest parse(String raw) {
        if (raw == null) return null;
        raw = raw.trim();
        if (raw.startsWith("000201")) return parseVietQr(raw);
        return parseOld(raw);
    }

    @Nullable
    private static TransferRequest parseVietQr(String raw) {
        // Kiểm tra CRC: 4 ký tự cuối là CRC của toàn bộ phần trước nó
        if (raw.length() < 12 || !raw.substring(raw.length() - 8, raw.length() - 4).equals("6304")) return null;
        String body = raw.substring(0, raw.length() - 4);
        if (!crc16(body).equalsIgnoreCase(raw.substring(raw.length() - 4))) return null;

        Map<String, String> top = tlv(raw);
        if (top == null || top.get("38") == null) return null;
        Map<String, String> merchant = tlv(top.get("38"));
        if (merchant == null || !NAPAS_GUID.equals(merchant.get("00")) || merchant.get("01") == null) return null;
        Map<String, String> beneficiary = tlv(merchant.get("01"));
        if (beneficiary == null) return null;

        Banks.Bank bank = Banks.byBin(beneficiary.get("00"));
        String account = Ui.digits(beneficiary.get("01"));
        if (bank == null || account.isEmpty()) return null;

        TransferRequest r = new TransferRequest();
        r.bankCode = bank.code;
        r.accountNo = account;
        r.receiverName = top.get("59") == null ? "" : top.get("59");
        try {
            r.amount = top.get("54") == null ? 0 : Math.round(Double.parseDouble(top.get("54")));
        } catch (NumberFormatException e) {
            r.amount = 0;
        }
        Map<String, String> extra = top.get("62") == null ? null : tlv(top.get("62"));
        r.note = extra != null && extra.get("08") != null ? extra.get("08") : "";
        return r;
    }

    /** Mã QR kiểu cũ của app: bankingapp://pay?acc=...&name=...&amount=...&note=... */
    @Nullable
    private static TransferRequest parseOld(String raw) {
        Uri u = Uri.parse(raw);
        if (!SCHEME.equals(u.getScheme()) || !HOST.equals(u.getHost())) return null;

        TransferRequest r = new TransferRequest();
        r.bankCode = Banks.INTERNAL_CODE;
        r.accountNo = Ui.digits(u.getQueryParameter("acc"));
        if (r.accountNo.isEmpty()) return null;

        String name = u.getQueryParameter("name");
        r.receiverName = name == null ? "" : name;
        try {
            String amount = u.getQueryParameter("amount");
            r.amount = amount == null ? 0 : Long.parseLong(amount);
        } catch (NumberFormatException e) {
            r.amount = 0;
        }
        String note = u.getQueryParameter("note");
        r.note = note == null ? "" : note;
        return r;
    }

    private static String field(String id, String value) {
        return id + String.format(Locale.US, "%02d", value.length()) + value;
    }

    /** Tách chuỗi "mã-độ dài-giá trị" thành map; sai cấu trúc thì null. */
    @Nullable
    private static Map<String, String> tlv(String s) {
        Map<String, String> map = new HashMap<>();
        int i = 0;
        try {
            while (i < s.length()) {
                String id = s.substring(i, i + 2);
                int len = Integer.parseInt(s.substring(i + 2, i + 4));
                map.put(id, s.substring(i + 4, i + 4 + len));
                i += 4 + len;
            }
        } catch (RuntimeException e) {
            return null;
        }
        return map;
    }

    /** CRC16-CCITT (đa thức 0x1021, giá trị đầu 0xFFFF) theo chuẩn EMVCo. */
    static String crc16(String s) {
        int crc = 0xFFFF;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int k = 0; k < 8; k++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                crc &= 0xFFFF;
            }
        }
        return String.format(Locale.US, "%04X", crc);
    }

    /** Lời nhắn trong VietQR nên là chữ không dấu. */
    private static String ascii(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Vẽ mã QR thành ảnh vuông size x size pixel. */
    @Nullable
    public static Bitmap bitmap(String text, int size, int darkColor) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.MARGIN, 1);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H); // chịu được logo đè giữa
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = m.get(x, y) ? darkColor : Color.WHITE;
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
        } catch (WriterException e) {
            return null;
        }
    }
}
