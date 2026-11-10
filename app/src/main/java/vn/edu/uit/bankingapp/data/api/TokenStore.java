package vn.edu.uit.bankingapp.data.api;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

/**
 * Lưu token đăng nhập trong bộ nhớ riêng của app.
 * Refresh token còn hạn thì lần sau mở app đăng nhập lại được bằng vân tay / khuôn mặt.
 */
public final class TokenStore {

    private static final String PREFS = "auth";
    private static final String KEY_ACCESS = "access";
    private static final String KEY_REFRESH = "refresh";
    private static final String KEY_PHONE = "last_phone";
    private static final String KEY_NAME = "last_name";

    private static SharedPreferences prefs;
    private static String access;   // giữ trong RAM cho nhanh

    private TokenStore() {}

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        access = prefs.getString(KEY_ACCESS, null);
    }

    @Nullable
    public static synchronized String access() {
        return access;
    }

    @Nullable
    public static synchronized String refresh() {
        return prefs.getString(KEY_REFRESH, null);
    }

    public static boolean hasSession() {
        return refresh() != null;
    }

    public static synchronized void save(String accessToken, String refreshToken) {
        access = accessToken;
        prefs.edit().putString(KEY_ACCESS, accessToken).putString(KEY_REFRESH, refreshToken).apply();
    }

    /** Người dùng gần nhất trên máy (hiện "Xin chào, ..." ở màn đăng nhập). */
    public static void remember(String phone, String fullName) {
        prefs.edit().putString(KEY_PHONE, phone).putString(KEY_NAME, fullName).apply();
    }

    @Nullable
    public static String lastPhone() {
        return prefs.getString(KEY_PHONE, null);
    }

    @Nullable
    public static String lastName() {
        return prefs.getString(KEY_NAME, null);
    }

    /** Xoá token (đăng xuất / phiên hết hạn), vẫn nhớ người dùng gần nhất. */
    public static synchronized void clear() {
        access = null;
        prefs.edit().remove(KEY_ACCESS).remove(KEY_REFRESH).apply();
    }

    /** "Đổi tài khoản": quên luôn người dùng gần nhất. */
    public static synchronized void forget() {
        access = null;
        prefs.edit().clear().apply();
    }
}
