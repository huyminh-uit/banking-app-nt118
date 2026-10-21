package vn.edu.uit.bankingapp.ui.support;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.widget.ImageViewCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.function.Consumer;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 48: chọn ngôn ngữ (bảng trượt trên màn đăng nhập). */
public final class LanguageSheet {

    public static final String KEY_LANGUAGE = "language";
    private static final String[] CODES = {"vi", "en"};
    private static final String[] NAMES = {"Tiếng Việt", "English"};
    private static final String[] SUBS = {"Vietnamese", "Tiếng Anh"};

    private LanguageSheet() {}

    public static String currentName(Context c) {
        return "en".equals(AppSettings.getString(c, KEY_LANGUAGE, "vi")) ? "English" : "Tiếng Việt";
    }

    /** onChanged nhận tên ngôn ngữ mới để cập nhật chữ trên màn hình gọi. */
    public static void show(Context c, Consumer<String> onChanged) {
        View view = LayoutInflater.from(c).inflate(R.layout.sheet_support, null);
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        ((TextView) view.findViewById(R.id.tvSheetTitle)).setText("Chọn ngôn ngữ");
        LinearLayout list = view.findViewById(R.id.list);
        String current = AppSettings.getString(c, KEY_LANGUAGE, "vi");
        final String[] chosen = {current};

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            for (int i = 0; i < CODES.length; i++) {
                String code = CODES[i];
                View row = LayoutInflater.from(c).inflate(R.layout.item_account_row, list, false);
                boolean sel = code.equals(chosen[0]);
                TextView badge = new TextView(c);
                ((android.widget.FrameLayout) row.findViewById(R.id.iconBox)).addView(badge,
                        new android.widget.FrameLayout.LayoutParams(-1, -1));
                badge.setText(code.toUpperCase(Ui.VI));
                badge.setGravity(android.view.Gravity.CENTER);
                badge.setTextColor(Ui.color(c, R.color.primary));
                badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
                ((ImageView) row.findViewById(R.id.ivIcon)).setVisibility(View.GONE);
                ((TextView) row.findViewById(R.id.tvTitle)).setText(NAMES[i]);
                ((TextView) row.findViewById(R.id.tvSub)).setText(SUBS[i]);
                TextView mark = row.findViewById(R.id.tvAmount);
                mark.setText(sel ? "✓" : "");
                mark.setTextColor(Ui.color(c, R.color.primary));
                mark.setTextSize(18);
                row.setBackgroundResource(sel ? R.drawable.bg_icon_soft : 0);
                row.setOnClickListener(v -> {
                    chosen[0] = code;
                    render[0].run();
                });
                list.addView(row);
            }
        };
        render[0].run();

        TextView btn = view.findViewById(R.id.btnDone);
        btn.setText("Xác nhận");
        btn.setOnClickListener(v -> {
            AppSettings.setString(c, KEY_LANGUAGE, chosen[0]);
            if ("en".equals(chosen[0])) {
                Toast.makeText(c, "Bản tiếng Anh đang được dịch, tạm thời app vẫn hiển thị tiếng Việt",
                        Toast.LENGTH_LONG).show();
            }
            onChanged.accept(currentName(c));
            dialog.dismiss();
        });
        view.findViewById(R.id.btnClose).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
}
