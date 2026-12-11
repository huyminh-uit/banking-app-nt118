package vn.edu.uit.bankingapp.utils;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import vn.edu.uit.bankingapp.R;

/** Dòng có dấu tích (quyền lợi), dấu ✕ (không được phép) và chữ i (điều kiện). */
public final class Lists {

    private Lists() {}

    /** Dòng có dấu tích xanh. */
    public static void check(LinearLayout parent, String text) {
        mark(parent, text, R.drawable.ic_check, R.color.success, R.color.success_soft);
    }

    /** Dòng có dấu ✕ đỏ. */
    public static void cross(LinearLayout parent, String text) {
        mark(parent, text, R.drawable.ic_close, R.color.danger, R.color.danger_soft);
    }

    /** Dựng ô tròn nền nhạt có biểu tượng nhỏ ở giữa, dùng cho check và cross. */
    private static void mark(LinearLayout parent, String text, int icon, int color, int soft) {
        Context c = parent.getContext();
        FrameLayout box = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Ui.color(c, soft));
        box.setBackground(bg);
        ImageView iv = new ImageView(c);
        iv.setImageResource(icon);
        iv.setImageTintList(Ui.tint(c, color));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(c, 11), Ui.dp(c, 11));
        lp.gravity = Gravity.CENTER;
        box.addView(iv, lp);
        row(parent, box, Ui.dp(c, 18), text);
    }

    /** Dòng có chữ i, dùng cho điều kiện / lưu ý. */
    public static void info(LinearLayout parent, String text) {
        Context c = parent.getContext();
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.ic_info);
        iv.setImageTintList(Ui.tint(c, R.color.info));
        row(parent, iv, Ui.dp(c, 16), text);
    }

    /**
     * Ghép biểu tượng + chữ thành 1 dòng rồi thêm vào parent. Chữ chiếm hết phần còn lại và tự xuống dòng.
     */
    private static void row(LinearLayout parent, android.view.View icon, int size, String text) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(c, 5), 0, Ui.dp(c, 5));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(size, size);
        ilp.topMargin = Ui.dp(c, 1);
        row.addView(icon, ilp);
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setLineSpacing(Ui.dp(c, 2), 1f);
        tv.setTextColor(Ui.color(c, R.color.text_primary));
        tv.setPadding(Ui.dp(c, 10), 0, 0, 0);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }
}
