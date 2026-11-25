package vn.edu.uit.bankingapp.ui.auth;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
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
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.ApiClient;
import vn.edu.uit.bankingapp.data.api.ApiError;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.qr.ScanQrActivity;
import vn.edu.uit.bankingapp.ui.support.Support;
import vn.edu.uit.bankingapp.ui.support.TermsActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;

public class LoginActivity extends AppCompatActivity {

    /** Mở từ ApiClient khi phiên đăng nhập hết hạn / bị thu hồi. */
    public static final String EXTRA_EXPIRED = "expired";

    private TextInputLayout tilPhone, tilPassword;
    private TextInputEditText edtPhone, edtPassword;
    private TextView tvName;
    private View tvSwitchAccount;
    private Button btnLogin;

    // Xin quyền camera cho đăng nhập khuôn mặt
    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) faceLogin();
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
        tvName = findViewById(R.id.tvName);
        tvSwitchAccount = findViewById(R.id.tvSwitchAccount);
        btnLogin = findViewById(R.id.btnLogin);

        btnLogin.setOnClickListener(v -> login());
        showRemembered();

        findViewById(R.id.btnFingerprint).setOnClickListener(v -> loginFingerprint());
        findViewById(R.id.btnFaceId).setOnClickListener(v -> loginFace());
        findViewById(R.id.tvForgot).setOnClickListener(v ->
                startActivity(new Intent(this, ForgotPasswordActivity.class)));
        findViewById(R.id.tvRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        tvSwitchAccount.setOnClickListener(v -> switchAccount());
        findViewById(R.id.linkQr).setOnClickListener(v ->
                startActivity(new Intent(this, ScanQrActivity.class)));
        findViewById(R.id.linkHelp).setOnClickListener(v -> Support.showSheet(this));
        findViewById(R.id.linkTerms).setOnClickListener(v ->
                startActivity(new Intent(this, TermsActivity.class)));

        if (getIntent().getBooleanExtra(EXTRA_EXPIRED, false) && savedInstanceState == null) {
            new NoticeDialog(this, R.drawable.ic_lock, R.color.warning, R.color.warning_soft,
                    "Phiên đăng nhập đã kết thúc",
                    "Tài khoản vừa đăng nhập ở thiết bị khác, đổi mật khẩu hoặc phiên đã hết hạn. "
                            + "Vui lòng đăng nhập lại.")
                    .positive("Đã hiểu", false, null)
                    .show();
        }
    }

    /** Hiện "Xin chào, <tên>" và điền sẵn số điện thoại của người dùng gần nhất trên máy. */
    private void showRemembered() {
        String name = TokenStore.lastName();
        String phone = TokenStore.lastPhone();
        tvName.setText(name != null ? name : "Quý khách");
        edtPhone.setText(phone != null ? Profile.formatPhone(phone) : "");
        tvSwitchAccount.setVisibility(name != null ? View.VISIBLE : View.GONE);
        if (phone != null) edtPassword.requestFocus();
    }

    private void switchAccount() {
        new NoticeDialog(this, R.drawable.ic_users, R.color.primary, R.color.primary_soft,
                "Đăng nhập tài khoản khác?",
                "Máy sẽ quên tài khoản " + TokenStore.lastName() + ". Đăng nhập vân tay / khuôn mặt "
                        + "cần bật lại sau khi đăng nhập tài khoản mới.")
                .negative("Huỷ", null)
                .positive("Đổi tài khoản", false, () -> {
                    if (TokenStore.hasSession()) Api.fire(Api.get().logout("Bearer " + TokenStore.access()));
                    TokenStore.forget();
                    AccountStore.clear();
                    showRemembered();
                    edtPhone.requestFocus();
                })
                .show();
    }

    private void login() {
        String phone = edtPhone.getText() == null ? "" : edtPhone.getText().toString().replaceAll("\\D", "");
        String password = edtPassword.getText() == null ? "" : edtPassword.getText().toString();

        boolean ok = true;
        if (phone.length() < 10) {
            tilPhone.setError("Số điện thoại phải có 10 số");
            ok = false;
        } else {
            tilPhone.setError(null);
        }
        if (password.isEmpty()) {
            tilPassword.setError("Nhập mật khẩu");
            ok = false;
        } else {
            tilPassword.setError(null);
        }
        if (!ok) return;

        setLoading(true);
        Api.call(this, Api.get().login(new Dto.LoginReq(phone, password, ApiClient.deviceName())), session -> {
            setLoading(false);
            onLoggedIn(session);
        }, e -> {
            setLoading(false);
            showLoginError(e);
        });
    }

    private void setLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        btnLogin.setText(loading ? "Đang đăng nhập…" : "Đăng nhập");
    }

    private void onLoggedIn(Dto.Session s) {
        TokenStore.save(s.accessToken, s.refreshToken);
        TokenStore.remember(s.user.phone, s.user.fullName);
        AccountStore.save(s.user, s.account);
        BalanceWatcher.reset(this);
        goMain();
    }

    private void showLoginError(ApiError e) {
        if (e.is("WRONG_CREDENTIALS")) {
            tilPassword.setError(e.message);
        } else if (e.is("LOGIN_LOCKED") || e.is("ACCOUNT_LOCKED")) {
            new NoticeDialog(this, R.drawable.ic_lock, R.color.danger, R.color.danger_soft,
                    "Tạm khoá đăng nhập", e.message)
                    .negative("Đóng", null)
                    .positive("Quên mật khẩu", false,
                            () -> startActivity(new Intent(this, ForgotPasswordActivity.class)))
                    .show();
        } else {
            toast(e.message);
        }
    }

    /**
     * Đăng nhập nhanh sau khi xác thực vân tay / khuôn mặt:
     * dùng refresh token của lần đăng nhập bằng mật khẩu trước đó trên máy này.
     */
    private void quickLogin() {
        String refresh = TokenStore.refresh();
        if (refresh == null) {
            needPassword();
            return;
        }
        setLoading(true);
        Api.call(this, Api.get().refresh(new Dto.RefreshReq(refresh)), s -> {
            TokenStore.save(s.accessToken, s.refreshToken);
            AccountStore.refresh(this, () -> {
                setLoading(false);
                goMain();
            });
        }, e -> {
            setLoading(false);
            if (e.isNetwork()) {
                toast(e.message);
            } else {
                TokenStore.clear();
                needPassword();
            }
        });
    }

    private void faceLogin() {
        String refresh = TokenStore.refresh();
        if (refresh == null) {
            needPassword();
            return;
        }
        FaceLoginSheet.show(this, refresh, new FaceLoginSheet.Listener() {
            @Override
            public void onSession(Dto.Session s) {
                TokenStore.save(s.accessToken, s.refreshToken);
                setLoading(true);
                AccountStore.refresh(LoginActivity.this, () -> {
                    setLoading(false);
                    goMain();
                });
            }

            @Override
            public void onError(ApiError e) {
                if (e.is("SESSION_EXPIRED") || e.is("UNAUTHORIZED")) {
                    TokenStore.clear();
                    needPassword();
                } else {
                    new MaterialAlertDialogBuilder(LoginActivity.this)
                            .setTitle("Đăng nhập bằng khuôn mặt không thành công")
                            .setMessage(e.message)
                            .setNegativeButton("Dùng mật khẩu", (d, w) -> edtPassword.requestFocus())
                            .setPositiveButton("Thử lại", (d, w) -> loginFace())
                            .show();
                }
            }
        });
    }

    private void needPassword() {
        new NoticeDialog(this, R.drawable.ic_lock, R.color.warning, R.color.warning_soft,
                "Cần đăng nhập bằng mật khẩu",
                "Phiên đăng nhập trên máy này đã kết thúc. Đăng nhập bằng mật khẩu một lần "
                        + "để dùng lại vân tay / khuôn mặt.")
                .positive("Đã hiểu", false, () -> edtPassword.requestFocus())
                .show();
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
        if (!TokenStore.hasSession()) {
            needPassword();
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
                        quickLogin();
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
                .setTitle("Đăng nhập " + (TokenStore.lastName() == null ? "Banking App" : TokenStore.lastName()))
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
        if (!TokenStore.hasSession()) {
            needPassword();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            faceLogin();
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