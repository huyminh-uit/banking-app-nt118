package vn.edu.uit.bankingapp.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.Serializable;
import java.util.ArrayList;

import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn kết quả dùng chung:
 * - Màn 34: thanh toán hoá đơn / nạp tiền thành công
 * - Màn 25: chuyển tiền thất bại
 * - Màn 57: đổi mật khẩu thành công
 */
public class ResultActivity extends AppCompatActivity {

    public static final int ACTION_BACK = 0;   // đóng màn này, quay lại màn trước
    public static final int ACTION_HOME = 1;   // về Trang chủ
    public static final int ACTION_RETRY = 2;  // mở lại màn Chuyển tiền với thông tin cũ
    public static final int ACTION_LOGIN = 3;  // đã đăng xuất: về màn Đăng nhập, xoá các màn cũ

    /** Nội dung màn kết quả. */
    public static class Spec implements Serializable {
        public boolean success = true;
        public String title = "";
        public long amount = 0;                                   // 0 = không hiện số tiền
        public String desc = "";
        public final ArrayList<String> rows = new ArrayList<>();  // nhãn, giá trị, nhãn, giá trị...
        public String autoPayKey = null;                          // != null thì hiện công tắc tự động thanh toán
        public String shareText = "";                             // rỗng = ẩn nút Chia sẻ / Tải biên lai
        public String note = "";                                  // hộp lưu ý màu cam (bấm để gọi tổng đài)
        public String secondaryText = "";
        public int secondaryAction = ACTION_BACK;
        public String primaryText = "Về trang chủ";
        public int primaryAction = ACTION_HOME;
        public TransferRequest retry = null;

        public Spec row(String label, String value) {
            rows.add(label);
            rows.add(value);
            return this;
        }
    }

    private static final String EXTRA_SPEC = "spec";

    public static void open(Context c, Spec spec) {
        c.startActivity(new Intent(c, ResultActivity.class).putExtra(EXTRA_SPEC, spec));
    }

    private Spec spec;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_payment_success);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.content), findViewById(R.id.bottomBar));

        spec = (Spec) getIntent().getSerializableExtra(EXTRA_SPEC);
        if (spec == null) {
            finish();
            return;
        }

        if (!spec.success) {
            findViewById(R.id.resultCircle).setBackgroundTintList(Ui.tint(this, R.color.danger_soft));
            ImageView iv = findViewById(R.id.ivResult);
            iv.setImageResource(R.drawable.ic_close);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.danger));
            findViewById(R.id.shareRow).setVisibility(View.GONE);
            View support = findViewById(R.id.boxSupport);
            support.setVisibility(View.VISIBLE);
            support.setOnClickListener(v ->
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:19001234"))));
        }

        ((TextView) findViewById(R.id.tvTitle)).setText(spec.title);
        TextView tvAmount = findViewById(R.id.tvAmount);
        tvAmount.setText(Format.money(spec.amount) + " VND");
        tvAmount.setVisibility(spec.success && spec.amount > 0 ? View.VISIBLE : View.GONE);
        if (spec.success && spec.shareText.isEmpty()) findViewById(R.id.shareRow).setVisibility(View.GONE);
        if (!spec.note.isEmpty()) {
            View box = findViewById(R.id.boxSupport);
            box.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.tvSupport)).setText(spec.note);
            ImageView ivSupport = findViewById(R.id.ivSupport);
            ivSupport.setImageResource(R.drawable.ic_alert);
            box.setOnClickListener(v ->
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:19001234"))));
        }

        // Đã bị đăng xuất thì nút Back cũng phải về màn Đăng nhập
        if (spec.primaryAction == ACTION_LOGIN) {
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    act(ACTION_LOGIN);
                }
            });
        }
        ((TextView) findViewById(R.id.tvDesc)).setText(spec.desc);

        LinearLayout rows = findViewById(R.id.rows);
        for (int i = 0; i + 1 < spec.rows.size(); i += 2) {
            TextView value = Ui.addRow(getLayoutInflater(), rows, spec.rows.get(i), spec.rows.get(i + 1));
            if (spec.rows.get(i).startsWith("Mã lỗi")) value.setTextColor(Ui.color(this, R.color.danger));
        }

        if (spec.autoPayKey != null) {
            findViewById(R.id.cardAutoPay).setVisibility(View.VISIBLE);
            MaterialSwitch sw = findViewById(R.id.swAutoPay);
            sw.setChecked(AppSettings.get(this, spec.autoPayKey, false));
            sw.setOnCheckedChangeListener((b, on) -> {
                AppSettings.set(this, spec.autoPayKey, on);
                Toast.makeText(this, on ? "Đã bật tự động thanh toán" : "Đã tắt tự động thanh toán",
                        Toast.LENGTH_SHORT).show();
            });
        }

        findViewById(R.id.btnShare).setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, spec.shareText);
            startActivity(Intent.createChooser(send, "Chia sẻ"));
        });
        findViewById(R.id.btnReceipt).setOnClickListener(v ->
                Toast.makeText(this, "Tải biên lai: đang làm", Toast.LENGTH_SHORT).show());

        MaterialButton secondary = findViewById(R.id.btnSecondary);
        MaterialButton primary = findViewById(R.id.btnPrimary);
        secondary.setText(spec.secondaryText);
        secondary.setVisibility(spec.secondaryText.isEmpty() ? View.GONE : View.VISIBLE);
        primary.setText(spec.primaryText);
        secondary.setOnClickListener(v -> act(spec.secondaryAction));
        primary.setOnClickListener(v -> act(spec.primaryAction));
    }

    private void act(int action) {
        if (action == ACTION_HOME) {
            Intent home = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(home);
        } else if (action == ACTION_LOGIN) {
            startActivity(new Intent(this, LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } else if (action == ACTION_RETRY) {
            TransferActivity.open(this, spec.retry);
        }
        finish();
    }
}
