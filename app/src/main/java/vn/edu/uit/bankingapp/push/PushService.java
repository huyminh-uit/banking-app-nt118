package vn.edu.uit.bankingapp.push;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

import vn.edu.uit.bankingapp.BankingApp;
import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;
import vn.edu.uit.bankingapp.ui.support.ChatActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;

/**
 * Nhận thông báo đẩy từ Firebase. Cần nhớ 1 điều dễ nhầm:
 * - App đã tắt hoặc đang ẩn: Android TỰ hiện thông báo (vì server gửi kèm phần notification), onMessageReceived
 * bên dưới không chạy.
 * - App đang mở: Android không tự hiện gì, onMessageReceived chạy và mình phải tự quyết định.
 * Khi app đang mở, biến động số dư do BalanceWatcher lo (cập nhật số dư trên màn hình và báo luôn), ở đây chỉ cần
 * gọi checkNow để nó hỏi server ngay thay vì đợi tới lượt. Tin nhắn chat thì tự hiện thông báo, trừ khi đang ở
 * đúng màn chat.
 */
public class PushService extends FirebaseMessagingService {

    /** Firebase cấp token mới cho máy: gửi lại cho server, không thì server vẫn đẩy vào token cũ. */
    @Override
    public void onNewToken(@NonNull String token) {
        Push.send(token);
    }

    /** Chỉ chạy khi app đang mở (xem ghi chú đầu lớp). */
    @Override
    public void onMessageReceived(@NonNull RemoteMessage m) {
        Map<String, String> data = m.getData();
        String type = data == null ? null : data.get("type");
        if (BalanceWatcher.isRunning()) {
            BalanceWatcher.checkNow();
            // Đang ở màn chat thì màn chat tự hiện tin nhắn
            if (!"chat".equals(type) || ChatActivity.isVisible()) return;
        }
        RemoteMessage.Notification n = m.getNotification();
        if (n != null) show(n.getTitle(), n.getBody(), "chat".equals(type));
    }

    /**
     * Tự dựng 1 thông báo. Bấm vào thì mở màn chat (tin nhắn hỗ trợ) hoặc màn chính. Tôn trọng công tắc "Nhận
     * thông báo" trong Cài đặt của app và quyền thông báo của Android 13+.
     * id lấy theo thời gian để các thông báo không đè lên nhau.
     */
    private void show(String title, String body, boolean chat) {
        if (!AppSettings.get(this, AppSettings.KEY_NOTIFY, true)) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Intent open = chat ? new Intent(this, ChatActivity.class) : new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int id = (int) (System.currentTimeMillis() % 100000);
        PendingIntent pi = PendingIntent.getActivity(this, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, BankingApp.CHANNEL_BALANCE)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi);
        try {
            NotificationManagerCompat.from(this).notify(id, b.build());
        } catch (SecurityException ignored) {
            // người dùng vừa thu hồi quyền thông báo
        }
    }
}
