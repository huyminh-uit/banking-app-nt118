package vn.edu.uit.bankingapp.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.ekyc.EkycGuideActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 07: mở tài khoản. Bước 1 thông tin → bước 2 OTP (màn 08) → bước 3 tạo PIN (màn 09). */
public class RegisterActivity extends AppCompatActivity {

    private TextInputLayout tilName, tilPhone, tilEmail, tilPassword, tilConfirm;
    private TextInputEditText edtName, edtPhone, edtEmail, edtPassword, edtConfirm;
    private MaterialCheckBox cbTerms;

    // Bước 3: tạo PIN xong thì báo thành công
    private final ActivityResultLauncher<Intent> createPin = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) showDone();
            });

    // Bước 2: OTP đúng thì sang tạo PIN
    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) createPin.launch(CreatePinActivity.createIntent(this));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_register);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Mở tài khoản");

        tilName = findViewById(R.id.tilName);
        tilPhone = findViewById(R.id.tilPhone);
        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        tilConfirm = findViewById(R.id.tilConfirm);
        edtName = findViewById(R.id.edtName);
        edtPhone = findViewById(R.id.edtPhone);
        edtEmail = findViewById(R.id.edtEmail);
        edtPassword = findViewById(R.id.edtPassword);
        edtConfirm = findViewById(R.id.edtConfirm);
        cbTerms = findViewById(R.id.cbTerms);

        findViewById(R.id.btnContinue).setOnClickListener(v -> submit());
    }

    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void submit() {
        String name = text(edtName);
        String phone = Ui.digits(text(edtPhone));
        String email = text(edtEmail);
        String password = edtPassword.getText() == null ? "" : edtPassword.getText().toString();
        String confirm = edtConfirm.getText() == null ? "" : edtConfirm.getText().toString();

        boolean ok = true;
        ok &= check(tilName, name.split("\\s+").length >= 2, "Nhập đầy đủ họ và tên");
        ok &= check(tilPhone, phone.length() == 10 && phone.startsWith("0"), "Số điện thoại gồm 10 số, bắt đầu bằng 0");
        ok &= check(tilEmail, Patterns.EMAIL_ADDRESS.matcher(email).matches(), "Email không hợp lệ");
        ok &= check(tilPassword, password.length() >= 8 && password.matches(".*[A-Za-z].*")
                && password.matches(".*\\d.*"), "Ít nhất 8 ký tự, có cả chữ và số");
        ok &= check(tilConfirm, !confirm.isEmpty() && confirm.equals(password), "Mật khẩu nhập lại không khớp");
        if (!ok) return;

        if (!cbTerms.isChecked()) {
            Toast.makeText(this, "Bạn cần đồng ý với Điều khoản sử dụng", Toast.LENGTH_SHORT).show();
            return;
        }
        otp.launch(OtpActivity.intent(this, email));
    }

    private boolean check(TextInputLayout til, boolean valid, String error) {
        til.setError(valid ? null : error);
        return valid;
    }

    private void showDone() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Mở tài khoản thành công")
                .setMessage("Xác thực CCCD (eKYC) để mở khoá hạn mức chuyển tiền đầy đủ. Chỉ mất khoảng 2 phút.")
                .setNegativeButton("Để sau", (d, w) -> {
                    Toast.makeText(this, "Đăng nhập bằng số điện thoại vừa đăng ký", Toast.LENGTH_LONG).show();
                    finish();
                })
                .setPositiveButton("Xác thực ngay", (d, w) -> {
                    startActivity(new Intent(this, EkycGuideActivity.class));
                    finish();
                })
                .setCancelable(false)
                .show();
    }
}
