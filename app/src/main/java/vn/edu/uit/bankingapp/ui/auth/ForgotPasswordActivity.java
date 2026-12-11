package vn.edu.uit.bankingapp.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 10: quên mật khẩu → OTP (màn 08) → đặt mật khẩu mới (màn 11).
 * Phải nhập đúng cả SĐT lẫn email đã đăng ký thì server mới gửi mã, để người lạ chỉ biết SĐT không xin được mã.
 */
public class ForgotPasswordActivity extends AppCompatActivity {

    private TextInputLayout tilPhone, tilEmail;
    private TextInputEditText edtPhone, edtEmail;

    private final ActivityResultLauncher<Intent> newPassword = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK) return;
                // Đổi mật khẩu xong thì tạm tắt đăng nhập vân tay (như thông báo trên màn hình)
                AppSettings.set(this, AppSettings.KEY_FINGERPRINT, false);
                Toast.makeText(this, "Đổi mật khẩu thành công. Hãy đăng nhập bằng mật khẩu mới",
                        Toast.LENGTH_LONG).show();
                finish();
            });

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    newPassword.launch(NewPasswordActivity.intent(this, OtpActivity.token(r.getData())));
                }
            });

    /** Điền sẵn SĐT của tài khoản gần nhất trên máy cho đỡ phải gõ. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_forgot_password);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Quên mật khẩu");

        tilPhone = findViewById(R.id.tilPhone);
        tilEmail = findViewById(R.id.tilEmail);
        edtPhone = findViewById(R.id.edtPhone);
        edtEmail = findViewById(R.id.edtEmail);
        String last = TokenStore.lastPhone();
        edtPhone.setText(last == null ? "" : Profile.formatPhone(last));

        findViewById(R.id.btnSend).setOnClickListener(v -> submit());
    }

    /**
     * Kiểm tra định dạng SĐT + email rồi sang màn OTP. Việc 2 thông tin có khớp tài khoản nào không là do server
     * kiểm tra lúc gửi mã.
     */
    private void submit() {
        String phone = Ui.digits(edtPhone.getText());
        String email = edtEmail.getText() == null ? "" : edtEmail.getText().toString().trim();

        boolean phoneOk = phone.length() == 10 && phone.startsWith("0");
        boolean emailOk = Patterns.EMAIL_ADDRESS.matcher(email).matches();
        tilPhone.setError(phoneOk ? null : "Số điện thoại gồm 10 số, bắt đầu bằng 0");
        tilEmail.setError(emailOk ? null : "Email không hợp lệ");
        if (phoneOk && emailOk) otp.launch(OtpActivity.resetPassword(this, email, phone));
    }
}
