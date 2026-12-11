package vn.edu.uit.bankingapp.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Hộp thoại bo góc có biểu tượng tròn, tiêu đề, nội dung và 1–2 nút (theo Figma). */
public final class NoticeDialog {

    private final Context c;
    private final View view;
    private final AlertDialog dialog;

    /**
     * Tạo hộp thoại với biểu tượng, tiêu đề, nội dung; chưa có nút nào. Thêm nút bằng negative() / positive() rồi
     * gọi show(), ví dụ:
     * new NoticeDialog(...).negative("Huỷ", null).positive("Đồng ý", false, () -> ...).show();
     * Nền cửa sổ để trong suốt để thấy góc bo của layout.
     */
    public NoticeDialog(Context c, int icon, int color, int soft, String title, String message) {
        this.c = c;
        view = LayoutInflater.from(c).inflate(R.layout.dialog_notice, null);
        view.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(c, soft));
        ImageView iv = view.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(c, color));
        ((TextView) view.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) view.findViewById(R.id.tvMessage)).setText(message);
        view.findViewById(R.id.btnNegative).setVisibility(View.GONE);

        dialog = new AlertDialog.Builder(c).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
    }

    /** Nút phụ (viền hồng), bấm thì đóng hộp thoại. */
    public NoticeDialog negative(String text, @Nullable Runnable action) {
        MaterialButton b = view.findViewById(R.id.btnNegative);
        b.setVisibility(View.VISIBLE);
        b.setText(text);
        b.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
        return this;
    }

    /** Nút chính. danger = true: viền đỏ chữ đỏ (hành động như Đăng xuất). */
    public NoticeDialog positive(String text, boolean danger, @Nullable Runnable action) {
        MaterialButton b = view.findViewById(R.id.btnPositive);
        b.setText(text);
        if (danger) {
            b.setBackgroundTintList(Ui.tint(c, R.color.surface));
            b.setTextColor(Ui.color(c, R.color.danger));
            b.setStrokeColor(Ui.tint(c, R.color.danger));
            b.setStrokeWidth(Ui.dp(c, 1.5f));
        }
        b.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
        // Chỉ có 1 nút thì cho nút chiếm cả hàng
        if (view.findViewById(R.id.btnNegative).getVisibility() == View.GONE) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.setMarginStart(0);
            b.setLayoutParams(lp);
        }
        return this;
    }

    /** false: không cho đóng bằng Back hay bấm ra ngoài, bắt buộc phải bấm nút. */
    public NoticeDialog cancelable(boolean value) {
        dialog.setCancelable(value);
        dialog.setCanceledOnTouchOutside(value);
        return this;
    }

    /**
     * Hiện hộp thoại, rộng hết màn hình trừ lề 20dp mỗi bên. Phải chỉnh kích thước SAU khi show() thì mới có tác
     * dụng.
     */
    public AlertDialog show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            int side = Ui.dp(c, 20);
            dialog.getWindow().getDecorView().setPadding(side, 0, side, 0);
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dialog;
    }
}
