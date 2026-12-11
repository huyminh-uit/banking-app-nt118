package vn.edu.uit.bankingapp.ui.profile;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.format.DateTimeFormatter;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.AppSettings;

/**
 * Màn Bảo mật & cài đặt: các công tắc đăng nhập vân tay / khuôn mặt, xác thực khuôn mặt cho giao dịch lớn, thông
 * báo số dư, ẩn số dư; và 2 lối vào Đổi mật khẩu, Thiết bị đã đăng nhập.
 * Các công tắc ở đây là cài đặt RIÊNG CỦA MÁY NÀY, lưu trong AppSettings (SharedPreferences), không gửi lên
 * server. Riêng danh sách thiết bị đăng nhập thì lấy từ server.
 */
public class SecuritySettingsActivity extends AppCompatActivity {

    // true khi code tự gạt lại công tắc, để không chạy lại xử lý
    private boolean reverting = false;

    /**
     * Dựng 3 nhóm: bảo mật, tuỳ chỉnh, khác. Mỗi công tắc gắn với 1 khoá trong AppSettings và 1 giá trị mặc định.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_security_settings);

        View topBar = findViewById(R.id.topBar);
        View content = findViewById(R.id.content);
        int contentBottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            topBar.setPadding(0, bars.top, 0, 0);
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(), contentBottom + bars.bottom);
            return insets;
        });

        // ----- BẢO MẬT -----
        LinearLayout security = findViewById(R.id.groupSecurity);
        addSwitch(security, R.drawable.ic_fingerprint, R.color.primary, R.color.primary_soft,
                "Đăng nhập bằng vân tay", "Dùng vân tay đã lưu trên máy",
                AppSettings.KEY_FINGERPRINT, true);
        addSwitch(security, R.drawable.ic_face, R.color.ai, R.color.ai_soft,
                "Đăng nhập bằng Face ID", "Mở khoá app bằng khuôn mặt",
                AppSettings.KEY_FACE_ID, true);
        addSwitch(security, R.drawable.ic_user, R.color.ai, R.color.ai_soft,
                "Xác thực khuôn mặt", "Giao dịch trên 10 triệu",
                AppSettings.KEY_FACE_VERIFY, true);
        addSwitch(security, R.drawable.ic_bell, R.color.warning, R.color.warning_soft,
                "Thông báo biến động số dư", null,
                AppSettings.KEY_NOTIFY, true);

        // ----- TUỲ CHỈNH -----
        LinearLayout custom = findViewById(R.id.groupCustom);
        addSwitch(custom, R.drawable.ic_eye_off, R.color.teal, R.color.teal_soft,
                "Ẩn số dư ở trang chủ", null, AppSettings.KEY_HIDE_BALANCE, false);

        // ----- KHÁC -----
        LinearLayout other = findViewById(R.id.groupOther);
        addLink(other, R.drawable.ic_lock, R.color.primary, "Đổi mật khẩu",
                () -> startActivity(new Intent(this, ChangePasswordActivity.class)));
        addLink(other, R.drawable.ic_phone, R.color.teal, "Thiết bị đã đăng nhập",
                this::showDevices);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
    }

    /** 1 dòng công tắc. key là tên cài đặt trong AppSettings, def là giá trị khi người dùng chưa từng đổi. */
    private void addSwitch(LinearLayout parent, int icon, int color, int soft,
                           String title, String sub, String key, boolean def) {
        View row = getLayoutInflater().inflate(R.layout.item_setting_switch, parent, false);
        bindIcon(row, icon, color, soft);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        if (sub != null) {
            TextView tvSub = row.findViewById(R.id.tvSub);
            tvSub.setText(sub);
            tvSub.setVisibility(View.VISIBLE);
        }

        MaterialSwitch sw = row.findViewById(R.id.sw);
        sw.setChecked(AppSettings.get(this, key, def)); // đọc giá trị đã lưu
        sw.setOnCheckedChangeListener((button, on) -> onToggle(sw, key, title, on));
        row.setOnClickListener(v -> sw.toggle());      // bấm cả dòng cũng gạt được

        parent.addView(row);
    }

    /**
     * Người dùng gạt công tắc. Có 2 trường hợp đặc biệt, cả 2 đều gạt công tắc về lại "bật" trước rồi mới xử lý:
     * - Xác thực khuôn mặt cho giao dịch trên 10 triệu: không cho tắt.
     * - Thông báo số dư: hỏi lại, đồng ý mới tắt thật.
     * Còn lại thì lưu luôn.
     */
    private void onToggle(MaterialSwitch sw, String key, String title, boolean on) {
        if (reverting) return;

        // Không cho tắt xác thực khuôn mặt cho giao dịch lớn
        if (key.equals(AppSettings.KEY_FACE_VERIFY) && !on) {
            setSilently(sw, true);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Không thể tắt")
                    .setMessage("Theo quy định của Ngân hàng Nhà nước, giao dịch chuyển tiền "
                            + "trên 10 triệu đồng bắt buộc phải xác thực khuôn mặt.")
                    .setPositiveButton("Đã hiểu", null)
                    .show();
            return;
        }

        // Tắt thông báo số dư thì hỏi lại
        if (key.equals(AppSettings.KEY_NOTIFY) && !on) {
            setSilently(sw, true);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Tắt thông báo?")
                    .setMessage("Bạn sẽ không được báo khi tài khoản có tiền vào hoặc tiền ra.")
                    .setNegativeButton("Giữ lại", null)
                    .setPositiveButton("Tắt", (d, w) -> {
                        setSilently(sw, false);
                        AppSettings.set(this, key, false);
                        toast("Đã tắt: " + title);
                    })
                    .show();
            return;
        }

        AppSettings.set(this, key, on);
        toast((on ? "Đã bật: " : "Đã tắt: ") + title);
    }

    /** Đổi vị trí công tắc mà không kích hoạt onToggle. */
    private void setSilently(MaterialSwitch sw, boolean checked) {
        reverting = true;
        sw.setChecked(checked);
        reverting = false;
    }

    /** 1 dòng bấm để mở màn / hộp thoại khác. */
    private void addLink(LinearLayout parent, int icon, int color, String title, Runnable onClick) {
        View row = getLayoutInflater().inflate(R.layout.item_menu_row, parent, false);
        bindIcon(row, icon, color, R.color.primary_soft);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        row.setOnClickListener(v -> onClick.run());
        parent.addView(row);
    }

    /** Gắn biểu tượng và màu cho ô tròn đầu dòng. */
    private void bindIcon(View row, int icon, int color, int soft) {
        row.findViewById(R.id.iconBox).setBackgroundTintList(ColorStateList.valueOf(color(soft)));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(color(color)));
    }

    /** Danh sách thiết bị đang đăng nhập (lấy từ backend), bấm vào thiết bị khác để đăng xuất thiết bị đó. */
    private void showDevices() {
        Api.call(this, Api.get().sessions(), list -> {
            String[] items = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                Dto.SessionInfo d = list.get(i);
                items[i] = d.deviceName + (d.current ? " (máy này)" : "")
                        + "\nLần cuối: " + time(d.lastUsedAt) + (d.ip == null ? "" : " · " + d.ip);
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Thiết bị đã đăng nhập (" + list.size() + ")")
                    .setItems(items, (dialog, which) -> {
                        Dto.SessionInfo d = list.get(which);
                        if (d.current) {
                            toast("Đây là máy bạn đang dùng");
                            return;
                        }
                        confirmRevoke(d);
                    })
                    .setPositiveButton("Đóng", null)
                    .show();
        }, Api.toast(this));
    }

    /**
     * Đăng xuất từ xa 1 thiết bị: server thu hồi phiên đó, máy kia lần gọi API tiếp theo sẽ bị đẩy về màn Đăng
     * nhập.
     */
    private void confirmRevoke(Dto.SessionInfo d) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Đăng xuất thiết bị này?")
                .setMessage(d.deviceName + " sẽ phải đăng nhập lại bằng mật khẩu.")
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Đăng xuất", (x, w) -> Api.call(this, Api.get().revokeSession(d.id),
                        ok -> toast("Đã đăng xuất " + d.deviceName), Api.toast(this)))
                .show();
    }

    /** Giờ ISO của server → "HH:mm dd/MM/yyyy" theo giờ Việt Nam. */
    private static String time(String iso) {
        try {
            return Instant.parse(iso).atZone(Transaction.VN).format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
        } catch (Exception e) {
            return "";
        }
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}