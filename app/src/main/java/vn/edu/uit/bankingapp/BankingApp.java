package vn.edu.uit.bankingapp;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.ApiClient;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;

public class BankingApp extends Application {

    public static final String CHANNEL_BALANCE = "balance";

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.init(this);
        AccountStore.init(this);

        // Kênh thông báo "Biến động số dư"
        NotificationChannel ch = new NotificationChannel(CHANNEL_BALANCE, "Biến động số dư",
                NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Báo ngay khi có tiền vào / ra tài khoản");
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);

        // Đếm số màn đang hiện: app ở tiền cảnh thì theo dõi biến động số dư
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private int started = 0;

            @Override
            public void onActivityStarted(@NonNull Activity a) {
                if (started++ == 0) BalanceWatcher.start(BankingApp.this);
            }

            @Override
            public void onActivityStopped(@NonNull Activity a) {
                if (--started == 0) BalanceWatcher.stop();
            }

            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }
}
