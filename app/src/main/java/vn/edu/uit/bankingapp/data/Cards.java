package vn.edu.uit.bankingapp.data;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiService;
import vn.edu.uit.bankingapp.data.api.Dto;

/**
 * Thẻ ngân hàng (màn 59–70). File này có 2 phần:
 * - Phần cố định: mô tả 3 loại thẻ (tên, phí, quyền lợi, điều kiện) để hiện ở các màn giới thiệu, nằm trong mảng
 * ALL.
 * - Phần lấy từ server (API /cards): người dùng đang có thẻ nào, số thẻ, trạng thái khoá / báo mất, các công tắc
 * online / ATM / không chạm, hồ sơ thẻ tín dụng. Giữ trong OWNED để các màn dùng chung.
 * Mỗi người chỉ có tối đa 1 thẻ mỗi loại nên các hàm đều tra theo key loại thẻ (napas / visa / platinum) chứ không
 * theo id thẻ.
 * Nhiều hàm còn tham số Context nhưng hiện không dùng tới, giữ lại để không phải sửa các chỗ gọi.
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

        /** Chỉ dùng để khai báo 3 thẻ trong mảng ALL bên dưới. */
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

            /** Số thẻ thật của người dùng (lấy từ server). Chưa có thẻ thì chỉ hiện đầu số. Đủ số chỉ có sau khi nhập PIN. */
        public String number(boolean full) {
            Dto.Card c = card(key);
            if (c == null) return bin + " •••• •••• ••••";
            String revealed = REVEALED.get(key);
            return full && revealed != null ? revealed : c.numberMasked;
        }

        /** 4 số cuối của thẻ thật, chưa có thẻ thì hiện chấm. */
        public String last4() {
            Dto.Card c = card(key);
            return c == null ? "••••" : c.last4;
        }

        /** "Miễn phí" hoặc "99.000 VND/năm". */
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
                            "Khoá / mở thẻ, bật tắt thanh toán online ngay trong app", "Bảo mật 3D Secure bằng mã OTP"},
                    new String[][]{{"Phí phát hành", "Miễn phí"}, {"Phí thường niên", "99.000 VND/năm"},
                            {"Phí giao dịch ngoại tệ", "2,5% giá trị"}, {"Rút ATM nước ngoài", "4% (tối thiểu 50.000)"}},
                    new String[0]),
            new Type(PLATINUM, "Tín dụng Visa Platinum", "Thẻ tín dụng Visa Platinum", "Thẻ tín dụng Visa",
                    "Chi tiêu trước, trả sau đến 45 ngày", "PLATINUM", "VISA", "4532", "77810045", "7716",
                    true, 299_000,
                    new String[]{"Miễn phí năm đầu", "Duyệt nhanh"},
                    new String[]{"Miễn lãi đến 45 ngày khi trả đủ dư nợ sao kê", "Thanh toán hoá đơn, nạp điện thoại bằng thẻ ngay trong app",
                            "Sao kê ngày 25, nhắc hạn thanh toán trước 3 ngày", "Trả nợ thẻ bất cứ lúc nào từ tài khoản thanh toán"},
                    new String[][]{{"Hạn mức", "Đến 100.000.000 VND"}, {"Phí thường niên", "299.000 VND (miễn năm đầu)"},
                            {"Lãi suất", "28%/năm"}, {"Rút tiền mặt", "4% (tối thiểu 100.000)"}},
                    new String[]{"Từ 18 tuổi, đã xác thực eKYC", "Thu nhập từ 5.000.000 VND/tháng",
                            "Không có nợ xấu trên hệ thống CIC"})
    };

    /** Hạn thẻ hiện trên thẻ mẫu ở màn giới thiệu. Thẻ thật dùng expiry(key). */
    public static final String EXPIRY = "10/31";
    public static final long DEBIT_DAILY_LIMIT = 50_000_000L;
    public static final long MIN_CREDIT_INCOME = 5_000_000L;

    // Cài đặt từng thẻ
    public static final String SET_LOCKED = "locked";
    public static final String SET_ONLINE = "online";
    public static final String SET_ATM = "atm";
    public static final String SET_CONTACTLESS = "contactless";
    public static final String SET_LOST = "lost";

    /** Kết quả thao tác gọi server: ok = thành công (lỗi thì đã hiện Toast). */
    public interface Result {
        void done(boolean ok);
    }

    // Thẻ của người dùng lấy từ GET /cards, giữ lại để các màn dùng chung
    private static final Map<String, Dto.Card> OWNED = new LinkedHashMap<>();
    private static final Map<String, String> REVEALED = new HashMap<>();   // số thẻ đầy đủ (chỉ giữ trong bộ nhớ)
    private static Dto.CreditApplication creditApp;

    private Cards() {}

    /** Tìm loại thẻ theo key. Key lạ thì trả thẻ Napas để màn hình không bị null. */
    public static Type get(String key) {
        for (Type t : ALL) if (t.key.equals(key)) return t;
        return ALL[0];
    }

    /** Thẻ thật của người dùng thuộc loại này, null nếu chưa mở. */
    public static Dto.Card card(String key) {
        return OWNED.get(key);
    }

    /** Cập nhật 1 thẻ vào bộ nhớ sau mỗi lần server trả thẻ về. Thẻ đã đóng thì bỏ khỏi danh sách. */
    private static void put(Dto.Card c) {
        if (c == null) return;
        if ("closed".equals(c.status)) OWNED.remove(c.product);
        else OWNED.put(c.product, c);
    }

    /** Tải lại danh sách thẻ từ server rồi gọi done. */
    public static void refresh(Activity a, Runnable done) {
        Api.call(a, Api.get().cards(), r -> {
            OWNED.clear();
            if (r.cards != null) for (Dto.Card c : r.cards) put(c);
            creditApp = r.creditApplication;
            done.run();
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_SHORT).show();
            done.run();
        });
    }

    /** Các thẻ đang có, theo thứ tự mở. */
    public static List<Type> owned(Context c) {
        List<Type> list = new ArrayList<>();
        for (String k : OWNED.keySet()) list.add(get(k));
        return list;
    }

    /** Đã có thẻ loại này chưa. */
    public static boolean isOwned(Context c, String key) {
        return OWNED.containsKey(key);
    }

    /** Có thẻ nhựa không, hay chỉ là thẻ phi vật lý. Thẻ phi vật lý thì ẩn mục rút ATM / không chạm. */
    public static boolean isPhysical(Context c, String key) {
        Dto.Card k = card(key);
        return k == null || k.physical;
    }

    /** Hạn thẻ dạng MM/YY. */
    public static String expiry(String key) {
        Dto.Card k = card(key);
        return k == null ? "—" : k.expiry;
    }

    /** Trạng thái / cài đặt hiện tại của thẻ. */
    public static boolean setting(Context c, String key, String setting) {
        Dto.Card k = card(key);
        if (k == null) return false;
        switch (setting) {
            case SET_LOCKED: return "locked".equals(k.status);
            case SET_LOST: return "lost".equals(k.status);
            case SET_ONLINE: return k.online;
            case SET_ATM: return k.atm;
            case SET_CONTACTLESS: return k.contactless;
            default: return false;
        }
    }

    /**
     * Thẻ bị nhân viên ngân hàng khoá từ web nội bộ. Trường hợp này người dùng không tự mở khoá trong app được.
     */
    public static boolean lockedByBank(String key) {
        Dto.Card k = card(key);
        return k != null && "bank".equals(k.lockedBy);
    }

    /** Dòng trạng thái hiện dưới thẻ. Thứ tự ưu tiên: báo mất > ngân hàng khoá > tự khoá > đang hoạt động. */
    public static String statusText(Context c, String key) {
        if (setting(c, key, SET_LOST)) return "Đã báo mất";
        if (lockedByBank(key)) return "Ngân hàng tạm khoá";
        if (setting(c, key, SET_LOCKED)) return "Đang khoá";
        return "Đang hoạt động";
    }

    /**
     * Dùng chung cho các API trả về thẻ sau khi thay đổi: lưu thẻ mới vào bộ nhớ rồi báo ok, lỗi thì Toast và báo
     * false để màn hình gạt công tắc về vị trí cũ.
     */
    private static void handle(Activity a, Call<Dto.CardRes> call, Result r) {
        Api.call(a, call, res -> {
            put(res.card);
            r.done(true);
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
            r.done(false);
        });
    }

    /**
     * Đổi trạng thái / cài đặt thẻ trên server. Mỗi loại đi 1 API riêng:
     * - Khoá thẻ: không cần PIN, để lúc mất thẻ khoá được ngay.
     * - Mở khoá, báo mất: phải có pinToken (người dùng vừa nhập đúng PIN ở PinSheet).
     * - Bật tắt online / ATM / không chạm: gửi đúng 1 trường thay đổi, các trường khác để null thì server giữ
     * nguyên.
     */
    public static void update(Activity a, String key, String setting, boolean on, String pinToken, Result r) {
        Dto.Card k = card(key);
        if (k == null) {
            r.done(false);
            return;
        }
        ApiService api = Api.get();
        switch (setting) {
            case SET_LOCKED:
                handle(a, on ? api.lockCard(k.id, new Dto.Ok()) : api.unlockCard(k.id, new Dto.PinTokenReq(pinToken)), r);
                break;
            case SET_LOST:
                handle(a, api.reportLost(k.id, new Dto.PinTokenReq(pinToken)), r);
                break;
            default:
                Dto.CardSettingsReq body = new Dto.CardSettingsReq();
                if (setting.equals(SET_ONLINE)) body.online = on;
                if (setting.equals(SET_ATM)) body.atm = on;
                if (setting.equals(SET_CONTACTLESS)) body.contactless = on;
                handle(a, api.updateCard(k.id, body), r);
        }
    }

    /** Mở thẻ ghi nợ mới (màn 66). */
    public static void open(Activity a, String key, boolean physical, String pinToken, Result r) {
        handle(a, Api.get().openCard(new Dto.OpenCardReq(key, physical, pinToken)), r);
    }

    /**
     * Cấp lại thẻ (số thẻ mới) cho thẻ đã báo mất. Gỡ thẻ cũ khỏi bộ nhớ trước, server trả thẻ mới thì handle()
     * nạp vào; nếu lỗi thì gắn lại thẻ cũ để màn hình không bị trống.
     */
    public static void reissue(Activity a, String key, String pinToken, Result r) {
        Dto.Card k = card(key);
        if (k == null) return;
        OWNED.remove(key);
        REVEALED.remove(key);
        handle(a, Api.get().reissueCard(k.id, new Dto.PinTokenReq(pinToken)), ok -> {
            if (!ok) OWNED.put(key, k);
            r.done(ok);
        });
    }

    /** Lấy đủ số thẻ (cần pinToken), giữ trong bộ nhớ để hiện lên mặt thẻ. */
    public static void reveal(Activity a, String key, String pinToken, Result r) {
        Dto.Card k = card(key);
        if (k == null) return;
        Api.call(a, Api.get().revealCard(k.id, new Dto.PinTokenReq(pinToken)), n -> {
            REVEALED.put(key, n.number);
            r.done(true);
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
            r.done(false);
        });
    }

    /** Quên số thẻ đầy đủ (rời màn chi tiết thẻ, hoặc hết 30 giây hiện số). */
    public static void hideNumber(String key) {
        REVEALED.remove(key);
    }

    /**
     * Đặt / đổi PIN của thẻ (dùng khi rút ATM / quẹt thẻ, khác với PIN giao dịch của app; app cho đặt 4 số, server nhận 4 đến 6 số). Cần pinToken của PIN giao dịch
     * để xác nhận chính chủ.
     */
    public static void setCardPin(Activity a, String key, String pin, String pinToken, Result r) {
        Dto.Card k = card(key);
        if (k == null) return;
        Api.call(a, Api.get().setCardPin(k.id, new Dto.CardPinReq(pin, pinToken)), ok -> {
            k.hasPin = true;
            r.done(true);
        }, e -> {
            Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
            r.done(false);
        });
    }

    // ---------------- Hồ sơ thẻ tín dụng (màn 69) ----------------

    /**
     * Gửi hồ sơ mở thẻ tín dụng: thu nhập, hạn mức đề nghị, nghề nghiệp, nguồn thu nhập và id các giấy tờ đã tải
     * lên trước đó bằng DocUpload. Hồ sơ vào trạng thái chờ duyệt, nhân viên duyệt trên web nội bộ thì thẻ mới
     * được tạo.
     */
    public static void submitCredit(Activity a, long income, long limit, String job, String incomeSource, java.util.List<Long> documentIds,
                                    Api.Ok<Dto.CreditApplication> ok, Api.Fail fail) {
        Dto.CreditReq body = new Dto.CreditReq();
        body.income = income;
        body.requestedLimit = limit;
        body.job = job;
        body.incomeSource = incomeSource;
        body.documentIds = documentIds;
        Api.call(a, Api.get().applyCredit(body), r -> {
            creditApp = r.application;
            ok.run(r.application);
        }, fail);
    }

    /** null nếu không có hồ sơ đang chờ duyệt, ngược lại {mã, hạn mức đề nghị, thời gian gửi}. */
    public static String[] creditApplication(Context c) {
        if (creditApp == null || !"pending".equals(creditApp.status)) return null;
        return new String[]{creditApp.code, String.valueOf(creditApp.requestedLimit), creditApp.createdAt};
    }

    /** Hồ sơ gần nhất (kể cả đã duyệt / từ chối) để hiện lý do. */
    public static Dto.CreditApplication lastCreditApplication() {
        return creditApp;
    }

    /** Xoá dữ liệu khi đăng xuất. */
    public static void clear() {
        OWNED.clear();
        REVEALED.clear();
        creditApp = null;
    }
}
