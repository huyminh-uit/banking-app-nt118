package vn.edu.uit.bankingapp.utils;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.text.Normalizer;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;

/** Các hàm dùng chung cho giao diện. */
public final class Ui {

    public static final Locale VI = Locale.forLanguageTag("vi-VN");

    private Ui() {}

    /** Đổi dp sang pixel theo mật độ màn hình. */
    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Lấy màu từ R.color. */
    public static int color(Context c, int res) {
        return ContextCompat.getColor(c, res);
    }

    /** Màu ở dạng ColorStateList, dùng cho setBackgroundTintList / setImageTintList. */
    public static ColorStateList tint(Context c, int res) {
        return ColorStateList.valueOf(color(c, res));
    }

    /** Thanh trên tránh status bar; khung dưới tránh thanh điều hướng và bàn phím. */
    public static void applyInsets(View root, @Nullable View top, @Nullable View bottom) {
        int topBase = top == null ? 0 : top.getPaddingTop();
        int bottomBase = bottom == null ? 0 : bottom.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            if (top != null) {
                top.setPadding(top.getPaddingLeft(), topBase + bars.top,
                        top.getPaddingRight(), top.getPaddingBottom());
            }
            if (bottom != null) {
                bottom.setPadding(bottom.getPaddingLeft(), bottom.getPaddingTop(),
                        bottom.getPaddingRight(), bottomBase + Math.max(bars.bottom, ime.bottom));
            }
            return insets;
        });
    }

    /** Gắn tiêu đề + nút quay lại cho layout view_top_bar. */
    public static void topBar(Activity a, String title) {
        ((TextView) a.findViewById(R.id.tvTopTitle)).setText(title);
        a.findViewById(R.id.btnBack).setOnClickListener(v -> a.finish());
    }

    /** Thêm một dòng "nhãn ....... giá trị" (layout item_detail_row). */
    public static TextView addRow(LayoutInflater inf, LinearLayout parent, String label, String value) {
        View row = inf.inflate(R.layout.item_detail_row, parent, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        parent.addView(row);
        return tv;
    }

    /** "THÁI HOÀNG NHI" -> "HN" (2 chữ cuối, giống Figma). */
    public static String initials(String name) {
        String[] p = name.trim().split("\\s+");
        if (p.length == 0 || p[0].isEmpty()) return "?";
        if (p.length == 1) return p[0].substring(0, Math.min(2, p[0].length())).toUpperCase(VI);
        return ("" + p[p.length - 2].charAt(0) + p[p.length - 1].charAt(0)).toUpperCase(VI);
    }

    /** Màu vòng tròn chữ tắt: cố định theo tên để lần nào cũng giống nhau. */
    public static int avatarColor(String name) {
        int[] palette = {R.color.info, R.color.cat_other, R.color.teal, R.color.warning, R.color.ai};
        return palette[Math.abs(name.hashCode()) % palette.length];
    }

    /** Bỏ dấu tiếng Việt để tìm kiếm: "Hoá đơn" -> "hoa don". */
    public static String norm(String s) {
        String n = Normalizer.normalize(s.toLowerCase(VI), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.replace('đ', 'd').trim();
    }

    /** Chỉ giữ chữ số. */
    public static String digits(CharSequence s) {
        return s == null ? "" : s.toString().replaceAll("\\D", "");
    }

    /** "1122334455" -> "1122 3344 55" (nhóm 4 số). */
    public static String groupAccount(String digits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            sb.append(digits.charAt(i));
        }
        return sb.toString();
    }
}
