package vn.edu.uit.bankingapp.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;

/**
 * Màn 46: tự đăng xuất sau 5 phút không thao tác.
 * Mỗi lần chạm/gõ phím ở bất kỳ màn nào trong app đều tính là có thao tác.
 * MainActivity gọi start() khi đăng nhập xong và stop() khi bị huỷ (đăng xuất).
 */
public final class Session {

    public static final long TIMEOUT_MS = 5 * 60 * 1000L;
    private static final long CHECK_EVERY_MS = 15 * 1000L;

    private static long lastAction;
    private static boolean running;
    private static boolean expired;
    private static Application app;
    private static WeakReference<Activity> top = new WeakReference<>(null);
    private static final Handler handler = new Handler(Looper.getMainLooper());

    private Session() {}

    /**
     * Bắt đầu đếm giờ. MainActivity gọi ngay sau khi đăng nhập xong. Gọi nhiều lần cũng không sao, lần sau bị bỏ
     * qua.
     */
    public static void start(Activity activity) {
        if (running) return;
        running = true;
        expired = false;
        lastAction = SystemClock.elapsedRealtime();
        app = activity.getApplication();
        app.registerActivityLifecycleCallbacks(callbacks);
        top = new WeakReference<>(activity);
        watch(activity);
        handler.postDelayed(check, CHECK_EVERY_MS);
    }

    /** Ngừng đếm (đăng xuất, hoặc đã hiện hộp "hết phiên"). */
    public static void stop() {
        if (!running) return;
        running = false;
        handler.removeCallbacks(check);
        if (app != null) app.unregisterActivityLifecycleCallbacks(callbacks);
        app = null;
    }

    /**
     * Ghi nhận người dùng vừa thao tác, tính lại 5 phút từ đầu. Màn nào có việc chạy lâu mà không chạm (quét mặt,
     * quét QR) có thể tự gọi hàm này.
     */
    public static void touch() {
        lastAction = SystemClock.elapsedRealtime();
    }

    /**
     * Cứ 15 giây kiểm tra 1 lần xem đã quá 5 phút chưa. Dùng elapsedRealtime (đồng hồ đếm từ lúc bật máy) chứ
     * không dùng giờ hệ thống, để người dùng chỉnh giờ điện thoại cũng không lách được.
     * Đã hết hạn mà chưa có màn nào đang hiện (app ở nền) thì giữ cờ expired, lần kiểm tra sau có màn hình mới bật
     * hộp thoại.
     */
    private static final Runnable check = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (!expired && SystemClock.elapsedRealtime() - lastAction >= TIMEOUT_MS) {
                expired = true;
            }
            Activity a = top.get();
            if (expired && a != null && !a.isFinishing()) {
                showExpired(a);
                return;
            }
            handler.postDelayed(this, CHECK_EVERY_MS);
        }
    };

    /**
     * Hộp thoại không tắt được bằng cách bấm ra ngoài; nút duy nhất đưa về màn Đăng nhập và xoá hết các màn phía
     * sau để không bấm Back quay lại được.
     */
    private static void showExpired(Activity a) {
        stop();
        new NoticeDialog(a, R.drawable.ic_lock, R.color.warning, R.color.warning_soft,
                "Phiên đăng nhập đã hết hạn",
                "Để bảo vệ tài khoản, ứng dụng tự đăng xuất sau 5 phút không thao tác.")
                .positive("Đăng nhập lại", false, () -> a.startActivity(new Intent(a, LoginActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)))
                .cancelable(false)
                .show();
    }

    /**
     * Làm sao biết người dùng có chạm màn hình mà không phải sửa từng Activity: mọi cú chạm / phím bấm đều đi qua
     * Window.Callback của màn đó trước, nên ta bọc callback gốc bằng 1 lớp trung gian (Proxy), thấy
     * dispatchTouchEvent hoặc dispatchKeyEvent thì gọi touch() rồi chuyển tiếp nguyên vẹn cho callback gốc.
     * Đã bọc rồi (isProxyClass) thì thôi, vì onResume chạy nhiều lần cho cùng 1 màn.
     */
    private static void watch(Activity a) {
        Window w = a.getWindow();
        Window.Callback original = w.getCallback();
        if (original == null || Proxy.isProxyClass(original.getClass())) return;
        Window.Callback wrapped = (Window.Callback) Proxy.newProxyInstance(
                Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals("dispatchTouchEvent") || name.equals("dispatchKeyEvent")) touch();
                    try {
                        return method.invoke(original, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        w.setCallback(wrapped);
    }

    /**
     * Theo dõi màn nào đang ở trên cùng. Chỉ cần onActivityResumed, các hàm còn lại bắt buộc phải khai báo nên để
     * trống.
     */
    private static final Application.ActivityLifecycleCallbacks callbacks =
            new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityResumed(@NonNull Activity a) {
                    top = new WeakReference<>(a);
                    watch(a);
                    // Quay lại app sau hơn 5 phút ở nền thì báo hết phiên ngay
                    if (SystemClock.elapsedRealtime() - lastAction >= TIMEOUT_MS) {
                        handler.removeCallbacks(check);
                        handler.post(check);
                    }
                }

                @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {}
                @Override public void onActivityStarted(@NonNull Activity a) {}
                @Override public void onActivityPaused(@NonNull Activity a) {}
                @Override public void onActivityStopped(@NonNull Activity a) {}
                @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
                @Override public void onActivityDestroyed(@NonNull Activity a) {}
            };
}
