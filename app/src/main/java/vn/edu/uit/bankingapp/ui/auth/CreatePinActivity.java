package vn.edu.uit.bankingapp.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import androidx.annotation.Nullable;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 09: tạo mã PIN giao dịch (nhập 2 lần cho khớp).
 * Lúc mở tài khoản: trả mã PIN về màn Đăng ký để gửi cùng hồ sơ.
 * Mở từ "Đổi mã PIN" ở tab Cá nhân: hỏi PIN hiện tại rồi gọi API đổi PIN.
 */
public class CreatePinActivity extends AppCompatActivity {

    private static final String EXTRA_CHANGE = "change";
    private static final String EXTRA_PIN = "pin";

    private static final int STEP_CURRENT = 0, STEP_NEW = 1, STEP_CONFIRM = 2;

    /** Tạo PIN lần đầu (sau khi đăng ký). */
    public static Intent createIntent(Context c) {
        return new Intent(c, CreatePinActivity.class);
    }

    /** Mã PIN vừa tạo (chế độ tạo lần đầu). */
    @Nullable
    public static String pin(@Nullable Intent data) {
        return data == null ? null : data.getStringExtra(EXTRA_PIN);
    }

    /** Đổi PIN (từ tab Cá nhân). */
    public static void openChange(Context c) {
        c.startActivity(new Intent(c, CreatePinActivity.class).putExtra(EXTRA_CHANGE, true));
    }

    /** true = đang đổi PIN (có thêm bước nhập PIN hiện tại), false = tạo PIN lần đầu. */
    private boolean changeMode;
    private int step;
    private String currentPin = "";
    private String firstPin = "";

    private CodePad pad;
    private TextView tvTitle, tvSub, tvHint;

    /**
     * Nhập đủ 6 số là tự xử lý, không có nút Xác nhận. Trễ 150ms để người dùng kịp thấy chấm thứ 6 hiện lên rồi
     * mới chuyển bước.
     */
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

    /** Chuyển bước: xoá mã đang nhập, đổi tiêu đề và dòng nhắc theo bước. */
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

    /**
     * Vừa nhập đủ 6 số, xử lý theo bước đang đứng:
     * - PIN hiện tại: hỏi server (POST /me/pin/verify). Sai 3 lần server khoá giao dịch 30 phút.
     * - PIN mới: chặn mã dễ đoán ngay trên máy.
     * - Nhập lại: phải khớp lần 1. Tạo lần đầu thì trả PIN về màn Đăng ký, còn đổi PIN thì gọi API đổi. Server vẫn
     * kiểm tra lại PIN cũ ở API đổi, nên nếu bị báo sai ở đây thì quay về bước đầu.
     */
    private void onComplete(String code) {
        if (step == STEP_CURRENT) {
            // Kiểm tra mã hiện tại với backend (sai 3 lần sẽ bị khoá giao dịch 30 phút)
            Api.call(this, Api.get().verifyPin(new Dto.PinReq(code)), t -> {
                currentPin = code;
                showStep(STEP_NEW);
            }, e -> {
                if (e.is("PIN_LOCKED")) locked(e.message);
                else error(e.message);
            });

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
            if (!changeMode) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_PIN, code));
                finish();
                return;
            }
            Api.call(this, Api.get().changePin(new Dto.ChangePinReq(currentPin, code)), ok -> {
                Toast.makeText(this, "Đã đổi mã PIN", Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                finish();
            }, e -> {
                if (e.is("PIN_LOCKED")) {
                    locked(e.message);
                } else if (e.is("PIN_WRONG") || e.is("PIN_REQUIRED")) {
                    showStep(STEP_CURRENT);
                    error(e.message);
                } else {
                    showStep(STEP_NEW);
                    error(e.message);
                }
            });
        }
    }

    /** PIN bị khoá tạm: báo rồi đóng màn, không cho thử tiếp. */
    private void locked(String message) {
        new NoticeDialog(this, R.drawable.ic_lock, R.color.danger, R.color.danger_soft,
                "Tạm khoá mã PIN", message)
                .positive("Đã hiểu", false, this::finish)
                .cancelable(false)
                .show();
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
        if (changeMode && code.equals(currentPin)) return "Mã PIN mới phải khác mã cũ";
        return null;
    }

    /** Rung ô nhập, xoá mã và đổi dòng nhắc sang màu đỏ. */
    private void error(String msg) {
        pad.fail();
        tvHint.setText(msg);
        tvHint.setTextColor(Ui.color(this, R.color.danger));
        tvHint.setBackgroundTintList(Ui.tint(this, R.color.danger_soft));
    }
}
