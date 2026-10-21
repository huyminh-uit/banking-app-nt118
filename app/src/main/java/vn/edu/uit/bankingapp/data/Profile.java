package vn.edu.uit.bankingapp.data;

import android.content.Context;

import java.io.File;

import vn.edu.uit.bankingapp.utils.AppSettings;

/**
 * Thông tin cá nhân của chủ tài khoản (màn 40).
 * Họ tên, ngày sinh, CCCD lấy từ eKYC nên cố định; SĐT, email đổi được và lưu trong máy.
 */
public final class Profile {

    public static final String DOB = "15/04/2004";
    public static final String GENDER = "Nam";
    public static final String CCCD_MASKED = "0792••••••34";
    public static final String CCCD_ISSUED = "10/08/2021";
    public static final String ADDRESS = "TP. Thủ Đức, TP.HCM";

    private static final String KEY_PHONE = "profile_phone";
    private static final String KEY_EMAIL = "profile_email";

    private Profile() {}

    public static String phone(Context c) {
        return AppSettings.getString(c, KEY_PHONE, "0901 234 567");
    }

    public static void setPhone(Context c, String phone) {
        AppSettings.setString(c, KEY_PHONE, phone);
    }

    public static String email(Context c) {
        return AppSettings.getString(c, KEY_EMAIL, "huyminh.demo@gmail.com");
    }

    public static void setEmail(Context c, String email) {
        AppSettings.setString(c, KEY_EMAIL, email);
    }

    /** Ảnh đại diện người dùng chọn, lưu trong bộ nhớ riêng của app. */
    public static File avatarFile(Context c) {
        return new File(c.getFilesDir(), "avatar.jpg");
    }

    /** "0901234567" -> "0901 234 567" */
    public static String formatPhone(String digits) {
        if (digits.length() != 10) return digits;
        return digits.substring(0, 4) + " " + digits.substring(4, 7) + " " + digits.substring(7);
    }
}
