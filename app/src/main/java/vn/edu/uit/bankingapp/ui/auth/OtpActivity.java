package vn.edu.uit.bankingapp.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.security.SecureRandom;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 08: nhập mã OTP 6 số, có đếm ngược gửi lại mã.
 * Chưa có backend nên mã được tạo ngay trong app và hiện ở thanh thông báo nhỏ (bản demo).
 * Sau này backend NodeJS sẽ gửi mã qua email/SMS.
 */
public class OtpActivity extends AppCompatActivity {

    private static final String EXTRA_TARGET = "target";
    private static final String EXTRA_STEPS = "steps";
    private static final String EXTRA_CONTRACT = "contract";
    private static final String EXTRA_TOP = "top";
    private static final String EXTRA_SUB = "sub";
    private static final int RESEND_SECONDS = 60;
    private static final int MAX_WRONG = 5;

    /** target: email hoặc số điện thoại nhận mã. */
    public static Intent intent(Context c, String target) {
        return new Intent(c, OtpActivity.class).putExtra(EXTRA_TARGET, target);
    }

    /** Màn 55: OTP trong luồng đổi mật khẩu, có thanh 3 bước. */
    public static Intent intentSteps(Context c, String phone) {
        return intent(c, phone).putExtra(EXTRA_STEPS, true);
    }

    /** Màn 76: ký hợp đồng tín dụng điện tử bằng OTP. */
    public static Intent intentContract(Context c, String phone) {
        return intent(c, phone).putExtra(EXTRA_CONTRACT, true);
    }

    /** OTP với tiêu đề và lời nhắn riêng; sub có "%s" để chèn số điện thoại đã che (vd. màn 86). */
    public static Intent intentCustom(Context c, String phone, String topTitle, String sub) {
        return intent(c, phone).putExtra(EXTRA_TOP, topTitle).putExtra(EXTRA_SUB, sub);
    }

    private final SecureRandom random = new SecureRandom();
    private String otp;
    private int wrong = 0;
    private CountDownTimer timer;

    private CodePad pad;
    private TextView tvHint;
    private MaterialButton btnConfirm;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_otp);
        root = findViewById(R.id.main);
        Ui.applyInsets(root, findViewById(R.id.topBar), findViewById(R.id.keypad));
        Ui.topBar(this, "Xác thực OTP");

        String target = getIntent().getStringExtra(EXTRA_TARGET);
        if (target == null) target = "";
        boolean isEmail = target.contains("@");

        ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã xác thực");
        ((TextView) findViewById(R.id.tvSub)).setText("Mã OTP gồm 6 số đã gửi tới "
                + (isEmail ? "email" : "số điện thoại") + "\n" + mask(target));
        findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.primary_soft));

        String customTop = getIntent().getStringExtra(EXTRA_TOP);
        if (customTop != null) {
            Ui.topBar(this, customTop);
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
            String d = Ui.digits(target);
            String masked = d.length() == 10 ? d.substring(0, 4) + " ••• " + d.substring(7) : mask(target);
            String sub = getIntent().getStringExtra(EXTRA_SUB);
            ((TextView) findViewById(R.id.tvSub)).setText(sub == null ? masked : String.format(sub, masked));
        }

        if (getIntent().getBooleanExtra(EXTRA_CONTRACT, false)) {
            Ui.topBar(this, "Ký hợp đồng điện tử");
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
            String d = Ui.digits(target);
            String masked = d.length() == 10 ? d.substring(0, 4) + " ••• " + d.substring(7) : mask(target);
            ((TextView) findViewById(R.id.tvSub)).setText("Mã 6 số đã gửi đến " + masked
                    + ". Nhập mã đồng nghĩa với việc bạn ký Hợp đồng tín dụng điện tử.");
            ((android.widget.ImageView) findViewById(R.id.ivIcon)).setImageResource(R.drawable.ic_edit);
            ((MaterialButton) findViewById(R.id.btnConfirm)).setText("Ký hợp đồng");
        }

        if (getIntent().getBooleanExtra(EXTRA_STEPS, false)) {
            Steps.show(root, 2);
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
            String d = Ui.digits(target);
            String masked = d.length() == 10 ? d.substring(0, 4) + " ••• " + d.substring(7) : mask(target);
            ((TextView) findViewById(R.id.tvSub)).setText("Mã gồm 6 số đã gửi đến số điện thoại " + masked
                    + ". Không chia sẻ mã này cho bất kỳ ai.");
        }

        tvHint = findViewById(R.id.tvHint);
        btnConfirm = findViewById(R.id.btnConfirm);
        btnConfirm.setEnabled(false);
        btnConfirm.setOnClickListener(v -> verify());

        pad = new CodePad(findViewById(R.id.codeBoxes), findViewById(R.id.keypad), false,
                code -> btnConfirm.setEnabled(code.length() == CodePad.LENGTH));

        sendCode();
    }

    /** "huyminh@gmail.com" -> "hu***@gmail.com", "0901234567" -> "090****567" */
    private String mask(String s) {
        if (s.contains("@")) {
            int at = s.indexOf('@');
            return s.substring(0, Math.min(2, at)) + "***" + s.substring(at);
        }
        String d = Ui.digits(s);
        if (d.length() < 7) return s;
        return d.substring(0, 3) + "****" + d.substring(d.length() - 3);
    }

    private void sendCode() {
        otp = String.format(Locale.US, "%06d", random.nextInt(1_000_000));
        pad.set("");
        btnConfirm.setEnabled(false);

        // Bản demo: hiện mã như một tin nhắn đến
        ((TextView) findViewById(R.id.tvDemo)).setText("Tin nhắn (demo): mã OTP của bạn là " + otp);
        findViewById(R.id.btnFill).setOnClickListener(v -> {
            pad.set(otp);
            btnConfirm.setEnabled(true);
        });

        startTimer();
    }

    private void startTimer() {
        if (timer != null) timer.cancel();
        tvHint.setOnClickListener(null);
        timer = new CountDownTimer(RESEND_SECONDS * 1000L, 1000) {
            @Override
            public void onTick(long ms) {
                long s = ms / 1000;
                String time = String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
                SpannableString text = new SpannableString("Gửi lại mã sau " + time);
                text.setSpan(new ForegroundColorSpan(Ui.color(OtpActivity.this, R.color.primary)),
                        text.length() - time.length(), text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tvHint.setText(text);
            }

            @Override
            public void onFinish() {
                tvHint.setText("Chưa nhận được mã? Gửi lại mã");
                tvHint.setTextColor(Ui.color(OtpActivity.this, R.color.primary));
                tvHint.setOnClickListener(v -> {
                    tvHint.setTextColor(Ui.color(OtpActivity.this, R.color.text_secondary));
                    sendCode();
                });
            }
        }.start();
    }

    private void verify() {
        if (pad.code().equals(otp)) {
            setResult(RESULT_OK);
            finish();
            return;
        }
        wrong++;
        pad.fail();
        btnConfirm.setEnabled(false);
        if (wrong >= MAX_WRONG) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Nhập sai quá nhiều lần")
                    .setMessage("Vui lòng yêu cầu mã OTP mới.")
                    .setPositiveButton("Gửi mã mới", (d, w) -> {
                        wrong = 0;
                        sendCode();
                    })
                    .setCancelable(false)
                    .show();
        } else {
            Toast.makeText(this, "Mã OTP không đúng, còn " + (MAX_WRONG - wrong) + " lần thử",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (timer != null) timer.cancel();
        super.onDestroy();
    }
}
