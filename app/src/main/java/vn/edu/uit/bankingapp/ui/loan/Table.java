package vn.edu.uit.bankingapp.ui.loan;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Bảng 4 cột của lịch trả nợ (màn 75, 81, 82). */
final class Table {

    private static final float[] WEIGHTS = {0.6f, 1.7f, 1.5f, 1.6f};

    private Table() {}

    /** Dòng tiêu đề bảng: chữ xám nhạt, có đường kẻ bên dưới. */
    static void header(LinearLayout parent, String... cells) {
        LinearLayout row = row(parent, cells, null, false);
        View line = new View(parent.getContext());
        line.setBackgroundColor(Ui.color(parent.getContext(), R.color.divider));
        parent.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(parent.getContext(), 1)));
        for (int i = 0; i < row.getChildCount(); i++) {
            ((TextView) row.getChildAt(i)).setTextColor(Ui.color(parent.getContext(), R.color.text_muted));
        }
    }

    /** colors: màu chữ từng ô (0 = mặc định). Cột cuối in đậm, căn phải. */
    static LinearLayout row(LinearLayout parent, String[] cells, int[] colors, boolean boldLast) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(c, 7), 0, Ui.dp(c, 7));
        for (int i = 0; i < cells.length; i++) {
            TextView tv = new TextView(c);
            tv.setText(cells[i]);
            tv.setTextSize(13);
            tv.setMaxLines(1);
            int color = colors != null && colors[i] != 0 ? colors[i] : R.color.text_primary;
            tv.setTextColor(Ui.color(c, color));
            if (i == cells.length - 1) {
                tv.setGravity(Gravity.END);
                if (boldLast) tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
            }
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, WEIGHTS[i]));
        }
        parent.addView(row);
        return row;
    }

    /** Dòng "…" giữa bảng khi rút gọn. */
    static void gap(LinearLayout parent) {
        row(parent, new String[]{"…", "", "", ""}, new int[]{R.color.text_muted, 0, 0, 0}, false);
    }
}
