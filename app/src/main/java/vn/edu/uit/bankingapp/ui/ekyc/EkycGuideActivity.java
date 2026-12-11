package vn.edu.uit.bankingapp.ui.ekyc;

import android.content.Context;
import android.content.Intent;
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
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 12: hướng dẫn trước khi xác thực CCCD (eKYC). */
public class EkycGuideActivity extends AppCompatActivity {

    /** Điểm vào luồng eKYC: đã gửi hồ sơ thì mở màn trạng thái (16), chưa thì mở hướng dẫn (12). */
    public static void start(Context c) {
        boolean sent = !"none".equals(AccountStore.ekycStatus());
        c.startActivity(new Intent(c, sent ? EkycStatusActivity.class : EkycGuideActivity.class));
    }

    /** Hiện 3 bước sẽ làm. Bấm Bắt đầu thì sang quét QR trên CCCD (màn 13) và đóng màn hướng dẫn. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ekyc_guide);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Xác thực danh tính");

        LinearLayout steps = findViewById(R.id.steps);
        addStep(steps, R.drawable.ic_qr_scan, "1. Quét mã QR trên CCCD", "App tự điền họ tên, ngày sinh, số CCCD");
        addStep(steps, R.drawable.ic_camera, "2. Chụp 2 mặt CCCD", "Đặt thẻ vừa khung, đủ sáng");
        addStep(steps, R.drawable.ic_check, "3. Kiểm tra và gửi", "Hệ thống đối chiếu và duyệt ngay");

        findViewById(R.id.btnStart).setOnClickListener(v -> {
            startActivity(new Intent(this, CccdScanActivity.class));
            finish();
        });
    }

    /** 1 dòng hướng dẫn gồm biểu tượng, tiêu đề, mô tả. */
    private void addStep(LinearLayout parent, int icon, String title, String sub) {
        View row = getLayoutInflater().inflate(R.layout.item_step_row, parent, false);
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.primary));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        parent.addView(row);
    }
}
