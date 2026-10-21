package vn.edu.uit.bankingapp.utils;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Lưu các tuỳ chọn của người dùng vào bộ nhớ máy. */
public final class AppSettings {

    public static final String KEY_FINGERPRINT = "fingerprint";
    public static final String KEY_FACE_ID = "face_id";
    public static final String KEY_FACE_VERIFY = "face_verify";
    public static final String KEY_NOTIFY = "notify_balance";
    public static final String KEY_HIDE_BALANCE = "hide_balance";
    public static final String KEY_DARK = "dark_mode";
    public static final String KEY_ONBOARDED = "onboarded";

    private static final String KEY_PIN = "pin";
    private static final String KEY_EKYC = "ekyc_status";
    private static final String KEY_PASSWORD = "password_hash";
    private static final String KEY_PASSWORD_HISTORY = "password_history"; // 3 mã băm gần nhất, ngăn bởi ","

    private static final String DEFAULT_PIN = "123456"; // màn 09 Tạo mã PIN sẽ đổi giá trị này

    private static final String PREFS = "app_settings";

    private AppSettings() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean get(Context c, String key, boolean def) {
        return prefs(c).getBoolean(key, def);
    }

    public static void set(Context c, String key, boolean value) {
        prefs(c).edit().putBoolean(key, value).apply();
    }

    public static boolean isHideBalance(Context c) {
        return get(c, KEY_HIDE_BALANCE, false);
    }

    public static String getPin(Context c) {
        return prefs(c).getString(KEY_PIN, DEFAULT_PIN);
    }

    public static void setPin(Context c, String pin) {
        prefs(c).edit().putString(KEY_PIN, pin).apply();
    }

    /** Trạng thái eKYC: "" (chưa làm), "pending" (chờ duyệt), "done". */
    public static String getEkycStatus(Context c) {
        return prefs(c).getString(KEY_EKYC, "");
    }

    public static void setEkycStatus(Context c, String status) {
        prefs(c).edit().putString(KEY_EKYC, status).apply();
    }

    public static String getString(Context c, String key, String def) {
        return prefs(c).getString(key, def);
    }

    public static void setString(Context c, String key, String value) {
        prefs(c).edit().putString(key, value).apply();
    }

    // ---------------- Mật khẩu (chỉ lưu mã băm SHA-256, không lưu mật khẩu gốc) ----------------

    /** Chưa từng đổi mật khẩu trên máy này thì chưa có gì để so (bản demo chưa có backend). */
    public static boolean hasPassword(Context c) {
        return prefs(c).contains(KEY_PASSWORD);
    }

    public static boolean checkPassword(Context c, String password) {
        return !hasPassword(c) || hash(password).equals(prefs(c).getString(KEY_PASSWORD, ""));
    }

    /** Mật khẩu trùng mật khẩu hiện tại hoặc 2 mật khẩu trước đó. */
    public static boolean isRecentPassword(Context c, String password) {
        String h = hash(password);
        for (String old : prefs(c).getString(KEY_PASSWORD_HISTORY, "").split(",")) {
            if (old.equals(h)) return true;
        }
        return false;
    }

    public static void setPassword(Context c, String password) {
        String h = hash(password);
        StringBuilder history = new StringBuilder(h);
        String[] old = prefs(c).getString(KEY_PASSWORD_HISTORY, "").split(",");
        for (int i = 0; i < old.length && i < 2; i++) {
            if (!old[i].isEmpty()) history.append(',').append(old[i]);
        }
        prefs(c).edit().putString(KEY_PASSWORD, h).putString(KEY_PASSWORD_HISTORY, history.toString()).apply();
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return s;
        }
    }
}
