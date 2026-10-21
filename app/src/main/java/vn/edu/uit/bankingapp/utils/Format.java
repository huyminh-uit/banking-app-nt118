package vn.edu.uit.bankingapp.utils;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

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
}