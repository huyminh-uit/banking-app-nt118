package vn.edu.uit.bankingapp.utils;

import android.content.Context;

import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.model.Transaction;

/** Hạn mức chuyển tiền (màn 43). */
public final class Limits {

    public static final long PER_TRANSACTION = 100_000_000L;
    public static final long DEFAULT_DAILY = 200_000_000L;
    public static final long MIN_DAILY = 10_000_000L;
    public static final long MAX_DAILY = 500_000_000L;
    public static final long NO_FACE = 10_000_000L;

    private static final String KEY_DAILY = "daily_limit";

    private Limits() {}

    public static long daily(Context c) {
        try {
            return Long.parseLong(AppSettings.getString(c, KEY_DAILY, String.valueOf(DEFAULT_DAILY)));
        } catch (NumberFormatException e) {
            return DEFAULT_DAILY;
        }
    }

    public static void setDaily(Context c, long value) {
        AppSettings.setString(c, KEY_DAILY, String.valueOf(value));
    }

    /** Tổng tiền đã chuyển đi hôm nay (dữ liệu mẫu; sau này lấy từ API). */
    public static long usedToday() {
        long sum = 0;
        for (Transaction t : MockData.getTransactions()) {
            if (!t.isIn && t.dateLabel.startsWith("HÔM NAY")) sum += t.amount;
        }
        return sum;
    }
}
