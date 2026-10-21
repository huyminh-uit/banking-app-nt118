package vn.edu.uit.bankingapp.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 09: tạo mã PIN giao dịch (nhập 2 lần cho khớp).
 * Mở từ "Đổi mã PIN" ở tab Cá nhân thì hỏi PIN hiện tại trước.
 */
public class CreatePinActivity extends AppCompatActivity {

    private static final String EXTRA_CHANGE = "change";

    private static final int STEP_CURRENT = 0, STEP_NEW = 1, STEP_CONFIRM = 2;

    /** Tạo PIN lần đầu (sau khi đăng ký). */
    public static Intent createIntent(Context c) {
        return new Intent(c, CreatePinActivity.class);
    }

    /** Đổi PIN (từ tab Cá nhân). */
    public static void openChange(Context c) {
        c.startActivity(new Intent(c, CreatePinActivity.class).putExtra(EXTRA_CHANGE, true));
    }

    private boolean changeMode;
    private int step;
    private String firstPin = "";

    private CodePad pad;
    private TextView tvTitle, tvSub, tvHint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_create_pin);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.keypad));

        changeMode = getIntent().getBooleanExtra(EXTRA_CHANGE, false);
        Ui.topBar(this, changeMode ? "Đổi mã PIN" : "Tạo mã PIN");

        tvTitle = findViewById(R.id.tvTitle);
        tvSub = findViewById(R.id.tvSub);
        tvHint = findViewById(R.id.tvHint);

        pad = new CodePad(findViewById(R.id.codeBoxes), findViewById(R.id.keypad), true, code -> {
            if (code.length() == CodePad.LENGTH) {
                findViewById(R.id.codeBoxes).postDelayed(() -> onComplete(code), 150);
            }
        });

        showStep(changeMode ? STEP_CURRENT : STEP_NEW);
    }

    private void showStep(int s) {
        step = s;
        pad.set("");
        tvHint.setTextColor(Ui.color(this, R.color.warning));
        tvHint.setBackgroundTintList(Ui.tint(this, R.color.warning_soft));

        if (s == STEP_CURRENT) {
            tvTitle.setText("Nhập mã PIN hiện tại");
            tvSub.setText("Xác nhận đây là bạn trước khi đổi mã PIN.");
            tvHint.setText("Quên mã PIN? Gọi tổng đài 1900 1234");
        } else if (s == STEP_NEW) {
            tvTitle.setText(changeMode ? "Nhập mã PIN mới" : "Tạo mã PIN giao dịch");
            tvSub.setText("Mã PIN gồm 6 số, dùng để xác nhận mỗi lần chuyển tiền. "
                    + "Không chia sẻ mã này cho bất kỳ ai.");
            tvHint.setText("Không dùng số liên tiếp như 123456");
        } else {
            tvTitle.setText("Nhập lại mã PIN");
            tvSub.setText("Nhập lại mã PIN vừa tạo để xác nhận.");
            tvHint.setText("Hai lần nhập phải giống nhau");
        }
    }

    private void onComplete(String code) {
        if (step == STEP_CURRENT) {
            if (code.equals(AppSettings.getPin(this))) showStep(STEP_NEW);
            else error("Mã PIN hiện tại không đúng");

        } else if (step == STEP_NEW) {
            String weak = weakReason(code);
            if (weak != null) {
                error(weak);
            } else {
                firstPin = code;
                showStep(STEP_CONFIRM);
            }

        } else {
            if (!code.equals(firstPin)) {
                error("Mã PIN nhập lại không khớp, hãy tạo lại");
                tvHint.postDelayed(() -> showStep(STEP_NEW), 1200);
                return;
            }
            AppSettings.setPin(this, code);
            Toast.makeText(this, changeMode ? "Đã đổi mã PIN" : "Đã tạo mã PIN", Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        }
    }

    /** Mã yếu: 6 số giống nhau, tăng dần hoặc giảm dần liên tiếp. */
    private String weakReason(String code) {
        boolean same = true, up = true, down = true;
        for (int i = 1; i < code.length(); i++) {
            int prev = code.charAt(i - 1), cur = code.charAt(i);
            if (cur != prev) same = false;
            if (cur != prev + 1) up = false;
            if (cur != prev - 1) down = false;
        }
        if (same) return "Không dùng 6 số giống nhau";
        if (up || down) return "Không dùng số liên tiếp như 123456";
        if (changeMode && code.equals(AppSettings.getPin(this))) return "Mã PIN mới phải khác mã cũ";
        return null;
    }

    private void error(String msg) {
        pad.fail();
        tvHint.setText(msg);
        tvHint.setTextColor(Ui.color(this, R.color.danger));
        tvHint.setBackgroundTintList(Ui.tint(this, R.color.danger_soft));
    }
}
