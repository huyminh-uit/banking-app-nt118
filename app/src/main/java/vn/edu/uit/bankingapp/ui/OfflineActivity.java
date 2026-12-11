package vn.edu.uit.bankingapp.ui;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 45: mất kết nối mạng.
 * MainActivity theo dõi mạng và mở màn này khi mất kết nối; có mạng lại thì tự đóng.
 */
public class OfflineActivity extends AppCompatActivity {

    private static boolean showing = false;

    /** Mở màn mất kết nối (nếu đang chưa mở). */
    public static void show(Context c) {
        if (showing) return;
        showing = true;
        c.startActivity(new Intent(c, OfflineActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    /**
     * Máy có đang có đường ra Internet không (Wi-Fi hoặc 4G). Chỉ kiểm tra kết nối của máy, không kiểm tra server
     * của mình có sống không.
     */
    public static boolean isOnline(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return true;
        Network n = cm.getActiveNetwork();
        NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private ConnectivityManager cm;

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            runOnUiThread(() -> {
                if (!isFinishing() && isOnline(OfflineActivity.this)) {
                    Toast.makeText(OfflineActivity.this, "Đã kết nối lại", Toast.LENGTH_SHORT).show();
                    finish();
                }
            });
        }
    };

    /**
     * Đăng ký nghe mạng: có lại là tự đóng màn. Chặn phím Back: đang mất mạng thì Back đưa app xuống nền chứ không
     * quay lại màn bên dưới.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showing = true;
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_offline);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.content), findViewById(R.id.bottomBar));

        findViewById(R.id.btnRetry).setOnClickListener(v -> retry());

        // Chưa có mạng thì không quay lại màn trước được, chỉ đưa app xuống nền
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                moveTaskToBack(true);
            }
        });

        cm = getSystemService(ConnectivityManager.class);
        if (cm != null) cm.registerDefaultNetworkCallback(callback);
    }

    /** Nút Thử lại: có mạng thì đóng màn, chưa có thì rung biểu tượng Wi-Fi và báo. */
    private void retry() {
        if (isOnline(this)) {
            finish();
            return;
        }
        ObjectAnimator.ofFloat(findViewById(R.id.ivWifi), "translationX", 0, 14, -14, 8, -8, 0)
                .setDuration(400).start();
        Toast.makeText(this, "Vẫn chưa có kết nối mạng", Toast.LENGTH_SHORT).show();
    }

    /** Bỏ cờ đang hiện (để lần mất mạng sau mở lại được) và gỡ nghe mạng. */
    @Override
    protected void onDestroy() {
        showing = false;
        if (cm != null) {
            try {
                cm.unregisterNetworkCallback(callback);
            } catch (IllegalArgumentException ignored) {
                // đã gỡ rồi
            }
        }
        super.onDestroy();
    }
}
