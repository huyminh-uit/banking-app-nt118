package vn.edu.uit.bankingapp.ui.ekyc;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 16: trạng thái hồ sơ eKYC sau khi gửi, có 3 trạng thái: chờ duyệt (cam), đã duyệt (xanh), bị từ chối (đỏ,
 * kèm lý do nhân viên ghi và nút gửi lại hồ sơ).
 */
public class EkycStatusActivity extends AppCompatActivity {

    public static final String KEY_SENT_AT = "ekyc_sent_at";

    /**
     * Vẽ ngay theo trạng thái đang nhớ trên máy cho khỏi trống màn, onResume sẽ hỏi server lấy trạng thái mới
     * nhất.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ekyc_status);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Trạng thái xác thực");

        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
        render(AccountStore.ekycStatus(), null);
    }

    /**
     * Hỏi lại server mỗi lần màn hiện lên, vì hồ sơ có thể vừa được duyệt trên web nội bộ trong lúc app đang mở.
     */
    @Override
    protected void onResume() {
        super.onResume();
        Api.call(this, Api.get().ekycStatus(), r -> {
            AccountStore.setEkycStatus(r.ekycStatus);
            render(r.ekycStatus, r.request);
        }, e -> { });
    }

    /**
     * Vẽ màn theo trạng thái. request là hồ sơ gần nhất (có thể null lúc mới vào màn), dùng để lấy giờ gửi, giờ
     * duyệt và lý do từ chối.
     * Thanh tiến trình 3 bước: đã gửi → ngân hàng kiểm tra → hoàn tất. Bị từ chối thì bước cuối đổi thành "cần gửi
     * lại hồ sơ".
     */
    private void render(String status, Dto.EkycRequest request) {
        boolean done = "verified".equals(status);
        boolean rejected = "rejected".equals(status) || (!done && request != null && "rejected".equals(request.status));
        String sentAt = request != null && request.createdAt != null ? Format.dateTime(request.createdAt)
                : AppSettings.getString(this, KEY_SENT_AT, "Hôm nay");

        int soft = done ? R.color.success_soft : rejected ? R.color.danger_soft : R.color.warning_soft;
        int fg = done ? R.color.success : rejected ? R.color.danger : R.color.warning;
        findViewById(R.id.statusCircle).setBackgroundTintList(Ui.tint(this, soft));
        ImageView iv = findViewById(R.id.ivStatus);
        if (done) iv.setImageResource(R.drawable.ic_check);
        else if (rejected) iv.setImageResource(R.drawable.ic_alert);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, fg));

        ((TextView) findViewById(R.id.tvTitle)).setText(done ? "Đã xác thực danh tính"
                : rejected ? "Hồ sơ chưa được duyệt" : "Hồ sơ đang chờ duyệt");
        TextView badge = findViewById(R.id.tvBadge);
        badge.setText(done ? "Đã duyệt" : rejected ? "Từ chối" : "Chờ duyệt");
        badge.setTextColor(Ui.color(this, fg));
        badge.setBackgroundTintList(Ui.tint(this, soft));
        ((TextView) findViewById(R.id.tvDesc)).setText(done
                ? "Hạn mức chuyển tiền đã được nâng lên 200.000.000 VND/ngày."
                : rejected ? "Lý do: " + (request == null || request.reason == null ? "thông tin chưa khớp" : request.reason)
                + ". Vui lòng chụp lại CCCD rõ nét và gửi hồ sơ mới."
                : "Bạn vẫn dùng app bình thường. Trong lúc chờ, hạn mức chuyển tiền tối đa 5.000.000 VND/ngày.");

        LinearLayout timeline = findViewById(R.id.timeline);
        timeline.removeAllViews();
        addStep(timeline, 2, "Đã gửi hồ sơ", sentAt);
        if (rejected) {
            addStep(timeline, 2, "Ngân hàng đã kiểm tra", request == null || request.reviewedAt == null ? "" : Format.dateTime(request.reviewedAt));
            addStep(timeline, 0, "Chưa duyệt – cần gửi lại hồ sơ", "Chụp lại 2 mặt CCCD và ảnh chân dung");
        } else {
            addStep(timeline, done ? 2 : 1, done ? "Ngân hàng đã kiểm tra" : "Ngân hàng đang kiểm tra",
                    done ? "Thông tin khớp với hồ sơ mở tài khoản" : "Thường trong 24 giờ");
            addStep(timeline, done ? 2 : 0, "Hoàn tất xác thực", "Mở khoá hạn mức đầy đủ");
        }

        MaterialButton btn = findViewById(R.id.btnDone);
        if (rejected) {
            btn.setText("Gửi lại hồ sơ");
            btn.setOnClickListener(v -> {
                startActivity(new Intent(this, EkycGuideActivity.class));
                finish();
            });
        } else {
            btn.setText("Về trang chủ");
            btn.setOnClickListener(v -> finish());
        }
    }

    /**
     * 1 bước trong thanh tiến trình. state: 0 = chưa tới (chấm xám), 1 = đang làm (chấm cam), 2 = xong (chấm xanh
     * có dấu tích). Dùng lại layout item_step_row và thu nhỏ ô biểu tượng thành chấm tròn 24dp.
     */
    private void addStep(LinearLayout parent, int state, String title, String sub) {
        View row = getLayoutInflater().inflate(R.layout.item_step_row, parent, false);
        View box = row.findViewById(R.id.iconBox);
        box.setBackgroundResource(R.drawable.bg_avatar_peach); // chấm tròn
        box.getLayoutParams().width = Ui.dp(this, 24);
        box.getLayoutParams().height = Ui.dp(this, 24);
        int bg = state == 2 ? R.color.success : state == 1 ? R.color.warning : R.color.divider;
        box.setBackgroundTintList(Ui.tint(this, bg));

        ImageView iv = row.findViewById(R.id.ivIcon);
        if (state == 2) {
            iv.setImageResource(R.drawable.ic_check);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.white));
            iv.getLayoutParams().width = Ui.dp(this, 14);
            iv.getLayoutParams().height = Ui.dp(this, 14);
        } else {
            iv.setVisibility(View.GONE);
        }

        TextView tvTitle = row.findViewById(R.id.tvTitle);
        tvTitle.setText(title);
        if (state == 0) tvTitle.setTextColor(Ui.color(this, R.color.text_muted));
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        parent.addView(row);
    }
}
