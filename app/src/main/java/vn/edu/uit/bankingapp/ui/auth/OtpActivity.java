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
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import java.util.Locale;

import retrofit2.Call;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiError;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 08: nhập mã OTP 6 số. Backend gửi mã qua email, app gửi mã người dùng nhập lên để kiểm tra.
 * Đúng mã thì trả về verifyToken (đọc bằng {@link #token(Intent)}) cho màn gọi dùng ở bước sau.
 */
public class OtpActivity extends AppCompatActivity {

    private static final String EXTRA_PURPOSE = "purpose";
    private static final String EXTRA_EMAIL = "email";
    private static final String EXTRA_PHONE = "phone";
    private static final String EXTRA_STEPS = "steps";
    private static final String EXTRA_CONTRACT = "contract";
    private static final String EXTRA_TOP = "top";
    private static final String EXTRA_SUB = "sub";
    private static final String EXTRA_TOKEN = "verify_token";

    // ---------- Chưa đăng nhập ----------

    /** Màn 07 → 08: mở tài khoản, mã gửi tới email vừa nhập. */
    public static Intent register(Context c, String email, String phone) {
        return base(c, "register").putExtra(EXTRA_EMAIL, email).putExtra(EXTRA_PHONE, phone);
    }

    /** Màn 10 → 08: quên mật khẩu. */
    public static Intent resetPassword(Context c, String email, String phone) {
        return base(c, "reset_password").putExtra(EXTRA_EMAIL, email).putExtra(EXTRA_PHONE, phone);
    }

    // ---------- Đã đăng nhập (mã gửi tới email của tài khoản) ----------

    /** Màn 55: OTP trong luồng đổi mật khẩu, có thanh 3 bước. */
    public static Intent changePassword(Context c) {
        return base(c, "change_password").putExtra(EXTRA_STEPS, true);
    }

    /** Đổi email: mã gửi tới email MỚI. */
    public static Intent changeEmail(Context c, String newEmail) {
        return base(c, "change_email").putExtra(EXTRA_EMAIL, newEmail);
    }

    public static Intent changePhone(Context c, String newPhone) {
        return base(c, "change_phone").putExtra(EXTRA_PHONE, newPhone);
    }

    /** Màn 76: ký hợp đồng tín dụng điện tử bằng OTP. */
    public static Intent intentContract(Context c) {
        return base(c, "confirm").putExtra(EXTRA_CONTRACT, true);
    }

    /** OTP xác nhận với tiêu đề và lời nhắn riêng; sub có "%s" để chèn email đã che (vd. màn 86). */
    public static Intent intentCustom(Context c, String topTitle, String sub) {
        return base(c, "confirm").putExtra(EXTRA_TOP, topTitle).putExtra(EXTRA_SUB, sub);
    }

    private static Intent base(Context c, String purpose) {
        return new Intent(c, OtpActivity.class).putExtra(EXTRA_PURPOSE, purpose);
    }

    /** verifyToken trả về sau khi nhập đúng mã. */
    @Nullable
    public static String token(@Nullable Intent data) {
        return data == null ? null : data.getStringExtra(EXTRA_TOKEN);
    }

    private String purpose;
    private String otpId;
    private CountDownTimer timer;
    private boolean busy = false;

    private CodePad pad;
    private TextView tvSub, tvHint;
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

        purpose = getIntent().getStringExtra(EXTRA_PURPOSE);
        if (purpose == null) {
            finish();
            return;
        }
        if (savedInstanceState != null) otpId = savedInstanceState.getString("otpId");

        tvSub = findViewById(R.id.tvSub);
        ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã xác thực");
        tvSub.setText("Đang gửi mã OTP…");
        findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.primary_soft));

        String customTop = getIntent().getStringExtra(EXTRA_TOP);
        if (customTop != null) {
            Ui.topBar(this, customTop);
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
        }
        if (getIntent().getBooleanExtra(EXTRA_CONTRACT, false)) {
            Ui.topBar(this, "Ký hợp đồng điện tử");
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
            ((android.widget.ImageView) findViewById(R.id.ivIcon)).setImageResource(R.drawable.ic_edit);
            ((MaterialButton) findViewById(R.id.btnConfirm)).setText("Ký hợp đồng");
        }
        if (getIntent().getBooleanExtra(EXTRA_STEPS, false)) {
            Steps.show(root, 2);
            ((TextView) findViewById(R.id.tvTitle)).setText("Nhập mã OTP");
        }

        tvHint = findViewById(R.id.tvHint);
        btnConfirm = findViewById(R.id.btnConfirm);
        btnConfirm.setEnabled(false);
        btnConfirm.setOnClickListener(v -> verify());

        pad = new CodePad(findViewById(R.id.codeBoxes), findViewById(R.id.keypad), false,
                code -> btnConfirm.setEnabled(code.length() == CodePad.LENGTH && !busy));

        sendCode();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("otpId", otpId);
    }

    /** Gọi đúng API gửi mã theo mục đích. */
    private Call<Dto.OtpSent> sendCall() {
        Dto.OtpReq r = Dto.OtpReq.of(purpose);
        String email = getIntent().getStringExtra(EXTRA_EMAIL);
        String phone = getIntent().getStringExtra(EXTRA_PHONE);
        switch (purpose) {
            case "register":
            case "reset_password":
                r.email = email;
                r.phone = phone;
                return Api.get().sendOtp(r);
            case "change_email":
                r.newEmail = email;
                return Api.get().sendMyOtp(r);
            case "change_phone":
                r.newPhone = phone;
                return Api.get().sendMyOtp(r);
            default:
                return Api.get().sendMyOtp(r);
        }
    }

    private void sendCode() {
        pad.set("");
        btnConfirm.setEnabled(false);
        tvHint.setOnClickListener(null);
        tvHint.setText("Đang gửi mã…");
        Api.call(this, sendCall(), sent -> {
            otpId = sent.otpId;
            showSub(sent.target);
            startTimer(sent.resendIn);
        }, e -> {
            if (e.is("OTP_TOO_SOON") && e.wait != null) {
                // Mã trước vẫn còn hiệu lực: cho nhập mã đó, đợi hết giờ mới gửi lại
                if (otpId != null) {
                    startTimer(e.wait);
                    return;
                }
                startTimer(e.wait);
                tvSub.setText(e.message);
                return;
            }
            showSendError(e);
        });
    }

    private void showSub(String masked) {
        String custom = getIntent().getStringExtra(EXTRA_SUB);
        if (custom != null) {
            tvSub.setText(String.format(custom, "email " + masked));
        } else if (getIntent().getBooleanExtra(EXTRA_CONTRACT, false)) {
            tvSub.setText("Mã 6 số đã gửi đến email " + masked
                    + ". Nhập mã đồng nghĩa với việc bạn ký Hợp đồng tín dụng điện tử.");
        } else if (getIntent().getBooleanExtra(EXTRA_STEPS, false)) {
            tvSub.setText("Mã gồm 6 số đã gửi đến email " + masked + ". Không chia sẻ mã này cho bất kỳ ai.");
        } else {
            tvSub.setText("Mã OTP gồm 6 số đã gửi tới email\n" + masked);
        }
    }

    private void showSendError(ApiError e) {
        tvHint.setText("Gửi lại mã");
        tvHint.setTextColor(Ui.color(this, R.color.primary));
        tvHint.setOnClickListener(v -> sendCode());
        new NoticeDialog(this, R.drawable.ic_mail, R.color.danger, R.color.danger_soft,
                "Không gửi được mã OTP", e.message)
                .negative("Quay lại", this::finish)
                .positive("Thử lại", false, this::sendCode)
                .show();
    }

    private void startTimer(int seconds) {
        if (timer != null) timer.cancel();
        tvHint.setOnClickListener(null);
        tvHint.setTextColor(Ui.color(this, R.color.text_secondary));
        timer = new CountDownTimer(seconds * 1000L, 1000) {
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
                tvHint.setOnClickListener(v -> sendCode());
            }
        }.start();
    }

    private void verify() {
        if (otpId == null || busy) return;
        busy = true;
        btnConfirm.setEnabled(false);
        btnConfirm.setText("Đang kiểm tra…");
        Api.call(this, Api.get().verifyOtp(new Dto.OtpVerifyReq(otpId, pad.code())), r -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_TOKEN, r.verifyToken));
            finish();
        }, e -> {
            busy = false;
            btnConfirm.setText(getIntent().getBooleanExtra(EXTRA_CONTRACT, false) ? "Ký hợp đồng" : "Xác nhận");
            pad.fail();
            if (e.is("OTP_WRONG")) {
                Toast.makeText(this, e.message, Toast.LENGTH_SHORT).show();
            } else if (e.isNetwork()) {
                Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
                btnConfirm.setEnabled(true);
            } else {
                // Hết hạn / sai quá nhiều lần: phải xin mã mới
                otpId = null;
                new NoticeDialog(this, R.drawable.ic_lock, R.color.warning, R.color.warning_soft,
                        "Mã OTP không còn hiệu lực", e.message)
                        .positive("Gửi mã mới", false, this::sendCode)
                        .cancelable(false)
                        .show();
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (timer != null) timer.cancel();
        super.onDestroy();
    }
}
