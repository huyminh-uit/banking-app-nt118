package vn.edu.uit.bankingapp;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;


import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.push.Push;
import vn.edu.uit.bankingapp.ui.OfflineActivity;
import vn.edu.uit.bankingapp.ui.Session;
import vn.edu.uit.bankingapp.ui.home.HomeFragment;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;
import vn.edu.uit.bankingapp.ui.qr.ScanQrActivity;

import vn.edu.uit.bankingapp.ui.history.HistoryFragment;
import vn.edu.uit.bankingapp.ui.profile.ProfileFragment;
import vn.edu.uit.bankingapp.ui.stats.StatsFragment;

/**
 * Màn chính sau khi đăng nhập: thanh 4 tab bên dưới (Trang chủ, Lịch sử, Thống kê, Cá nhân) và nút QR ở giữa. Mỗi
 * tab là 1 Fragment thay vào fragment_container.
 * Màn này sống suốt lúc đang đăng nhập nên các việc "chạy nền" cũng gắn ở đây: đếm 5 phút hết phiên, đăng ký nhận
 * thông báo đẩy, theo dõi mất mạng.
 */
public class MainActivity extends AppCompatActivity {

    private BottomNavigationView nav;
    private ConnectivityManager cm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Màn 45: mất mạng hơn 1,5 giây thì mở màn "Mất kết nối" (bỏ qua lúc chuyển Wi-Fi ↔ 4G)
    private final Runnable checkOffline = () -> {
        if (!OfflineActivity.isOnline(this)) OfflineActivity.show(this);
    };
    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onLost(@NonNull Network network) {
            handler.removeCallbacks(checkOffline);
            handler.postDelayed(checkOffline, 1500);
        }
    };

    // Android 13+: xin quyền hiện thông báo biến động số dư
    private final ActivityResultLauncher<String> notifyPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> { });

    /**
     * Kiểm tra đăng nhập trước khi dựng giao diện. App mở lên luôn vào màn này trước (launcher), chưa có phiên thì
     * chuyển sang Đăng nhập và đóng lại ngay.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Chưa đăng nhập (hoặc phiên đã bị thu hồi) thì về màn Đăng nhập
        if (!TokenStore.hasSession()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        // Lấy sẵn danh mục sản phẩm vay để các lối tắt "Tiêu dùng", "Kinh doanh" mở ra đúng lãi suất hiện hành
        Loans.loadProducts(this, () -> { });

        nav = findViewById(R.id.bottom_nav);
        FloatingActionButton fabQr = findViewById(R.id.fab_qr);

        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            // Ô QR ở giữa thanh tab chỉ để giữ chỗ cho nút tròn, bấm vào thì mở quét QR chứ không đổi tab
            // (return false)
            if (id == R.id.nav_qr) {
                openQr();
                return false;
            }
            showFragment(fragmentFor(id));
            return true;
        });

        fabQr.setOnClickListener(v -> openQr());

        // Chỉ chọn tab Trang chủ ở lần mở đầu. Xoay màn hình thì hệ thống tự khôi phục tab đang xem
        if (savedInstanceState == null) {
            nav.setSelectedItemId(R.id.nav_home);
        }

        // Màn 46: 5 phút không thao tác thì hết phiên
        Session.start(this);

        // Gửi FCM token cho backend để nhận thông báo khi đã tắt app
        Push.register(this);

        cm = getSystemService(ConnectivityManager.class);
        if (cm != null) cm.registerDefaultNetworkCallback(networkCallback);
        handler.postDelayed(checkOffline, 1500);

        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    /** Gỡ theo dõi mạng và các lệnh đang hẹn giờ, không thì callback vẫn giữ màn đã đóng trong bộ nhớ. */
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (cm != null) {
            try {
                cm.unregisterNetworkCallback(networkCallback);
            } catch (IllegalArgumentException ignored) {
                // đã gỡ rồi
            }
        }
        // Đăng xuất (xoá các màn) thì dừng đếm giờ; xoay màn hình thì onCreate sẽ chạy lại
        if (isFinishing()) Session.stop();
        super.onDestroy();
    }

    // Cho các màn con gọi để chuyển tab
    public void selectTab(int tabId) {
        nav.setSelectedItemId(tabId);
    }

    /** Tab nào thì Fragment đó. Mỗi lần bấm tab tạo Fragment mới nên dữ liệu luôn được tải lại. */
    private Fragment fragmentFor(int id) {
        if (id == R.id.nav_history) return new HistoryFragment();
        if (id == R.id.nav_stats) return new StatsFragment();
        if (id == R.id.nav_profile) return new ProfileFragment();
        return new HomeFragment();
    }

    /** Thay Fragment đang hiện bằng Fragment của tab vừa chọn. */
    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .commit();
    }

    /** Mở màn quét QR chuyển tiền. */
    private void openQr() {
        startActivity(new Intent(this, ScanQrActivity.class));
    }
}