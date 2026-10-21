package vn.edu.uit.bankingapp.ui.auth;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.qr.ScanQrActivity;
import vn.edu.uit.bankingapp.ui.support.LanguageSheet;
import vn.edu.uit.bankingapp.ui.support.Support;
import vn.edu.uit.bankingapp.ui.support.TermsActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;

public class LoginActivity extends AppCompatActivity {

    private TextInputLayout tilPhone, tilPassword;
    private TextInputEditText edtPhone, edtPassword;

    // Xin quyền camera cho đăng nhập khuôn mặt
    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) FaceLoginSheet.show(this, this::goMain);
                else toast("Cần quyền camera để đăng nhập bằng khuôn mặt");
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);

        // Chữ giờ, pin màu trắng vì phần trên nền hồng
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        // Chừa chỗ cho thanh trạng thái (trên) và thanh điều hướng (dưới)
        View header = findViewById(R.id.header);
        View sheet = findViewById(R.id.sheet);
        int pad = dp(16);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            header.setPadding(header.getPaddingLeft(), bars.top + pad,
                    header.getPaddingRight(), header.getPaddingBottom());
            sheet.setPadding(sheet.getPaddingLeft(), sheet.getPaddingTop(),
                    sheet.getPaddingRight(), bars.bottom + pad);
            return insets;
        });

        tilPhone = findViewById(R.id.tilPhone);
        tilPassword = findViewById(R.id.tilPassword);
        edtPhone = findViewById(R.id.edtPhone);
        edtPassword = findViewById(R.id.edtPassword);

        findViewById(R.id.btnLogin).setOnClickListener(v -> login());

        findViewById(R.id.btnFingerprint).setOnClickListener(v -> loginFingerprint());
        findViewById(R.id.btnFaceId).setOnClickListener(v -> loginFace());
        findViewById(R.id.tvForgot).setOnClickListener(v ->
                startActivity(new Intent(this, ForgotPasswordActivity.class)));
        findViewById(R.id.tvRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        findViewById(R.id.tvSwitchAccount).setOnClickListener(v -> toast("Đổi tài khoản"));
        findViewById(R.id.linkQr).setOnClickListener(v ->
                startActivity(new Intent(this, ScanQrActivity.class)));
        findViewById(R.id.linkHelp).setOnClickListener(v -> Support.showSheet(this));
        TextView tvLanguage = findViewById(R.id.tvLanguage);
        tvLanguage.setText(LanguageSheet.currentName(this));
        findViewById(R.id.linkLanguage).setOnClickListener(v -> LanguageSheet.show(this, tvLanguage::setText));
        findViewById(R.id.linkTerms).setOnClickListener(v ->
                startActivity(new Intent(this, TermsActivity.class)));
    }

    private void login() {
        String phone = edtPhone.getText() == null ? "" : edtPhone.getText().toString().replace(" ", "");
        String password = edtPassword.getText() == null ? "" : edtPassword.getText().toString();

        boolean ok = true;
        if (phone.length() < 10) {
            tilPhone.setError("Số điện thoại phải có 10 số");
            ok = false;
        } else {
            tilPhone.setError(null);
        }
        if (password.length() < 6) {
            tilPassword.setError("Mật khẩu phải có ít nhất 6 ký tự");
            ok = false;
        } else {
            tilPassword.setError(null);
        }
        if (!ok) return;

        // Đã đổi mật khẩu trên máy này thì phải nhập đúng mật khẩu mới
        if (!AppSettings.checkPassword(this, password)) {
            tilPassword.setError("Mật khẩu không đúng");
            return;
        }

        // Tạm thời chưa gọi API: đúng định dạng thì vào màn chính
        goMain();
    }

    private void goMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    /** Màn 06: đăng nhập vân tay bằng BiometricPrompt của Android. */
    private void loginFingerprint() {
        if (!AppSettings.get(this, AppSettings.KEY_FINGERPRINT, true)) {
            showDisabled("vân tay");
            return;
        }

        int can = BiometricManager.from(this)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        if (can == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Máy chưa cài vân tay")
                    .setMessage("Vào Cài đặt của điện thoại → Bảo mật để thêm vân tay, rồi thử lại.")
                    .setNegativeButton("Dùng mật khẩu", null)
                    .setPositiveButton("Mở Cài đặt", (d, w) ->
                            startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)))
                    .show();
            return;
        }
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            toast("Máy này không hỗ trợ đăng nhập vân tay");
            return;
        }

        BiometricPrompt prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        goMain();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence msg) {
                        if (code != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                                && code != BiometricPrompt.ERROR_USER_CANCELED) {
                            toast(msg.toString());
                        }
                    }
                });
        prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Đăng nhập Banking App")
                .setSubtitle("Chạm vào cảm biến vân tay")
                .setNegativeButtonText("Dùng mật khẩu")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build());
    }

    /** Màn 92: đăng nhập bằng khuôn mặt. */
    private void loginFace() {
        if (!AppSettings.get(this, AppSettings.KEY_FACE_ID, true)) {
            showDisabled("khuôn mặt");
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            FaceLoginSheet.show(this, this::goMain);
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void showDisabled(String what) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Đăng nhập bằng " + what + " đang tắt")
                .setMessage("Đăng nhập bằng mật khẩu, rồi bật lại trong Cá nhân → Bảo mật & cài đặt.")
                .setPositiveButton("Đã hiểu", null)
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}