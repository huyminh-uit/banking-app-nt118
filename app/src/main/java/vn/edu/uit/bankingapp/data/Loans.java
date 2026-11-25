package vn.edu.uit.bankingapp.data;

import android.app.Activity;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.LoanRequest;

/**
 * Khoản vay (màn 71–82): 2 sản phẩm vay, cách tính lịch trả nợ và khoản vay đang có.
 * Hồ sơ vay, giải ngân, trả nợ xử lý trên server (API /loans); lịch trả nợ ở đây chỉ để xem trước.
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

    // ---------------- Hồ sơ / khoản vay trên server (màn 71, 77, 82) ----------------

    private static final List<Dto.Loan> LIST = new ArrayList<>();

    /** Tải lại danh sách hồ sơ và khoản vay. */
    public static void refresh(Activity a, Runnable done) {
        Api.call(a, Api.get().loans(), r -> {
            LIST.clear();
            if (r.items != null) LIST.addAll(r.items);
            done.run();
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_SHORT).show();
            done.run();
        });
    }

    public static List<Dto.Loan> list() {
        return new ArrayList<>(LIST);
    }

    public static boolean isBusiness(Dto.Loan l) {
        return "business".equals(l.product);
    }

    /** Gửi hồ sơ vay; verifyToken là mã OTP ký hợp đồng (purpose "confirm"). */
    public static void submit(Activity a, LoanRequest req, String verifyToken, Api.Ok<Dto.Loan> ok, Api.Fail fail) {
        Dto.LoanReq b = new Dto.LoanReq();
        b.product = req.type == BUSINESS ? "business" : "consumer";
        b.amount = req.amount;
        b.months = req.months;
        b.method = req.equalPayment ? "equal" : "declining";
        b.purpose = req.purpose;
        b.verifyToken = verifyToken;
        if (req.type == BUSINESS) {
            b.collateral = req.collateral == 1 ? "savings" : req.collateral == 2 ? "realestate" : "none";
            b.business = new Dto.Business();
            b.business.name = req.bizName;
            b.business.field = req.bizField;
            b.business.taxCode = req.taxCode;
            b.business.revenue = req.revenue;
            b.income = req.revenue;
        } else {
            b.job = req.job;
            b.income = req.income;
        }
        Api.call(a, Api.get().applyLoan(b), l -> {
            LIST.add(0, l);
            ok.run(l);
        }, fail);
    }

    public static void load(Activity a, String code, Api.Ok<Dto.Loan> ok) {
        Api.call(a, Api.get().loan(code), ok, e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    /** Trả kỳ tiếp theo (pay = true) hoặc tất toán trước hạn. Xong thì cập nhật số dư. */
    public static void pay(Activity a, String code, boolean settle, String pinToken, Api.Ok<Dto.Loan> ok) {
        Dto.PinTokenReq body = new Dto.PinTokenReq(pinToken);
        Api.call(a, settle ? Api.get().settleLoan(code, body) : Api.get().payLoan(code, body), l -> {
            AccountStore.refresh(a, null);
            ok.run(l);
        }, e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    public static void setAutoDebit(Activity a, String code, boolean on, Api.Ok<Dto.Loan> ok, Api.Fail fail) {
        Api.call(a, Api.get().setAutoDebit(code, new Dto.AutoDebitReq(on)), ok, fail);
    }

    public static void cancel(Activity a, String code, Api.Ok<Dto.Loan> ok) {
        Api.call(a, Api.get().cancelLoan(code, new Dto.Ok()), ok,
                e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    public static String statusText(Dto.Loan l) {
        switch (l.status == null ? "" : l.status) {
            case "pending": return "Đang thẩm định";
            case "active": return l.overdue ? "Quá hạn" : "Đang vay";
            case "rejected": return "Bị từ chối";
            case "cancelled": return "Đã huỷ hồ sơ";
            case "closed": return "Đã tất toán";
            default: return l.status;
        }
    }

    /** "2026-06-15" -> Calendar. */
    public static Calendar date(String ymd) {
        Calendar c = Calendar.getInstance();
        c.clear();
        if (ymd == null || ymd.length() < 10) return c;
        c.set(Integer.parseInt(ymd.substring(0, 4)), Integer.parseInt(ymd.substring(5, 7)) - 1,
                Integer.parseInt(ymd.substring(8, 10)));
        return c;
    }

    /** "2026-06-15" -> "15/06/2026". */
    public static String dateText(String ymd) {
        if (ymd == null || ymd.length() < 10) return "";
        return ymd.substring(8, 10) + "/" + ymd.substring(5, 7) + "/" + ymd.substring(0, 4);
    }

    public static void clear() {
        LIST.clear();
    }
}
