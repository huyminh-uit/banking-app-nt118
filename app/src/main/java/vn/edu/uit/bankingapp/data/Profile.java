package vn.edu.uit.bankingapp.data;

import android.content.Context;

import java.io.File;

import vn.edu.uit.bankingapp.data.api.Dto;

/** Tiện ích cho thông tin cá nhân của chủ tài khoản (dữ liệu gốc lấy từ API /me). */
public final class Profile {

    private Profile() {}

    /** Số điện thoại đăng ký, dạng "0901 234 567". */
    public static String phone(Context c) {
        return AccountStore.phoneDisplay();
    }

    /** Địa chỉ trên CCCD (rỗng nếu chưa eKYC hoặc chưa tải hồ sơ). */
    public static String address() {
        Dto.Profile p = AccountStore.profile();
        return p == null || p.address == null ? "" : p.address;
    }

    /** Ảnh đại diện người dùng chọn, lưu trong bộ nhớ riêng của app. */
    public static File avatarFile(Context c) {
        return new File(c.getFilesDir(), "avatar_" + AccountStore.accountNo() + ".jpg");
    }

    /** "0901234567" -> "0901 234 567" */
    public static String formatPhone(String digits) {
        if (digits == null) return "";
        if (digits.length() != 10) return digits;
        return digits.substring(0, 4) + " " + digits.substring(4, 7) + " " + digits.substring(7);
    }
}
