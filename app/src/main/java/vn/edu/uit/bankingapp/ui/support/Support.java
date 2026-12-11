package vn.edu.uit.bankingapp.ui.support;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.widget.ImageViewCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Các thao tác hỗ trợ dùng chung: gọi tổng đài (màn 53), email, tìm ATM, bảng hỗ trợ (màn 47). */
public final class Support {

    public static final String HOTLINE = "1900 1234";
    public static final String EMAIL = "hotro@bankingapp.vn";

    private Support() {}

    /** Màn 53: hỏi lại rồi mở trình gọi điện. */
    public static void call(Context c) {
        new MaterialAlertDialogBuilder(c)
                .setTitle("Gọi " + HOTLINE + "?")
                .setMessage("Cuộc gọi miễn phí, tổng đài hỗ trợ 24/7. Nhân viên sẽ không bao giờ hỏi "
                        + "mã PIN hay OTP của bạn.")
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Gọi ngay", (d, w) ->
                        c.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + HOTLINE.replace(" ", "")))))
                .show();
    }

    /**
     * Mở ứng dụng email với địa chỉ hỗ trợ điền sẵn. Máy không có app email thì hiện địa chỉ để người dùng tự
     * chép.
     */
    public static void email(Context c) {
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + EMAIL))
                .putExtra(Intent.EXTRA_SUBJECT, "Hỗ trợ Banking App");
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(c, "Máy chưa có ứng dụng email. Địa chỉ: " + EMAIL, Toast.LENGTH_LONG).show();
        }
    }

    /** Mở bản đồ tìm ATM gần đây. */
    public static void findAtm(Context c) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=ATM"));
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(c, "Máy chưa có ứng dụng bản đồ", Toast.LENGTH_SHORT).show();
        }
    }

    /** Màn 47: bảng hỗ trợ khách hàng trượt từ dưới lên. */
    public static void showSheet(Context c) {
        View view = LayoutInflater.from(c).inflate(R.layout.sheet_support, null);
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout list = view.findViewById(R.id.list);
        addRow(c, list, R.drawable.ic_phone, R.color.success, R.color.success_soft,
                "Gọi tổng đài " + HOTLINE, "Miễn phí · 24/7", () -> call(c));
        addRow(c, list, R.drawable.ic_help, R.color.info, R.color.info_soft,
                "Chat với nhân viên", "Phản hồi trong khoảng 2 phút",
                () -> c.startActivity(new Intent(c, ChatActivity.class)));
        addRow(c, list, R.drawable.ic_mail, R.color.warning, R.color.warning_soft,
                "Gửi email", EMAIL, () -> email(c));
        addRow(c, list, R.drawable.ic_language, R.color.teal, R.color.teal_soft,
                "Tìm chi nhánh / ATM", "Gần vị trí của bạn", () -> findAtm(c));

        view.findViewById(R.id.btnClose).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnDone).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /** 1 dòng trong bảng hỗ trợ: biểu tượng, tiêu đề, mô tả, mũi tên. */
    private static void addRow(Context c, LinearLayout list, int icon, int color, int soft,
                               String title, String sub, Runnable action) {
        View row = LayoutInflater.from(c).inflate(R.layout.item_account_row, list, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(c, soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(c, color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        TextView arrow = row.findViewById(R.id.tvAmount);
        arrow.setText("›");
        arrow.setTextColor(Ui.color(c, R.color.text_muted));
        arrow.setTextSize(20);
        row.setOnClickListener(v -> action.run());
        list.addView(row);
    }
}
