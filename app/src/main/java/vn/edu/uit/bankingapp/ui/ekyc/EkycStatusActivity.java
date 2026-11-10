package vn.edu.uit.bankingapp.ui.ekyc;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 16: trạng thái hồ sơ eKYC sau khi gửi. */
public class EkycStatusActivity extends AppCompatActivity {

    public static final String KEY_SENT_AT = "ekyc_sent_at";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ekyc_status);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Trạng thái xác thực");

        boolean done = AccountStore.isVerified();
        String sentAt = AppSettings.getString(this, KEY_SENT_AT, "Hôm nay");

        if (done) {
            findViewById(R.id.statusCircle).setBackgroundTintList(Ui.tint(this, R.color.success_soft));
            ImageView iv = findViewById(R.id.ivStatus);
            iv.setImageResource(R.drawable.ic_check);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.success));
        }

        ((TextView) findViewById(R.id.tvTitle)).setText(done ? "Đã xác thực danh tính" : "Hồ sơ đang chờ duyệt");
        TextView badge = findViewById(R.id.tvBadge);
        badge.setText(done ? "Đã duyệt" : "Chờ duyệt");
        badge.setTextColor(Ui.color(this, done ? R.color.success : R.color.warning));
        badge.setBackgroundTintList(Ui.tint(this, done ? R.color.success_soft : R.color.warning_soft));
        ((TextView) findViewById(R.id.tvDesc)).setText(done
                ? "Hạn mức chuyển tiền đã được nâng lên 200.000.000 VND/ngày."
                : "Bạn vẫn dùng app bình thường. Trong lúc chờ, hạn mức chuyển tiền tối đa 5.000.000 VND/ngày.");

        LinearLayout timeline = findViewById(R.id.timeline);
        addStep(timeline, 2, "Đã gửi hồ sơ", sentAt);
        addStep(timeline, done ? 2 : 1, done ? "Ngân hàng đã kiểm tra" : "Ngân hàng đang kiểm tra",
                done ? "Thông tin khớp với hồ sơ mở tài khoản" : "Thường trong 24 giờ");
        addStep(timeline, done ? 2 : 0, "Hoàn tất xác thực", "Mở khoá hạn mức đầy đủ");

        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
    }

    /** state: 0 = chưa tới, 1 = đang làm, 2 = xong */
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
