package vn.edu.uit.bankingapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Khoản vay (màn 71–82): 2 sản phẩm vay, cách tính lịch trả nợ và khoản vay đang có.
 * Chưa có backend nên khoản vay mẫu và hồ sơ đã gửi lưu trong máy.
 */
public final class Loans {

    public static final int CONSUMER = 0;
    public static final int BUSINESS = 1;

    /** Sản phẩm vay. */
    public static class Product {
        public final int type;
        public final String name;       // "Vay tiêu dùng"
        public final String longName;   // "Vay tiêu dùng tín chấp"
        public final double rate;       // %/năm
        public final int[] terms;       // tháng
        public final long min, max, defaultAmount;
        public final int defaultTerm;   // vị trí trong terms

        Product(int type, String name, String longName, double rate, int[] terms,
                long min, long max, long defaultAmount, int defaultTerm) {
            this.type = type;
            this.name = name;
            this.longName = longName;
            this.rate = rate;
            this.terms = terms;
            this.min = min;
            this.max = max;
            this.defaultAmount = defaultAmount;
            this.defaultTerm = defaultTerm;
        }

        /** "12%/năm", "10,5%/năm" */
        public String rateText() {
            return Loans.rateText(rate);
        }
    }

    public static final Product[] PRODUCTS = {
            new Product(CONSUMER, "Vay tiêu dùng", "Vay tiêu dùng tín chấp", 12, new int[]{6, 12, 24, 36},
                    10_000_000L, 300_000_000L, 50_000_000L, 1),
            new Product(BUSINESS, "Vay kinh doanh", "Vay vốn kinh doanh", 10.5, new int[]{12, 24, 36, 60},
                    10_000_000L, 1_000_000_000L, 200_000_000L, 1)
    };

    /** Vay kinh doanh không tài sản đảm bảo tối đa 300 triệu. */
    public static final long UNSECURED_MAX = 300_000_000L;
    /** Thế chấp sổ tiết kiệm được giảm lãi 1,5%/năm. */
    public static final double SAVINGS_DISCOUNT = 1.5;
    public static final int PAY_DAY = 15;

    public static Product product(int type) {
        return PRODUCTS[type == BUSINESS ? 1 : 0];
    }

    public static String rateText(double rate) {
        String s = rate == Math.floor(rate) ? String.valueOf((long) rate)
                : String.format(Locale.US, "%.1f", rate).replace('.', ',');
        return s + "%/năm";
    }

    // ---------------- Lịch trả nợ ----------------

    /** Một kỳ trả nợ. */
    public static class Row {
        public int index;
        public Calendar date;
        public long principal, interest, total;
    }

    /** Ngày trả kỳ đầu: ngày 15 tháng sau. */
    public static Calendar firstDue() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.add(Calendar.MONTH, 1);
        c.set(Calendar.DAY_OF_MONTH, PAY_DAY);
        return c;
    }

    /**
     * Dư nợ giảm dần: gốc chia đều, lãi tính trên dư nợ còn lại.
     * Trả đều: mỗi kỳ trả cùng một số tiền (gốc + lãi).
     */
    public static List<Row> schedule(long amount, int months, double ratePerYear, boolean equal, Calendar first) {
        List<Row> rows = new ArrayList<>();
        double r = ratePerYear / 100 / 12;
        double principalEach = (double) amount / months;
        double pmt = equal ? payment(amount, months, ratePerYear) : 0;
        double balance = amount;
        for (int k = 1; k <= months; k++) {
            Row row = new Row();
            row.index = k;
            row.date = (Calendar) first.clone();
            row.date.add(Calendar.MONTH, k - 1);
            double interest = balance * r;
            double principal = equal ? pmt - interest : principalEach;
            row.interest = Math.round(interest);
            row.principal = Math.round(principal);
            row.total = equal ? Math.round(pmt) : row.principal + row.interest;
            balance -= principal;
            rows.add(row);
        }
        return rows;
    }

    /** Số tiền trả mỗi kỳ khi trả đều. */
    public static double payment(long amount, int months, double ratePerYear) {
        double r = ratePerYear / 100 / 12;
        return amount * r / (1 - Math.pow(1 + r, -months));
    }

    public static long totalInterest(List<Row> rows) {
        long sum = 0;
        for (Row row : rows) sum += row.interest;
        return sum;
    }

    // ---------------- Khoản vay đang có (màn 71, 82) ----------------

    private static final String PREFS = "loans";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Khoản vay mẫu: vay tiêu dùng 24 triệu, 12 kỳ, kỳ đầu 15/06/2026, đã trả 5 kỳ. */
    public static class Active {
        public final String code = "VAY-26135-0042";
        public final long amount = 24_000_000L;
        public final int months = 12;
        public final double rate = 12;
        public int paid;
        public boolean closed;
        public boolean autoDebit;

        public Calendar first() {
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(2026, Calendar.JUNE, PAY_DAY);
            return c;
        }

        public List<Row> rows() {
            return schedule(amount, months, rate, false, first());
        }

        /** Dư nợ gốc còn lại. */
        public long remaining() {
            long sum = 0;
            List<Row> rows = rows();
            for (int i = paid; i < rows.size(); i++) sum += rows.get(i).principal;
            return closed ? 0 : sum;
        }

        /** Kỳ cần trả tiếp theo, null nếu đã trả hết. */
        public Row next() {
            List<Row> rows = rows();
            return closed || paid >= rows.size() ? null : rows.get(paid);
        }
    }

    public static Active active(Context c) {
        Active a = new Active();
        a.paid = prefs(c).getInt("paid", 5);
        a.closed = prefs(c).getBoolean("closed", false);
        a.autoDebit = prefs(c).getBoolean("auto_debit", true);
        return a;
    }

    public static void payNext(Context c) {
        Active a = active(c);
        prefs(c).edit().putInt("paid", Math.min(a.months, a.paid + 1)).apply();
    }

    public static void close(Context c) {
        prefs(c).edit().putBoolean("closed", true).apply();
    }

    public static void setAutoDebit(Context c, boolean on) {
        prefs(c).edit().putBoolean("auto_debit", on).apply();
    }

    // ---------------- Hồ sơ vay đã gửi (màn 77) ----------------

    /** Lưu hồ sơ: "mã|loại|số tiền|kỳ hạn|thời gian". */
    public static void submit(Context c, String code, int type, long amount, int months, String sentAt) {
        String old = prefs(c).getString("apps", "");
        String item = code + "|" + type + "|" + amount + "|" + months + "|" + sentAt;
        prefs(c).edit().putString("apps", old.isEmpty() ? item : old + ";" + item).apply();
    }

    public static List<String[]> applications(Context c) {
        List<String[]> list = new ArrayList<>();
        for (String s : prefs(c).getString("apps", "").split(";")) {
            String[] p = s.split("\\|");
            if (p.length == 5) list.add(p);
        }
        return list;
    }

    /** Mã hồ sơ dạng VAY-26288-0071: năm, ngày trong năm, số ngẫu nhiên. */
    public static String newCode(String prefix) {
        Calendar now = Calendar.getInstance();
        return String.format(Locale.US, "%s-%02d%03d-%04d", prefix, now.get(Calendar.YEAR) % 100,
                now.get(Calendar.DAY_OF_YEAR), new Random().nextInt(10_000));
    }
}
