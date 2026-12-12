package vn.edu.uit.bankingapp.data;

import android.app.Activity;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.LoanRequest;

/**
 * Khoản vay (màn 71–82). Gồm 3 phần:
 * - Danh mục sản phẩm vay (lãi suất, kỳ hạn, hạn mức) lấy từ server.
 * - Công thức tính lịch trả nợ để người dùng xem trước lúc kéo thanh số tiền / chọn kỳ hạn.
 * - Hồ sơ và khoản vay thật lấy từ server (API /loans).
 * Lịch trả nợ tính ở đây CHỈ để xem trước. Lịch chính thức do server tính lúc giải ngân
 * (backend/src/services/loanCalc.js, cùng công thức) và trả về trong Dto.Loan.
 */
public final class Loans {

    public static final int CONSUMER = 0;
    public static final int BUSINESS = 1;

    /** Sản phẩm vay. */
    public static class Product {
        public final String key;        // mã sản phẩm trên server: consumer, business, sp3...
        public final int type;          // loại hồ sơ: CONSUMER (khai thu nhập) hoặc BUSINESS (hộ kinh doanh)
        public final String name;       // tên ngắn hiện trên thanh tiêu đề
        public final String longName;   // "Vay tiêu dùng tín chấp"
        public final double rate;       // %/năm
        public final int[] terms;       // tháng
        public final long min, max, defaultAmount;
        public final int defaultTerm;   // vị trí trong terms

        Product(String key, int type, String name, String longName, double rate, int[] terms,
                long min, long max, long defaultAmount, int defaultTerm) {
            this.key = key;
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

    /**
     * Danh mục sản phẩm vay. 2 dòng dưới chỉ là bản dự phòng để màn hình không trống khi chưa có mạng; bản chính thức
     * do loadProducts() lấy từ server (ngân hàng thêm / sửa / ngừng sản phẩm trên web nội bộ, app không cần cập nhật).
     */
    private static List<Product> products = new ArrayList<>(Arrays.asList(
            new Product("consumer", CONSUMER, "Vay tiêu dùng", "Vay tiêu dùng tín chấp", 12, new int[]{6, 12, 24, 36},
                    10_000_000L, 300_000_000L, 50_000_000L, 1),
            new Product("business", BUSINESS, "Vay kinh doanh", "Vay vốn kinh doanh", 10.5, new int[]{12, 24, 36, 60},
                    10_000_000L, 1_000_000_000L, 200_000_000L, 1)));

    /** Danh mục đang có (bản mới nhất đã tải, hoặc bản dự phòng). */
    public static List<Product> products() {
        return products;
    }

    /**
     * Tải danh mục sản phẩm vay từ server rồi gọi done. Lỗi mạng thì giữ danh mục đang có và vẫn gọi done.
     * Số tiền gợi ý sẵn ở ô nhập = khoảng 1/5 hạn mức, làm tròn triệu; kỳ hạn gợi ý là kỳ thứ 2 nếu có.
     */
    public static void loadProducts(Activity a, Runnable done) {
        Api.call(a, Api.get().loanProducts(), r -> {
            List<Product> list = new ArrayList<>();
            if (r != null && r.products != null) {
                for (Dto.LoanProduct p : r.products) {
                    if (p.terms == null || p.terms.length == 0) continue;
                    boolean biz = "business".equals(p.kind);
                    long suggest = Math.max(p.min, Math.min(p.max, Math.round(p.max / 5.0 / 1_000_000) * 1_000_000L));
                    list.add(new Product(p.key, biz ? BUSINESS : CONSUMER, p.name, p.name, p.rate, p.terms,
                            p.min, p.max, suggest, p.terms.length > 1 ? 1 : 0));
                }
            }
            if (!list.isEmpty()) products = list;
            done.run();
        }, e -> done.run());
    }

    /** Vay kinh doanh không tài sản đảm bảo tối đa 300 triệu. */
    public static final long UNSECURED_MAX = 300_000_000L;
    /** Thế chấp sổ tiết kiệm được giảm lãi 1,5%/năm. */
    public static final double SAVINGS_DISCOUNT = 1.5;
    /** Ngày trả nợ hằng tháng. */
    public static final int PAY_DAY = 15;

    /** Sản phẩm đầu tiên thuộc loại hồ sơ này (CONSUMER / BUSINESS); dùng cho các lối tắt "Tiêu dùng", "Kinh doanh". */
    public static Product product(int type) {
        for (Product p : products) if (p.type == type) return p;
        return products.get(0);
    }

    /** Lấy sản phẩm theo mã; không còn trong danh mục (vừa bị ngừng) thì trả sản phẩm đầu tiên cùng loại. */
    public static Product product(String key, int type) {
        if (key != null) for (Product p : products) if (p.key.equals(key)) return p;
        return product(type);
    }

    /** Viết lãi suất kiểu Việt Nam: 12 → "12%/năm", 10.5 → "10,5%/năm" (dấu phẩy thập phân). */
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
     * Lập lịch trả nợ từng kỳ. r là lãi suất 1 tháng (lãi năm / 12). Có 2 cách trả:
     * - Dư nợ giảm dần (equal = false): gốc chia đều mỗi kỳ = số tiền vay / số tháng. Lãi kỳ nào tính trên dư nợ
     * còn lại của kỳ đó, nên những kỳ đầu trả nhiều, càng về sau càng ít.
     * - Trả đều (equal = true): mỗi kỳ trả đúng 1 số tiền pmt (xem payment()). Trong pmt, phần lãi = dư nợ × r,
     * phần còn lại là gốc. Kỳ đầu chủ yếu là lãi, càng về sau phần gốc càng lớn.
     * Giữ balance và principal ở dạng số thực, chỉ làm tròn khi ghi vào từng dòng. Làm tròn sớm thì sai số cộng
     * dồn qua mấy chục kỳ.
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

    /**
     * Số tiền trả mỗi kỳ khi trả đều, theo công thức niên kim: pmt = P × r / (1 − (1 + r)^(−n)), với P là tiền
     * vay, r là lãi 1 tháng, n là số tháng.
     * Ví dụ vay 50 triệu, 12 tháng, 12%/năm (r = 1%): mỗi tháng trả khoảng 4.442.000đ.
     */
    public static double payment(long amount, int months, double ratePerYear) {
        double r = ratePerYear / 100 / 12;
        return amount * r / (1 - Math.pow(1 + r, -months));
    }

    /** Tổng lãi phải trả của cả khoản vay. */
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

    /** Bản sao danh sách hồ sơ + khoản vay, mới nhất trước. */
    public static List<Dto.Loan> list() {
        return new ArrayList<>(LIST);
    }

    /** Khoản vay kinh doanh hay tiêu dùng. */
    public static boolean isBusiness(Dto.Loan l) {
        return "business".equals(l.product);
    }

    /**
     * Gửi hồ sơ vay. LoanRequest là dữ liệu app gom dần qua các màn (số tiền → thu nhập / thông tin kinh doanh →
     * xác nhận), ở đây đổi sang đúng tên trường server cần.
     * verifyToken lấy từ màn OTP ký hợp đồng. documentIds là giấy tờ chứng minh thu nhập đã tải lên, server bắt
     * buộc phải có.
     * Vay kinh doanh thì thu nhập để xét duyệt chính là doanh thu tháng.
     */
    public static void submit(Activity a, LoanRequest req, String verifyToken, Api.Ok<Dto.Loan> ok, Api.Fail fail) {
        Dto.LoanReq b = new Dto.LoanReq();
        b.product = req.productKey != null ? req.productKey : (req.type == BUSINESS ? "business" : "consumer");
        b.amount = req.amount;
        b.months = req.months;
        b.method = req.equalPayment ? "equal" : "declining";
        b.purpose = req.purpose;
        b.verifyToken = verifyToken;
        b.documentIds = req.documentIds;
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

    /** Tải chi tiết 1 khoản vay theo mã hồ sơ (có cả lịch trả nợ chính thức). */
    public static void load(Activity a, String code, Api.Ok<Dto.Loan> ok) {
        Api.call(a, Api.get().loan(code), ok, e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    /**
     * Trả kỳ tiếp theo (settle = false) hoặc tất toán toàn bộ trước hạn (settle = true). Tiền trừ từ tài khoản
     * thanh toán nên xong thì tải lại số dư.
     */
    public static void pay(Activity a, String code, boolean settle, String pinToken, Api.Ok<Dto.Loan> ok) {
        Dto.PinTokenReq body = new Dto.PinTokenReq(pinToken);
        Api.call(a, settle ? Api.get().settleLoan(code, body) : Api.get().payLoan(code, body), l -> {
            AccountStore.refresh(a, null);
            ok.run(l);
        }, e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    /** Bật / tắt tự động trích nợ: tới hạn kỳ nào server tự trừ tiền kỳ đó, tài khoản không đủ số dư thì gửi thông báo nhắc. */
    public static void setAutoDebit(Activity a, String code, boolean on, Api.Ok<Dto.Loan> ok, Api.Fail fail) {
        Api.call(a, Api.get().setAutoDebit(code, new Dto.AutoDebitReq(on)), ok, fail);
    }

    /** Huỷ hồ sơ đang chờ thẩm định. */
    public static void cancel(Activity a, String code, Api.Ok<Dto.Loan> ok) {
        Api.call(a, Api.get().cancelLoan(code, new Dto.Ok()), ok,
                e -> Toast.makeText(a, e.message, Toast.LENGTH_LONG).show());
    }

    /** Đổi trạng thái của server sang chữ hiện cho người dùng. */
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

    /** Xoá dữ liệu khi đăng xuất. */
    public static void clear() {
        LIST.clear();
    }
}
