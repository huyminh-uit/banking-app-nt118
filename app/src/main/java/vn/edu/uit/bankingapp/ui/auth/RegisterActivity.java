package vn.edu.uit.bankingapp.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiClient;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;
import vn.edu.uit.bankingapp.ui.ekyc.EkycGuideActivity;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 07: mở tài khoản. Bước 1 thông tin → bước 2 OTP (màn 08) → bước 3 tạo PIN (màn 09). */
public class RegisterActivity extends AppCompatActivity {

    private TextInputLayout tilName, tilPhone, tilEmail, tilPassword, tilConfirm;
    private TextInputEditText edtName, edtPhone, edtEmail, edtPassword, edtConfirm;
    private MaterialCheckBox cbTerms;

    private String verifyToken;   // nhận được sau khi nhập đúng OTP

    // Bước 3: tạo PIN xong thì gửi hồ sơ lên backend để mở tài khoản
    private final ActivityResultLauncher<Intent> createPin = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) submitRegister(CreatePinActivity.pin(r.getData()));
            });

    // Bước 2: OTP đúng thì sang tạo PIN
    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK) return;
                verifyToken = OtpActivity.token(r.getData());
                createPin.launch(CreatePinActivity.createIntent(this));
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
        if (savedInstanceState != null) verifyToken = savedInstanceState.getString("verifyToken");

        findViewById(R.id.btnContinue).setOnClickListener(v -> submit());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("verifyToken", verifyToken);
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
        otp.launch(OtpActivity.register(this, email, phone));
    }

    private void submitRegister(String pin) {
        if (verifyToken == null || pin == null) return;
        Dto.RegisterReq req = new Dto.RegisterReq();
        req.verifyToken = verifyToken;
        req.fullName = text(edtName);
        req.phone = Ui.digits(text(edtPhone));
        req.email = text(edtEmail);
        req.password = edtPassword.getText() == null ? "" : edtPassword.getText().toString();
        req.pin = pin;
        req.deviceName = ApiClient.deviceName();

        View btn = findViewById(R.id.btnContinue);
        btn.setEnabled(false);
        Api.call(this, Api.get().register(req), s -> {
            TokenStore.save(s.accessToken, s.refreshToken);
            TokenStore.remember(s.user.phone, s.user.fullName);
            AccountStore.save(s.user, s.account);
            BalanceWatcher.reset(this);
            showDone(s);
        }, e -> {
            btn.setEnabled(true);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa mở được tài khoản")
                    .setMessage(e.message)
                    .setPositiveButton("Đã hiểu", null)
                    .show();
        });
    }

    private boolean check(TextInputLayout til, boolean valid, String error) {
        til.setError(valid ? null : error);
        return valid;
    }

    private void showDone(Dto.Session s) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Mở tài khoản thành công")
                .setMessage("Số tài khoản của bạn: " + AccountStore.accountDisplay()
                        + "\nSố dư: " + Format.money(s.account.balance) + " VND"
                        + "\n\nXác thực CCCD (eKYC) để nâng hạn mức chuyển tiền từ 5 triệu lên 200 triệu/ngày. "
                        + "Chỉ mất khoảng 2 phút.")
                .setNegativeButton("Để sau", (d, w) -> openMain(false))
                .setPositiveButton("Xác thực ngay", (d, w) -> openMain(true))
                .setCancelable(false)
                .show();
    }

    private void openMain(boolean ekyc) {
        Intent main = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if (ekyc) {
            startActivities(new Intent[]{main, new Intent(this, EkycGuideActivity.class)});
        } else {
            startActivity(main);
        }
        finish();
    }
}
