package vn.edu.uit.bankingapp.data.model;

import androidx.annotation.Nullable;

import java.io.Serializable;

/**
 * Thông tin đọc từ mã QR trên CCCD gắn chip.
 * Nội dung QR dạng: số CCCD|số CMND cũ|Họ tên|ngày sinh ddMMyyyy|giới tính|nơi thường trú|ngày cấp ddMMyyyy
 */
public class CccdInfo implements Serializable {

    public String id = "";
    public String name = "";
    public String dob = "";        // dd/MM/yyyy
    public String gender = "";
    public String address = "";
    public String issueDate = "";  // dd/MM/yyyy

    /** Đọc nội dung QR; không đúng định dạng CCCD thì trả về null. */
    @Nullable
    public static CccdInfo parse(String raw) {
        String[] p = raw.split("\\|", -1);
        if (p.length < 7 || !p[0].matches("\\d{12}")) return null;

        CccdInfo info = new CccdInfo();
        info.id = p[0];
        info.name = p[2].trim().toUpperCase(java.util.Locale.forLanguageTag("vi-VN"));
        info.dob = date(p[3]);
        info.gender = p[4].trim();
        info.address = p[5].trim();
        info.issueDate = date(p[6]);
        return info;
    }

    /** "15042004" -> "15/04/2004" */
    private static String date(String s) {
        s = s.trim();
        if (!s.matches("\\d{8}")) return s;
        return s.substring(0, 2) + "/" + s.substring(2, 4) + "/" + s.substring(4);
    }
}
