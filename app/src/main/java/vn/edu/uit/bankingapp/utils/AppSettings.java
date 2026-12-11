package vn.edu.uit.bankingapp.utils;

import android.content.Context;
import android.content.SharedPreferences;

/** Lưu các tuỳ chọn hiển thị / bảo mật của người dùng trên máy này (vân tay, ẩn số dư, chế độ tối...). */
public final class AppSettings {

    public static final String KEY_FINGERPRINT = "fingerprint";
    public static final String KEY_FACE_ID = "face_id";
    public static final String KEY_FACE_VERIFY = "face_verify";
    public static final String KEY_NOTIFY = "notify_balance";
    public static final String KEY_HIDE_BALANCE = "hide_balance";
    public static final String KEY_ONBOARDED = "onboarded";

    private static final String PREFS = "app_settings";

    private AppSettings() {}

    /**
     * File cài đặt riêng của app trên máy. Tách khỏi file token và file tài khoản nên đăng xuất không làm mất cài
     * đặt.
     */
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Đọc 1 cài đặt bật / tắt. def là giá trị khi người dùng chưa từng đổi. */
    public static boolean get(Context c, String key, boolean def) {
        return prefs(c).getBoolean(key, def);
    }

    /** Lưu 1 cài đặt bật / tắt. */
    public static void set(Context c, String key, boolean value) {
        prefs(c).edit().putBoolean(key, value).apply();
    }

    /** Có ẩn số dư khi mở Trang chủ không (mặc định là hiện). */
    public static boolean isHideBalance(Context c) {
        return get(c, KEY_HIDE_BALANCE, false);
    }

    /** Đọc 1 giá trị chữ (ví dụ giờ gửi hồ sơ eKYC). */
    public static String getString(Context c, String key, String def) {
        return prefs(c).getString(key, def);
    }

    /** Lưu 1 giá trị chữ. */
    public static void setString(Context c, String key, String value) {
        prefs(c).edit().putString(key, value).apply();
    }
}
