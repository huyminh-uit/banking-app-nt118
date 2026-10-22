package vn.edu.uit.bankingapp.utils;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;

/**
 * Nhóm ô lựa chọn có nút tròn (layout item_option): hình thức phát hành thẻ (63),
 * cách trả nợ (73), tài sản đảm bảo (79).
 */
public class Options {

    public interface Listener {
        void onSelected(int index);
    }

    private final List<View> rows = new ArrayList<>();
    private int selected;
    private Listener listener;

    public Options(LinearLayout parent, String[] titles, String[] subs, int selected) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        for (int i = 0; i < titles.length; i++) {
            View row = inf.inflate(R.layout.item_option, parent, false);
            ((TextView) row.findViewById(R.id.tvTitle)).setText(titles[i]);
            ((TextView) row.findViewById(R.id.tvSub)).setText(subs[i]);
            int index = i;
            row.setOnClickListener(v -> select(index));
            parent.addView(row);
            rows.add(row);
        }
        select(selected);
    }

    public Options onChange(Listener l) {
        listener = l;
        return this;
    }

    public int selected() {
        return selected;
    }

    public void setSub(int index, String text) {
        ((TextView) rows.get(index).findViewById(R.id.tvSub)).setText(text);
    }

    public void select(int index) {
        selected = index;
        for (int i = 0; i < rows.size(); i++) {
            boolean on = i == index;
            View row = rows.get(i);
            row.setBackgroundResource(on ? R.drawable.bg_option_selected : R.drawable.bg_option);
            row.findViewById(R.id.radio).setBackgroundResource(on ? R.drawable.bg_radio_on : R.drawable.bg_radio_off);
        }
        if (listener != null) listener.onSelected(index);
    }
}
