package vn.edu.uit.bankingapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Liên kết ví điện tử (màn 84–90). Chỉ hiện chữ cái đầu trên ô màu, không dùng logo thật.
 * Chưa có backend nên trạng thái liên kết lưu trong máy; mặc định đã liên kết sẵn Ví MoMo.
 */
public final class Wallets {

    /** Một ví hỗ trợ liên kết. */
    public static class Wallet {
        public final String key, name, letters;
        public final int color;

        Wallet(String key, String name, String letters, int color) {
            this.key = key;
            this.name = name;
            this.letters = letters;
            this.color = color;
        }
    }

    public static final Wallet[] ALL = {
            new Wallet("momo", "Ví MoMo", "M", 0xFFE0409E),
            new Wallet("zalopay", "ZaloPay", "Z", 0xFF2E86F5),
            new Wallet("vnpay", "Ví VNPAY", "VN", 0xFFC2557A),
            new Wallet("shopeepay", "ShopeePay", "S", 0xFFEE7A97),
            new Wallet("cake", "Cake", "C", 0xFFE64DB4),
            new Wallet("viettel", "Viettel Money", "VT", 0xFF129C97)
    };

    /** Các mức hạn mức thanh toán qua ví mỗi ngày. */
    public static final long[] LIMITS = {2_000_000L, 5_000_000L, 10_000_000L, 20_000_000L};

    /** Giao dịch thanh toán qua ví. */
    public static class Tx implements java.io.Serializable {
        public final String walletKey, merchant, shortMerchant, time, day, content, code;
        public final long amount, balanceAfter;

        Tx(String walletKey, String merchant, String shortMerchant, String time, String day, String content,
           String code, long amount, long balanceAfter) {
            this.walletKey = walletKey;
            this.merchant = merchant;
            this.shortMerchant = shortMerchant;
            this.time = time;
            this.day = day;
            this.content = content;
            this.code = code;
            this.amount = amount;
            this.balanceAfter = balanceAfter;
        }
    }

    // Lịch sử mẫu, sau này lấy từ API
    private static final Tx[] HISTORY = {
            new Tx("momo", "Cửa hàng tiện lợi Sao Mai", "Sao Mai", "18:20", "15/10/2026", "MOMO MP-58210",
                    "LK26288 1820 07", 150_000, 12_300_000)
    };

    private static final String PREFS = "wallets";

    private Wallets() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static Wallet get(String key) {
        for (Wallet w : ALL) if (w.key.equals(key)) return w;
        return ALL[0];
    }

    public static boolean isLinked(Context c, String key) {
        return prefs(c).getBoolean(key + "_linked", key.equals("momo"));
    }

    public static String since(Context c, String key) {
        return prefs(c).getString(key + "_since", "15/10/2026");
    }

    public static long limit(Context c, String key) {
        return prefs(c).getLong(key + "_limit", 5_000_000L);
    }

    public static void setLimit(Context c, String key, long value) {
        prefs(c).edit().putLong(key + "_limit", value).apply();
    }

    /** Cho phép ví trừ tiền (tắt = tạm khoá). */
    public static boolean isEnabled(Context c, String key) {
        return prefs(c).getBoolean(key + "_enabled", true);
    }

    public static void setEnabled(Context c, String key, boolean value) {
        prefs(c).edit().putBoolean(key + "_enabled", value).apply();
    }

    public static void link(Context c, String key, long limit) {
        String today = new SimpleDateFormat("dd/MM/yyyy", Ui.VI).format(new Date());
        prefs(c).edit().putBoolean(key + "_linked", true).putString(key + "_since", today)
                .putLong(key + "_limit", limit).putBoolean(key + "_enabled", true).apply();
    }

    public static void unlink(Context c, String key) {
        prefs(c).edit().putBoolean(key + "_linked", false).apply();
    }

    public static List<Wallet> linked(Context c) {
        List<Wallet> list = new ArrayList<>();
        for (Wallet w : ALL) if (isLinked(c, w.key)) list.add(w);
        return list;
    }

    /** Giao dịch qua các ví đang liên kết, mới nhất trước. */
    public static List<Tx> transactions(Context c) {
        List<Tx> list = new ArrayList<>();
        for (Tx t : HISTORY) if (isLinked(c, t.walletKey)) list.add(t);
        return list;
    }

    /** Tổng tiền ví đã trừ trong một ngày (dd/MM/yyyy). */
    public static long usedOn(String walletKey, String day) {
        long sum = 0;
        for (Tx t : HISTORY) if (t.walletKey.equals(walletKey) && t.day.equals(day)) sum += t.amount;
        return sum;
    }

    public static long usedToday(String walletKey) {
        return usedOn(walletKey, new SimpleDateFormat("dd/MM/yyyy", Ui.VI).format(new Date()));
    }
}
