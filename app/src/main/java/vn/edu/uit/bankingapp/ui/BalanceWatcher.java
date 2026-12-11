package vn.edu.uit.bankingapp.ui;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.util.List;

import vn.edu.uit.bankingapp.BankingApp;
import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.utils.AppSettings;

/**
 * Làm cho số dư "tự nhảy" khi có người chuyển tiền tới trong lúc app đang mở.
 * Cách làm: cứ 8 giây hỏi server GET /notifications/since/{id} (id = thông báo mới nhất máy này đã biết). Có thông
 * báo loại "tx" thì tải lại số dư và báo cho màn đang hiển thị vẽ lại; nếu là tiền vào thì hiện thêm thông báo hệ
 * thống "Biến động số dư".
 * Chỉ chạy khi app ở tiền cảnh (BankingApp gọi start / stop). Khi app tắt thì nhận biến động qua thông báo đẩy
 * Firebase (push/PushService), và lúc có push tới mà app đang mở thì PushService gọi checkNow() để khỏi chờ đủ 8
 * giây.
 */
public final class BalanceWatcher {

    /** Màn nào cần vẽ lại khi số dư đổi (Trang chủ, Lịch sử) thì đăng ký qua setListener. */
    public interface Listener {
        void onBalanceChanged();
    }

    private static final long INTERVAL = 8000;
    private static final String PREFS = "watcher";
    private static final String KEY_LAST = "last_notification_id";

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Listener listener;
    private static Context app;
    private static boolean running;

    /** Vòng lặp 8 giây. Chưa đăng nhập thì vẫn lặp nhưng không gọi server. */
    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (TokenStore.hasSession()) check(app);
            handler.postDelayed(this, INTERVAL);
        }
    };

    private BalanceWatcher() {}

    /** App ra tiền cảnh (BankingApp gọi). */
    public static void start(Context c) {
        app = c.getApplicationContext();
        if (running) return;
        running = true;
        handler.post(tick);
    }

    /** App xuống nền: ngừng hỏi để đỡ tốn pin, mạng. */
    public static void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    /** App đang ở tiền cảnh. */
    public static boolean isRunning() {
        return running;
    }

    /** Có thông báo đẩy tới: hỏi backend ngay thay vì đợi lượt sau. */
    public static void checkNow() {
        handler.post(() -> {
            if (running && TokenStore.hasSession()) check(app);
        });
    }

    /** Mỗi lúc chỉ có 1 màn nghe. Gọi ở onResume của Fragment, gỡ bằng clearListener ở onPause. */
    public static void setListener(Listener l) {
        listener = l;
    }

    /** Chỉ gỡ nếu đúng màn đó đang nghe (Trang chủ và Lịch sử đổi tab qua lại không gỡ nhầm của nhau). */
    public static void clearListener(Listener l) {
        if (listener == l) listener = null;
    }

    /** Nơi nhớ id thông báo mới nhất đã biết, để tắt mở app không báo lại thông báo cũ. */
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Đăng nhập xong: coi các thông báo cũ là đã biết, chỉ báo những cái mới từ giờ. */
    public static void reset(Context c) {
        prefs(c).edit().remove(KEY_LAST).apply();
    }

    /**
     * Lần đầu sau khi đăng nhập (chưa có mốc): chỉ lấy id thông báo mới nhất làm mốc, không báo gì. Từ lần sau:
     * hỏi những thông báo có id lớn hơn mốc.
     * Lỗi mạng thì bỏ qua, 8 giây sau hỏi lại.
     */
    private static void check(Context a) {
        long last = prefs(a).getLong(KEY_LAST, -1);
        if (last < 0) {
            Api.call(Api.get().notifications(1), page -> {
                long top = page.items == null || page.items.isEmpty() ? 0 : page.items.get(0).id;
                prefs(a).edit().putLong(KEY_LAST, top).apply();
                AccountStore.setUnread(page.unread);
            }, e -> { });
            return;
        }
        Api.call(Api.get().notificationsSince(last), list -> handle(a, list), e -> { });
    }

    /**
     * Xử lý các thông báo mới: dời mốc lên id lớn nhất, cộng số thông báo chưa đọc (chấm đỏ ở chuông), và nếu có
     * biến động tiền thì gọi AccountStore.refresh() lấy số dư mới rồi mới báo màn hình vẽ lại.
     */
    private static void handle(Context a, List<Dto.Notification> list) {
        if (list == null || list.isEmpty()) return;
        long max = prefs(a).getLong(KEY_LAST, 0);
        boolean money = false;
        for (Dto.Notification n : list) {
            max = Math.max(max, n.id);
            if ("tx".equals(n.type)) {
                money = true;
                // Giao dịch do chính máy này vừa làm thì màn kết quả đã báo rồi, chỉ báo tiền vào
                if ("in".equals(n.icon)) show(a, n);
            }
        }
        prefs(a).edit().putLong(KEY_LAST, max).apply();
        AccountStore.setUnread(AccountStore.unread() + list.size());
        if (money) {
            AccountStore.refresh(() -> {
                if (listener != null) listener.onBalanceChanged();
            });
        } else if (listener != null) {
            listener.onBalanceChanged();
        }
    }

    /**
     * Hiện thông báo hệ thống (thanh trạng thái). Bỏ qua nếu người dùng đã tắt "Thông báo biến động số dư" trong
     * Cài đặt bảo mật hoặc chưa cấp quyền thông báo (Android 13 trở lên phải xin quyền). Bấm vào thông báo thì mở
     * lại MainActivity.
     */
    private static void show(Context c, Dto.Notification n) {
        if (!AppSettings.get(c, AppSettings.KEY_NOTIFY, true)) return;
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, (int) n.id, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, BankingApp.CHANNEL_BALANCE)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(n.title)
                .setContentText(n.body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(n.body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi);
        try {
            NotificationManagerCompat.from(c).notify((int) n.id, b.build());
        } catch (SecurityException ignored) {
            // người dùng vừa thu hồi quyền thông báo
        }
    }
}
