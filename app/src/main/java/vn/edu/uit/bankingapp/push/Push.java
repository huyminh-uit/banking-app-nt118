package vn.edu.uit.bankingapp.push;

import android.content.Context;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import vn.edu.uit.bankingapp.BuildConfig;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;

/**
 * Thông báo đẩy qua Firebase Cloud Messaging (FCM).
 * Cấu hình Firebase lấy từ app/google-services.json lúc build (xem build.gradle.kts).
 * Chưa có file đó thì app vẫn chạy bình thường, chỉ không nhận được thông báo khi đã tắt app.
 * Đăng xuất thì backend tự xoá token của phiên đó nên máy thôi nhận thông báo.
 */
public final class Push {

    private static final String TAG = "Push";

    private Push() {}

    public static boolean configured() {
        return !BuildConfig.FIREBASE_APP_ID.isEmpty();
    }

    /** Khởi tạo Firebase bằng tay (không dùng plugin google-services). */
    private static boolean init(Context c) {
        if (!configured()) return false;
        try {
            if (FirebaseApp.getApps(c).isEmpty()) {
                FirebaseOptions options = new FirebaseOptions.Builder()
                        .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build();
                FirebaseApp.initializeApp(c.getApplicationContext(), options);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Không khởi tạo được Firebase: " + e.getMessage());
            return false;
        }
    }

    /** Sau khi đăng nhập: lấy FCM token của máy rồi gửi cho backend. */
    public static void register(Context c) {
        if (!TokenStore.hasSession() || !init(c)) return;
        try {
            FirebaseMessaging.getInstance().getToken().addOnSuccessListener(Push::send);
        } catch (Exception e) {
            Log.w(TAG, "Không lấy được FCM token: " + e.getMessage());
        }
    }

    /** Token mới (PushService gọi) hoặc vừa lấy được. */
    static void send(String token) {
        if (token == null || !TokenStore.hasSession()) return;
        Api.call(Api.get().registerDevice(new Dto.DeviceReq(token)), ok -> { }, e -> Log.w(TAG, e.message));
    }
}
