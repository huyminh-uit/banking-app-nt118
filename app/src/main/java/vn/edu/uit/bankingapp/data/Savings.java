package vn.edu.uit.bankingapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Sổ tiết kiệm của người dùng: 2 sổ mẫu + sổ mở mới (lưu trong máy). */
public final class Savings {

    public static class Book implements Serializable {
        public final String code;
        public final int months;
        public final double rate;      // %/năm
        public final long amount;
        public final long openedAt;    // mili giây
        public final boolean monthly;  // nhận lãi hằng tháng
        public final boolean renew;    // tự tái tục

        public Book(String code, int months, double rate, long amount, long openedAt,
                    boolean monthly, boolean renew) {
            this.code = code;
            this.months = months;
            this.rate = rate;
            this.amount = amount;
            this.openedAt = openedAt;
            this.monthly = monthly;
            this.renew = renew;
        }

        public String name() {
            return "Tiết kiệm " + months + " tháng";
        }

        public long maturityAt() {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(openedAt);
            c.add(Calendar.MONTH, months);
            return c.getTimeInMillis();
        }

        /** Lãi cả kỳ nếu giữ đến hạn. */
        public long interest() {
            return Math.round(amount * rate / 100.0 * months / 12.0);
        }

        public int daysPassed() {
            return (int) Math.max(0, (System.currentTimeMillis() - openedAt) / 86_400_000L);
        }

        public int daysTotal() {
            return (int) Math.max(1, (maturityAt() - openedAt) / 86_400_000L);
        }

        /** Rút trước hạn: chỉ hưởng lãi không kỳ hạn 0,1%/năm. */
        public long earlyPayout() {
            return amount + Math.round(amount * 0.001 * daysPassed() / 365.0);
        }

        String encode() {
            return code + "|" + months + "|" + rate + "|" + amount + "|" + openedAt + "|" + monthly + "|" + renew;
        }

        @Nullable
        static Book decode(String s) {
            String[] p = s.split("\\|");
            if (p.length != 7) return null;
            try {
                return new Book(p[0], Integer.parseInt(p[1]), Double.parseDouble(p[2]), Long.parseLong(p[3]),
                        Long.parseLong(p[4]), Boolean.parseBoolean(p[5]), Boolean.parseBoolean(p[6]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    private static final String PREFS = "savings";
    private static final String KEY_BOOKS = "books";
    private static final String KEY_CLOSED = "closed";

    private Savings() {}

    private static long date(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d);
        return c.getTimeInMillis();
    }

    public static List<Book> list(Context c) {
        Set<String> closed = prefs(c).getStringSet(KEY_CLOSED, new HashSet<>());
        List<Book> out = new ArrayList<>();
        Book[] samples = {
                new Book("TK-0081", 6, 5.2, 5_000_000, date(2026, 10, 8), false, true),
                new Book("TK-0064", 3, 4.5, 2_000_000, date(2026, 9, 20), false, true)};
        for (Book b : samples) if (!closed.contains(b.code)) out.add(b);
        for (String s : prefs(c).getStringSet(KEY_BOOKS, new HashSet<>())) {
            Book b = Book.decode(s);
            if (b != null && !closed.contains(b.code)) out.add(b);
        }
        return out;
    }

    @Nullable
    public static Book find(Context c, String code) {
        for (Book b : list(c)) if (b.code.equals(code)) return b;
        return null;
    }

    public static long total(Context c) {
        long sum = 0;
        for (Book b : list(c)) sum += b.amount;
        return sum;
    }

    /** Mở sổ mới, trả về sổ vừa tạo. */
    public static Book open(Context c, int months, double rate, long amount, boolean monthly, boolean renew) {
        String code = String.format(Locale.US, "TK-%04d", 100 + (System.currentTimeMillis() / 1000) % 9900);
        Book b = new Book(code, months, rate, amount, System.currentTimeMillis(), monthly, renew);
        Set<String> set = new HashSet<>(prefs(c).getStringSet(KEY_BOOKS, new HashSet<>()));
        set.add(b.encode());
        prefs(c).edit().putStringSet(KEY_BOOKS, set).apply();
        return b;
    }

    /** Tất toán sổ. */
    public static void close(Context c, String code) {
        Set<String> set = new HashSet<>(prefs(c).getStringSet(KEY_CLOSED, new HashSet<>()));
        set.add(code);
        prefs(c).edit().putStringSet(KEY_CLOSED, set).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
