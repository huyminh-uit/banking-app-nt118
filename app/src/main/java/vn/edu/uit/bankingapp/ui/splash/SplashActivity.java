package vn.edu.uit.bankingapp.ui.splash;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import vn.edu.uit.bankingapp.ui.auth.LoginActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.onboarding.OnboardingActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;

/**
 * Màn chào hiện logo 1,5 giây khi mở app (khai báo LAUNCHER trong AndroidManifest). Sau đó sang giới thiệu
 * (lần đầu mở app) hoặc Đăng nhập.
 */
public class SplashActivity extends AppCompatActivity {

    /** Hiện logo rồi hẹn 1,5 giây chuyển màn. finish() để bấm Back ở màn sau không quay lại màn chào. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_splash);

        // Chữ giờ, pin trên thanh trạng thái màu trắng (vì nền hồng)
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        // Sau 1,5 giây tự chuyển sang màn tiếp theo
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            // Lần đầu mở app thì xem giới thiệu (màn 02–04), các lần sau vào thẳng Đăng nhập
            boolean seen = AppSettings.get(this, AppSettings.KEY_ONBOARDED, false);
            startActivity(new Intent(this, seen ? LoginActivity.class : OnboardingActivity.class));
            finish();
        }, 1500);
    }
}