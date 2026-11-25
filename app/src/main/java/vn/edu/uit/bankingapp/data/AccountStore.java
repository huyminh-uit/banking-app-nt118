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
 * Thông tin tài khoản đang đăng nhập, lấy từ API rồi giữ lại để các màn dùng chung.
 * Lưu bản sao vào máy để mở lại app (khi chưa tải xong) vẫn có tên, số tài khoản để hiện.
 */
public final class AccountStore {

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

    public static void save(Dto.Home h) {
        save(h.user, h.account);
        unread = h.unreadNotifications;
        recent = h.recentTransactions == null ? new ArrayList<>() : h.recentTransactions;
        persist();
    }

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

    public static void refresh(Activity a, @Nullable Listener done) {
        Api.call(a, Api.get().home(), h -> {
            save(h);
            if (done != null) done.changed();
        }, e -> {
            if (done != null) done.changed();
        });
    }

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

    private static void persist() {
        if (prefs == null) return;
        prefs.edit()
                .putString("name", fullName).putString("phone", phone).putString("email", email)
                .putString("account", accountNo).putString("ekyc", ekycStatus).putLong("balance", balance)
                .putString("recent", GSON.toJson(recent))
                .apply();
    }

    // ---------------- Đọc ----------------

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

    public static long balance() {
        return balance;
    }

    public static String phone() {
        return phone;
    }

    /** "0901 234 567" */
    public static String phoneDisplay() {
        return Profile.formatPhone(phone);
    }

    public static String email() {
        return email;
    }

    public static String ekycStatus() {
        return ekycStatus;
    }

    public static boolean isVerified() {
        return "verified".equals(ekycStatus);
    }

    public static int unread() {
        return unread;
    }

    public static List<Transaction> recent() {
        return recent;
    }

    @Nullable
    public static Dto.Profile profile() {
        return profile;
    }
}
