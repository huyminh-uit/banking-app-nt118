package vn.edu.uit.bankingapp.data;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;

/**
 * Thông tin của tài khoản đang đăng nhập (tên, SĐT, số tài khoản, số dư, trạng thái eKYC, giao dịch gần đây) để
 * các màn dùng chung, khỏi phải gọi API lại ở mỗi màn.
 * Nguồn dữ liệu luôn là server: app chỉ giữ bản sao. Số dư ở đây được cập nhật bằng con số server trả về sau mỗi
 * giao dịch (setBalance) hoặc khi tải lại /home (refresh); app không bao giờ tự cộng trừ số dư.
 * Bản sao được lưu xuống máy để lần sau mở app có ngay tên và số tài khoản hiện lên trong lúc chờ mạng.
 */
public final class AccountStore {

    /** Gọi lại khi tải xong (dù thành công hay lỗi mạng), để màn hình vẽ lại. */
    public interface Listener {
        void changed();
    }

    private static final String PREFS = "account_cache";
    private static SharedPreferences prefs;
    private static final Gson GSON = new Gson();

    private static String fullName = "", phone = "", email = "", accountNo = "", ekycStatus = "none";
    private static long balance;
    private static int unread;
    private static List<Transaction> recent = new ArrayList<>();
    private static Dto.Profile profile;

    private AccountStore() {}

    /** BankingApp gọi lúc khởi động: đọc bản sao đã lưu trên máy lên bộ nhớ. */
    public static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        fullName = prefs.getString("name", "");
        phone = prefs.getString("phone", "");
        email = prefs.getString("email", "");
        accountNo = prefs.getString("account", "");
        ekycStatus = prefs.getString("ekyc", "none");
        balance = prefs.getLong("balance", 0);
        try {
            List<Transaction> saved = GSON.fromJson(prefs.getString("recent", "[]"),
                    new TypeToken<List<Transaction>>() {}.getType());
            if (saved != null) recent = saved;
        } catch (Exception ignored) {
            recent = new ArrayList<>();
        }
    }

    // ---------------- Cập nhật từ API ----------------

    /** Cập nhật sau khi đăng nhập / đăng ký (server trả kèm user và account). */
    public static void save(Dto.User u, Dto.AccountInfo a) {
        if (u != null) {
            fullName = u.fullName;
            phone = u.phone;
            email = u.email;
            ekycStatus = u.ekycStatus;
        }
        if (a != null) {
            accountNo = a.accountNo;
            balance = a.balance;
        }
        persist();
    }

    /**
     * Cập nhật từ GET /home: ngoài thông tin tài khoản còn có số thông báo chưa đọc và mấy giao dịch gần nhất cho
     * Trang chủ.
     */
    public static void save(Dto.Home h) {
        save(h.user, h.account);
        unread = h.unreadNotifications;
        recent = h.recentTransactions == null ? new ArrayList<>() : h.recentTransactions;
        persist();
    }

    /**
     * Cập nhật từ GET /me (màn Thông tin cá nhân). Giữ lại cả profile vì có thêm ngày sinh, CCCD, địa chỉ.
     */
    public static void save(Dto.Profile p) {
        profile = p;
        fullName = p.fullName;
        phone = p.phone;
        email = p.email;
        ekycStatus = p.ekycStatus;
        if (p.account != null) {
            accountNo = p.account.accountNo;
            balance = p.account.balance;
        }
        persist();
    }

    /**
     * Trạng thái eKYC vừa đổi (gửi hồ sơ xong, hoặc màn trạng thái vừa hỏi lại server): none / pending / verified
     * / rejected.
     */
    public static void setEkycStatus(String value) {
        if (value == null) return;
        ekycStatus = value;
        persist();
    }

    /** Sau mỗi giao dịch backend trả về số dư mới. */
    public static void setBalance(long value) {
        balance = value;
        persist();
    }

    /** Số thông báo chưa đọc (chấm đỏ ở chuông). Không lưu xuống máy. */
    public static void setUnread(int n) {
        unread = n;
    }

    /** Tải lại /home rồi gọi done (dùng cho Trang chủ và các màn cần số dư mới nhất). */
    public static void refresh(Fragment f, @Nullable Listener done) {
        Api.call(f, Api.get().home(), h -> {
            save(h);
            if (done != null) done.changed();
        }, e -> {
            if (done != null) done.changed();
        });
    }

    /** Tải lại không gắn với màn hình nào (tác vụ nền). */
    public static void refresh(@Nullable Listener done) {
        Api.call(Api.get().home(), h -> {
            save(h);
            if (done != null) done.changed();
        }, e -> { });
    }

    /** Như bản dành cho Fragment, dùng trong Activity. */
    public static void refresh(Activity a, @Nullable Listener done) {
        Api.call(a, Api.get().home(), h -> {
            save(h);
            if (done != null) done.changed();
        }, e -> {
            if (done != null) done.changed();
        });
    }

    /**
     * Đăng xuất / hết phiên: xoá sạch dữ liệu của tài khoản cũ cả trong bộ nhớ lẫn trên máy, kể cả thẻ, ví, khoản
     * vay đang giữ tạm, để người đăng nhập sau không thấy dữ liệu của người trước.
     */
    public static void clear() {
        fullName = phone = email = accountNo = "";
        ekycStatus = "none";
        balance = 0;
        unread = 0;
        recent = new ArrayList<>();
        profile = null;
        // Dữ liệu tải từ server của tài khoản cũ
        Cards.clear();
        Wallets.clear();
        Loans.clear();
        if (prefs != null) prefs.edit().clear().apply();
    }

    /** Ghi bản sao xuống SharedPreferences (apply = ghi nền, không chặn giao diện). */
    private static void persist() {
        if (prefs == null) return;
        prefs.edit()
                .putString("name", fullName).putString("phone", phone).putString("email", email)
                .putString("account", accountNo).putString("ekyc", ekycStatus).putLong("balance", balance)
                .putString("recent", GSON.toJson(recent))
                .apply();
    }

    // ---------------- Đọc ----------------

    /** Họ tên viết hoa như server lưu: "VƯƠNG HUY MINH". */
    public static String ownerName() {
        return fullName;
    }

    /** Số tài khoản liền: "1029384756" */
    public static String accountNo() {
        return accountNo;
    }

    /** Số tài khoản tách nhóm: "1029 3847 56" */
    public static String accountDisplay() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < accountNo.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            sb.append(accountNo.charAt(i));
        }
        return sb.toString();
    }

    /** Số dư gần nhất server báo về (đơn vị VND). */
    public static long balance() {
        return balance;
    }

    /** SĐT liền: "0901234567". */
    public static String phone() {
        return phone;
    }

    /** "0901 234 567" */
    public static String phoneDisplay() {
        return Profile.formatPhone(phone);
    }

    /** Email nhận OTP. */
    public static String email() {
        return email;
    }

    /** none | pending | verified | rejected. */
    public static String ekycStatus() {
        return ekycStatus;
    }

    /** Đã xác thực CCCD chưa (cần cho vay, thẻ quốc tế, hạn mức cao). */
    public static boolean isVerified() {
        return "verified".equals(ekycStatus);
    }

    /** Số thông báo chưa đọc. */
    public static int unread() {
        return unread;
    }

    /** Các giao dịch gần nhất lấy từ /home. */
    public static List<Transaction> recent() {
        return recent;
    }

    /** Hồ sơ đầy đủ, null nếu chưa mở màn Thông tin cá nhân lần nào trong phiên này. */
    @Nullable
    public static Dto.Profile profile() {
        return profile;
    }
}
