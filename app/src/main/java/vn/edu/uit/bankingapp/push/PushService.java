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
 * Nhận thông báo đẩy từ Firebase.
 * App đã tắt / ở nền: Android tự hiện thông báo (kênh "Biến động số dư"), hàm dưới không chạy.
 * App đang mở: hàm dưới chạy — tự hiện thông báo chat, còn biến động số dư thì để BalanceWatcher cập nhật ngay.
 */
public class PushService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        Push.send(token);
    }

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
