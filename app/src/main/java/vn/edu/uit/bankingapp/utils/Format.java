package vn.edu.uit.bankingapp.utils;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Định dạng tiền và thời gian để hiển thị, dùng ở khắp các màn. Tiền viết kiểu Việt Nam (dấu chấm ngăn hàng
 * nghìn), giờ luôn đổi từ giờ UTC của server sang giờ Việt Nam.
 */
public class Format {

    private static final DecimalFormat MONEY;

    static {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.US);
        s.setGroupingSeparator('.');   // 12450000 -> 12.450.000
        MONEY = new DecimalFormat("#,###", s);
    }

    // 12450000 -> "12.450.000"
    public static String money(long amount) {
        return MONEY.format(amount);
    }

    // Có dấu: tiền vào "+150.000", tiền ra "−45.000"
    public static String signedMoney(long amount, boolean isIn) {
        return (isIn ? "+" : "−") + money(amount);
    }

    // Giờ ISO của server "2026-11-12T03:05:00Z" -> "10:05 · 12/11/2026" (giờ Việt Nam)
    public static String dateTime(String iso) {
        if (iso == null) return "";
        try {
            java.time.ZonedDateTime z = java.time.Instant.parse(iso).atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
            return String.format(Locale.US, "%02d:%02d · %02d/%02d/%04d", z.getHour(), z.getMinute(),
                    z.getDayOfMonth(), z.getMonthValue(), z.getYear());
        } catch (Exception e) {
            return "";
        }
    }
}
