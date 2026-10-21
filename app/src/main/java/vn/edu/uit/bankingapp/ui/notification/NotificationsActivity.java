package vn.edu.uit.bankingapp.ui.notification;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.ui.payment.BillPaymentActivity;
import vn.edu.uit.bankingapp.ui.stats.AiAnalysisActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 19: thông báo. Đã đọc hay chưa được lưu lại trong máy. */
public class NotificationsActivity extends AppCompatActivity {

    private static final int ALL = 0, TX = 1, PROMO = 2, SYSTEM = 3;
    private static final String PREFS = "notifications";
    private static final String KEY_READ = "read";

    /** Một thông báo (dữ liệu mẫu, sau này nhận từ Firebase Cloud Messaging). */
    private static class Notif {
        final String id, group, title, time, body;
        final int type, icon, color, soft;
        final Runnable action;

        Notif(String id, int type, String group, String title, String time, String body,
              int icon, int color, int soft, Runnable action) {
            this.id = id;
            this.type = type;
            this.group = group;
            this.title = title;
            this.time = time;
            this.body = body;
            this.icon = icon;
            this.color = color;
            this.soft = soft;
            this.action = action;
        }
    }

    private final List<Notif> items = new ArrayList<>();
    private Set<String> read;
    private int filter = ALL;
    private LinearLayout sections;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_notifications);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Thông báo");

        sections = findViewById(R.id.sections);
        read = new HashSet<>(prefs().getStringSet(KEY_READ, new HashSet<>()));

        TextView readAll = findViewById(R.id.tvTopAction);
        readAll.setText("Đọc hết");
        readAll.setVisibility(View.VISIBLE);
        readAll.setOnClickListener(v -> {
            for (Notif n : items) read.add(n.id);
            saveRead();
            render();
        });

        Runnable openHistory = () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_HISTORY);
        items.add(new Notif("tx_duy", TX, "Hôm nay", "Biến động số dư", "08:15",
                "+150.000 VND từ PHẠM BẢO DUY. ND: tra tien sach",
                R.drawable.ic_arrow_in, R.color.success, R.color.success_soft, openHistory));
        items.add(new Notif("tx_nhi", TX, "Hôm nay", "Biến động số dư", "10:24",
                "−45.000 VND đến THÁI HOÀNG NHI. ND: tra sua chieu",
                R.drawable.ic_arrow_out, R.color.danger, R.color.danger_soft, openHistory));
        items.add(new Notif("ai_t9", SYSTEM, "Trước đó", "Nhận xét chi tiêu tháng 9", "Hôm qua",
                "AI đã phân tích chi tiêu tháng 9 của bạn. Xem ngay!",
                R.drawable.ic_sparkle, R.color.ai, R.color.ai_soft,
                () -> startActivity(new Intent(this, AiAnalysisActivity.class))));
        items.add(new Notif("bill_t9", TX, "Trước đó", "Hoá đơn điện sắp đến hạn", "Hôm qua",
                "Hoá đơn tháng 9: 412.000 VND, hạn 20/10/2026",
                R.drawable.ic_bill, R.color.warning, R.color.warning_soft,
                () -> startActivity(new Intent(this, BillPaymentActivity.class))));
        items.add(new Notif("ekyc", SYSTEM, "Trước đó", "Xác thực CCCD thành công", "06/10",
                "Hạn mức chuyển tiền đã được nâng lên 500 triệu/ngày",
                R.drawable.ic_shield, R.color.primary, R.color.primary_soft, null));

        ChipGroup chips = findViewById(R.id.chipFilter);
        chips.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            filter = id == R.id.chipTx ? TX : id == R.id.chipPromo ? PROMO : id == R.id.chipSystem ? SYSTEM : ALL;
            render();
        });

        render();
    }

    private void render() {
        sections.removeAllViews();
        String currentGroup = null;
        LinearLayout card = null;

        for (Notif n : items) {
            if (filter != ALL && n.type != filter) continue;
            if (!n.group.equals(currentGroup)) {
                currentGroup = n.group;
                addHeader(n.group);
                View cardView = getLayoutInflater().inflate(R.layout.view_card_list, sections, false);
                sections.addView(cardView);
                card = cardView.findViewById(R.id.list);
            }
            addRow(card, n);
        }

        if (currentGroup == null) {
            TextView empty = new TextView(this);
            empty.setText(filter == PROMO ? "Chưa có ưu đãi nào dành cho bạn" : "Không có thông báo");
            empty.setTextColor(Ui.color(this, R.color.text_secondary));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 48), 0, 0);
            sections.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void addHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Ui.color(this, R.color.text_secondary));
        tv.setPadding(0, Ui.dp(this, 16), 0, 0);
        sections.addView(tv);
    }

    private void addRow(LinearLayout card, Notif n) {
        View row = getLayoutInflater().inflate(R.layout.item_notification, card, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, n.soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(n.icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, n.color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(n.title);
        ((TextView) row.findViewById(R.id.tvTime)).setText(n.time);
        ((TextView) row.findViewById(R.id.tvBody)).setText(n.body);
        row.findViewById(R.id.dotUnread).setVisibility(read.contains(n.id) ? View.GONE : View.VISIBLE);

        row.setOnClickListener(v -> {
            read.add(n.id);
            saveRead();
            render();
            if (n.action != null) n.action.run();
            else Toast.makeText(this, n.body, Toast.LENGTH_SHORT).show();
        });
        card.addView(row);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void saveRead() {
        prefs().edit().putStringSet(KEY_READ, new HashSet<>(read)).apply();
    }
}
