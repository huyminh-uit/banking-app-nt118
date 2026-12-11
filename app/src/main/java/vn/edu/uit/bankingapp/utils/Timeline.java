package vn.edu.uit.bankingapp.utils;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import vn.edu.uit.bankingapp.R;

/** Các bước xử lý hồ sơ theo chiều dọc, có đường nối giữa các chấm (màn 69, 77). */
public final class Timeline {

    public static final int TODO = 0;
    public static final int DOING = 1;
    public static final int DONE = 2;

    private Timeline() {}

    /**
     * Thêm 1 bước vào cột tiến trình. Mỗi bước gồm cột trái (chấm tròn + đường kẻ nối xuống bước dưới) và cột phải
     * (tiêu đề + mô tả). Chấm xanh có dấu tích = xong, cam = đang làm, viền xám = chưa tới. last = true là bước
     * cuối nên không vẽ đường nối.
     */
    public static void add(LinearLayout parent, int state, String title, String sub, boolean last) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);

        // Cột trái: chấm + đường nối xuống bước sau
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout dot = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (state == DONE) {
            bg.setColor(Ui.color(c, R.color.success));
        } else if (state == DOING) {
            bg.setColor(Ui.color(c, R.color.warning));
        } else {
            bg.setColor(Ui.color(c, R.color.surface));
            bg.setStroke(Ui.dp(c, 1.5f), Ui.color(c, R.color.border));
        }
        dot.setBackground(bg);
        if (state == DONE) {
            ImageView iv = new ImageView(c);
            iv.setImageResource(R.drawable.ic_check);
            iv.setImageTintList(Ui.tint(c, R.color.white));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12));
            lp.gravity = Gravity.CENTER;
            dot.addView(iv, lp);
        }
        left.addView(dot, new LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18)));

        View line = new View(c);
        line.setBackgroundColor(Ui.color(c, state == DONE ? R.color.success : R.color.divider));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(c, 2), 0, 1f);
        line.setLayoutParams(llp);
        line.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        left.addView(line);

        row.addView(left, new LinearLayout.LayoutParams(Ui.dp(c, 18), LinearLayout.LayoutParams.MATCH_PARENT));

        // Cột phải: tiêu đề + mô tả
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(c, 12), 0, 0, last ? 0 : Ui.dp(c, 14));
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(14);
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        t.setTextColor(Ui.color(c, state == TODO ? R.color.text_muted : R.color.text_primary));
        TextView s = new TextView(c);
        s.setText(sub);
        s.setTextSize(12);
        s.setTextColor(Ui.color(c, R.color.text_secondary));
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        parent.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }
}
