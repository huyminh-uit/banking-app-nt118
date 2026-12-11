package vn.edu.uit.bankingapp.utils;

import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;

import vn.edu.uit.bankingapp.R;

/** Tô màu thanh 3 bước (layout view_steps). current: 1, 2 hoặc 3. */
public final class Steps {

    private static final int[] BARS = {R.id.stepBar1, R.id.stepBar2, R.id.stepBar3};
    private static final int[] LABELS = {R.id.tvStep1, R.id.tvStep2, R.id.tvStep3};

    private Steps() {}

    /** Như show(root, current) nhưng đổi chữ 3 bước, vd. "Thông tin", "Xác nhận", "Hoàn tất". */
    public static void show(View root, int current, String... labels) {
        for (int i = 0; i < labels.length && i < 3; i++) {
            ((TextView) root.findViewById(LABELS[i])).setText(labels[i]);
        }
        show(root, current);
    }

    /**
     * Tô thanh 3 bước tới bước current, giữ nguyên nhãn có sẵn trong layout. Màn không có thanh bước (không tìm
     * thấy R.id.steps) thì bỏ qua.
     */
    public static void show(View root, int current) {
        View steps = root.findViewById(R.id.steps);
        if (steps == null) return;
        steps.setVisibility(View.VISIBLE);
        for (int i = 0; i < 3; i++) {
            int step = i + 1;
            boolean reached = step <= current;
            root.findViewById(BARS[i]).setBackgroundTintList(
                    Ui.tint(root.getContext(), reached ? R.color.primary : R.color.border));
            TextView label = root.findViewById(LABELS[i]);
            label.setTextColor(Ui.color(root.getContext(),
                    step == current ? R.color.text_primary : reached ? R.color.text_secondary : R.color.text_muted));
            label.setTypeface(null, step == current ? Typeface.BOLD : Typeface.NORMAL);
        }
    }
}
