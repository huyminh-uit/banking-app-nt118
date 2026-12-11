package vn.edu.uit.bankingapp.utils;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.ImageViewCompat;

import vn.edu.uit.bankingapp.R;

/** Danh sách giấy tờ trong hồ sơ (layout item_doc_row). */
public final class Docs {

    private Docs() {}

    /** done = true: đã có. onUpload != null: hiện nút "Tải lên". */
    public static View add(LinearLayout parent, String title, String sub, boolean done, Runnable onUpload) {
        View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_doc_row, parent, false);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        if (done) {
            markDone(row, sub);
        } else {
            row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(parent.getContext(), R.color.primary_soft));
            ImageView iv = row.findViewById(R.id.ivIcon);
            iv.setImageResource(R.drawable.ic_plus);
            ImageViewCompat.setImageTintList(iv, Ui.tint(parent.getContext(), R.color.accent));
            TextView tvSub = row.findViewById(R.id.tvSub);
            tvSub.setText(sub);
            tvSub.setTextColor(Ui.color(parent.getContext(), R.color.text_muted));
            if (onUpload != null) {
                TextView action = row.findViewById(R.id.tvAction);
                action.setVisibility(View.VISIBLE);
                action.setOnClickListener(v -> onUpload.run());
                row.setOnClickListener(v -> onUpload.run());
            }
        }
        parent.addView(row);
        return row;
    }

    /** Chuyển 1 dòng giấy tờ sang trạng thái đã có: biểu tượng và dòng phụ đổi xanh, ẩn chữ "Tải lên". */
    public static void markDone(View row, String sub) {
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(row.getContext(), R.color.success_soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(R.drawable.ic_check);
        ImageViewCompat.setImageTintList(iv, Ui.tint(row.getContext(), R.color.success));
        TextView tvSub = row.findViewById(R.id.tvSub);
        tvSub.setText(sub);
        tvSub.setTextColor(Ui.color(row.getContext(), R.color.success));
        row.findViewById(R.id.tvAction).setVisibility(View.GONE);
        row.setOnClickListener(null);
        row.setClickable(false);
    }
}
