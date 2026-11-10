package vn.edu.uit.bankingapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Thẻ ngân hàng (màn 59–70): 3 loại thẻ và trạng thái thẻ người dùng đang có.
 * Mỗi tài khoản mở xong được cấp sẵn thẻ ghi nợ nội địa Napas; trạng thái thẻ lưu trên máy.
 */
public final class Cards {

    public static final String NAPAS = "napas";
    public static final String VISA = "visa";
    public static final String PLATINUM = "platinum";

    /** Thông tin một loại thẻ. */
    public static class Type {
        public final String key;
        public final String name;        // "Ghi nợ quốc tế Visa"
        public final String fullName;    // "Thẻ ghi nợ quốc tế Visa"
        public final String screenTitle; // tiêu đề màn giới thiệu
        public final String listSub;     // dòng phụ trong danh sách "Mở thẻ mới"
        public final String label;       // DEBIT / PLATINUM
        public final String brand;       // NAPAS / VISA
        public final String bin;         // 4 số đầu
        public final String middle;      // 8 số giữa (chỉ hiện khi bấm Xem số thẻ)
        public final String last4;
        public final boolean credit;
        public final long annualFee;
        public final String[] badges;
        public final String[] benefits;
        public final String[][] fees;
        public final String[] conditions;

        Type(String key, String name, String fullName, String screenTitle, String listSub, String label,
             String brand, String bin, String middle, String last4, boolean credit, long annualFee,
             String[] badges, String[] benefits, String[][] fees, String[] conditions) {
            this.key = key;
            this.name = name;
            this.fullName = fullName;
            this.screenTitle = screenTitle;
            this.listSub = listSub;
            this.label = label;
            this.brand = brand;
            this.bin = bin;
            this.middle = middle;
            this.last4 = last4;
            this.credit = credit;
            this.annualFee = annualFee;
            this.badges = badges;
            this.benefits = benefits;
            this.fees = fees;
            this.conditions = conditions;
        }

        /** "4219 •••• •••• 5021" hoặc đủ số khi full = true. */
        public String number(boolean full) {
            return full ? bin + " " + middle.substring(0, 4) + " " + middle.substring(4) + " " + last4
                    : bin + " •••• •••• " + last4;
        }

        public String annualFeeText() {
            if (annualFee == 0) return "Miễn phí";
            return vn.edu.uit.bankingapp.utils.Format.money(annualFee) + " VND/năm";
        }
    }

    public static final Type[] ALL = {
            new Type(NAPAS, "Ghi nợ nội địa Napas", "Thẻ ghi nợ nội địa Napas", "Thẻ ghi nợ nội địa",
                    "Miễn phí phát hành · rút ATM toàn quốc", "DEBIT", "NAPAS", "9704", "18342210", "3847",
                    false, 0,
                    new String[]{"Miễn phí", "Napas"},
                    new String[]{"Rút tiền tại mọi ATM trong nước", "Thanh toán quẹt thẻ và QR tại cửa hàng",
                            "Thẻ phi vật lý dùng ngay sau khi mở", "Khoá / mở thẻ ngay trên app khi bị mất"},
                    new String[][]{{"Phí phát hành", "Miễn phí"}, {"Phí thường niên", "Miễn phí"},
                            {"Rút ATM nội mạng", "Miễn phí"}, {"Rút ATM ngoại mạng", "3.300 VND/lần"}},
                    new String[0]),
            new Type(VISA, "Ghi nợ quốc tế Visa", "Thẻ ghi nợ quốc tế Visa", "Thẻ ghi nợ quốc tế Visa",
                    "Mua sắm online, đi nước ngoài", "DEBIT", "VISA", "4219", "66308812", "5021",
                    false, 99_000,
                    new String[]{"Phát hành miễn phí", "Visa"},
                    new String[]{"Thanh toán tại hơn 200 quốc gia và vùng lãnh thổ", "Mua sắm online trong và ngoài nước",
                            "Hoàn tiền 1% khi mua online (tối đa 100.000 VND/tháng)", "Bảo mật 3D Secure bằng mã OTP"},
                    new String[][]{{"Phí phát hành", "Miễn phí"}, {"Phí thường niên", "99.000 VND/năm"},
                            {"Phí giao dịch ngoại tệ", "2,5% giá trị"}, {"Rút ATM nước ngoài", "4% (tối thiểu 50.000)"}},
                    new String[0]),
            new Type(PLATINUM, "Tín dụng Visa Platinum", "Thẻ tín dụng Visa Platinum", "Thẻ tín dụng Visa",
                    "Chi tiêu trước, trả sau đến 45 ngày", "PLATINUM", "VISA", "4532", "77810045", "7716",
                    true, 299_000,
                    new String[]{"Miễn phí năm đầu", "Duyệt nhanh"},
                    new String[]{"Miễn lãi đến 45 ngày", "Trả góp 0% tại các cửa hàng đối tác",
                            "Hoàn tiền 2% ăn uống, 0,5% chi tiêu khác", "Nhắc hạn thanh toán và phân tích chi tiêu bằng AI"},
                    new String[][]{{"Hạn mức", "Đến 100.000.000 VND"}, {"Phí thường niên", "299.000 VND (miễn năm đầu)"},
                            {"Lãi suất", "28%/năm"}, {"Rút tiền mặt", "4% (tối thiểu 100.000)"}},
                    new String[]{"Từ 18 tuổi, đã xác thực eKYC", "Thu nhập từ 5.000.000 VND/tháng",
                            "Không có nợ xấu trên hệ thống CIC"})
    };

    public static final String EXPIRY = "10/31";
    public static final long DEBIT_DAILY_LIMIT = 50_000_000L;
    public static final long MIN_CREDIT_INCOME = 5_000_000L;

    // Cài đặt từng thẻ
    public static final String SET_LOCKED = "locked";
    public static final String SET_ONLINE = "online";
    public static final String SET_ATM = "atm";
    public static final String SET_CONTACTLESS = "contactless";
    public static final String SET_LOST = "lost";

    private static final String PREFS = "cards";
    private static final String KEY_OWNED = "owned";
    private static final String KEY_CREDIT_APP = "credit_app";

    private Cards() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static Type get(String key) {
        for (Type t : ALL) if (t.key.equals(key)) return t;
        return ALL[0];
    }

    /** Các thẻ đang có, theo thứ tự mở. */
    public static List<Type> owned(Context c) {
        List<Type> list = new ArrayList<>();
        for (String k : prefs(c).getString(KEY_OWNED, NAPAS).split(",")) {
            if (!k.isEmpty()) list.add(get(k));
        }
        return list;
    }

    public static boolean isOwned(Context c, String key) {
        for (Type t : owned(c)) if (t.key.equals(key)) return true;
        return false;
    }

    /** Mở thẻ mới (thẻ ghi nợ, màn 66). */
    public static void open(Context c, String key, boolean physical) {
        if (isOwned(c, key)) return;
        String owned = prefs(c).getString(KEY_OWNED, NAPAS);
        prefs(c).edit().putString(KEY_OWNED, owned + "," + key)
                .putBoolean(key + "_physical", physical).apply();
    }

    public static boolean isPhysical(Context c, String key) {
        return prefs(c).getBoolean(key + "_physical", true);
    }

    /** Cài đặt thẻ: khoá thẻ mặc định tắt, các quyền thanh toán mặc định bật. */
    public static boolean setting(Context c, String key, String setting) {
        boolean def = !setting.equals(SET_LOCKED) && !setting.equals(SET_LOST);
        return prefs(c).getBoolean(key + "_" + setting, def);
    }

    public static void setSetting(Context c, String key, String setting, boolean value) {
        prefs(c).edit().putBoolean(key + "_" + setting, value).apply();
    }

    public static String statusText(Context c, String key) {
        if (setting(c, key, SET_LOST)) return "Đã báo mất";
        if (setting(c, key, SET_LOCKED)) return "Đang khoá";
        return "Đang hoạt động";
    }

    public static String cardPin(Context c, String key) {
        return prefs(c).getString(key + "_pin", "");
    }

    public static void setCardPin(Context c, String key, String pin) {
        prefs(c).edit().putString(key + "_pin", pin).apply();
    }

    // ---------------- Hồ sơ thẻ tín dụng (màn 69) ----------------

    /** Lưu hồ sơ: "mã|hạn mức|thời gian gửi". */
    public static void submitCredit(Context c, String code, long limit, String sentAt) {
        prefs(c).edit().putString(KEY_CREDIT_APP, code + "|" + limit + "|" + sentAt).apply();
    }

    /** null nếu chưa gửi hồ sơ, ngược lại {mã, hạn mức, thời gian}. */
    public static String[] creditApplication(Context c) {
        String s = prefs(c).getString(KEY_CREDIT_APP, "");
        if (s.isEmpty()) return null;
        String[] p = s.split("\\|");
        return p.length == 3 ? p : null;
    }
}
