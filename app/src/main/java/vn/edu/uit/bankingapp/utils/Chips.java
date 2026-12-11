package vn.edu.uit.bankingapp.utils;

import android.view.LayoutInflater;
import android.view.View;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import vn.edu.uit.bankingapp.R;

/** Dựng nhóm chip chọn một (kỳ hạn, mục đích vay, hạn mức...). */
public final class Chips {

    public interface Listener {
        void onSelected(int index);
    }

    private Chips() {}

    /**
     * Dựng lại nhóm chip từ mảng nhãn, luôn có đúng 1 chip được chọn. Vị trí của chip cất trong tag, vì id của
     * chip là số sinh tự động chứ không phải 0, 1, 2. listener (có thể null) nhận vị trí chip vừa chọn.
     */
    public static void single(ChipGroup group, String[] labels, int checked, Listener listener) {
        group.removeAllViews();
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        LayoutInflater inf = LayoutInflater.from(group.getContext());
        for (int i = 0; i < labels.length; i++) {
            Chip chip = (Chip) inf.inflate(R.layout.item_filter_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(labels[i]);
            chip.setTag(i);
            group.addView(chip);
            if (i == checked) chip.setChecked(true);
        }
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            Object tag = g.findViewById(ids.get(0)).getTag();
            if (listener != null && tag instanceof Integer) listener.onSelected((Integer) tag);
        });
    }

    /** Vị trí chip đang chọn, -1 nếu chưa chọn. */
    public static int selected(ChipGroup group) {
        int id = group.getCheckedChipId();
        if (id == View.NO_ID) return -1;
        Object tag = group.findViewById(id).getTag();
        return tag instanceof Integer ? (Integer) tag : -1;
    }

    /** Chọn chip theo vị trí mà không gọi lại listener nếu đã chọn sẵn. */
    public static void check(ChipGroup group, int index) {
        if (index >= 0 && index < group.getChildCount()) {
            group.check(group.getChildAt(index).getId());
        }
    }
}
