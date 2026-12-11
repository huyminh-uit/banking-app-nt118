package vn.edu.uit.bankingapp.ui.notification;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.ui.history.TransactionDetailActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 19: danh sách thông báo lấy từ server, gồm 3 loại: tx (biến động số dư), promo (ưu đãi), system (bảo mật, hồ
 * sơ, nhắc hạn...). Lọc theo loại bằng chip, gom theo ngày.
 * Đây là thông báo TRONG app (lưu trên server, xem lại được). Khác với thông báo đẩy của Android ở PushService,
 * tuy cùng 1 sự kiện server thường tạo cả hai.
 */
public class NotificationsActivity extends AppCompatActivity {

    private static final String ALL = "all";

    private final List<Dto.Notification> items = new ArrayList<>();
    private String filter = ALL;
    private LinearLayout sections;
    private boolean loaded = false;
    private String error;

    /** Gắn nút "Đọc hết" và các chip lọc. Lọc làm trên danh sách đã tải, không gọi lại server. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_notifications);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Thông báo");

        sections = findViewById(R.id.sections);

        TextView readAll = findViewById(R.id.tvTopAction);
        readAll.setText("Đọc hết");
        readAll.setVisibility(View.VISIBLE);
        readAll.setOnClickListener(v -> Api.call(this, Api.get().readAllNotifications(), ok -> {
            for (Dto.Notification n : items) n.read = true;
            AccountStore.setUnread(0);
            render();
        }, Api.toast(this)));

        ChipGroup chips = findViewById(R.id.chipFilter);
        chips.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            filter = id == R.id.chipTx ? "tx" : id == R.id.chipPromo ? "promo" : id == R.id.chipSystem ? "system" : ALL;
            render();
        });

        render();
    }

    /** Tải 100 thông báo mới nhất và cập nhật số chưa đọc cho chấm đỏ ở Trang chủ. */
    @Override
    protected void onResume() {
        super.onResume();
        Api.call(this, Api.get().notifications(100), page -> {
            loaded = true;
            error = null;
            items.clear();
            items.addAll(page.items);
            AccountStore.setUnread(page.unread);
            render();
        }, e -> {
            loaded = true;
            error = e.message;
            render();
        });
    }

    /**
     * Vẽ lại theo bộ lọc, mỗi nhóm ngày là 1 khung. Khi không có gì để hiện thì phân biệt 3 tình huống: đang tải,
     * tải lỗi, hoặc thật sự không có thông báo.
     */
    private void render() {
        sections.removeAllViews();
        String currentGroup = null;
        LinearLayout card = null;

        for (Dto.Notification n : items) {
            if (!ALL.equals(filter) && !filter.equals(n.type)) continue;
            String group = groupOf(n);
            if (!group.equals(currentGroup)) {
                currentGroup = group;
                addHeader(group);
                View cardView = getLayoutInflater().inflate(R.layout.view_card_list, sections, false);
                sections.addView(cardView);
                card = cardView.findViewById(R.id.list);
            }
            addRow(card, n);
        }

        if (currentGroup == null) {
            TextView empty = new TextView(this);
            if (!loaded) empty.setText("Đang tải thông báo…");
            else if (error != null && items.isEmpty()) empty.setText(error);
            else empty.setText("promo".equals(filter) ? "Chưa có ưu đãi nào dành cho bạn" : "Không có thông báo");
            empty.setTextColor(Ui.color(this, R.color.text_secondary));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 48), 0, 0);
            sections.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Giờ tạo thông báo theo giờ Việt Nam. */
    private ZonedDateTime timeOf(Dto.Notification n) {
        try {
            return Instant.parse(n.createdAt).atZone(Transaction.VN);
        } catch (Exception e) {
            return ZonedDateTime.now(Transaction.VN);
        }
    }

    /** "Hôm nay" / "Hôm qua" / "Trước đó" */
    private String groupOf(Dto.Notification n) {
        LocalDate d = timeOf(n).toLocalDate();
        LocalDate today = LocalDate.now(Transaction.VN);
        if (d.equals(today)) return "Hôm nay";
        if (d.equals(today.minusDays(1))) return "Hôm qua";
        return "Trước đó";
    }

    /** Thông báo hôm nay hiện giờ:phút, ngày khác hiện ngày/tháng. */
    private String timeLabel(Dto.Notification n) {
        ZonedDateTime t = timeOf(n);
        LocalDate today = LocalDate.now(Transaction.VN);
        return t.toLocalDate().equals(today) ? t.format(DateTimeFormatter.ofPattern("HH:mm"))
                : t.format(DateTimeFormatter.ofPattern("dd/MM"));
    }

    /** Tiêu đề nhóm ngày. */
    private void addHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Ui.color(this, R.color.text_secondary));
        tv.setPadding(0, Ui.dp(this, 16), 0, 0);
        sections.addView(tv);
    }

    /**
     * 1 dòng thông báo. Biểu tượng chọn theo trường icon server gửi về. Bấm vào: đánh dấu đã đọc (báo server,
     * không chờ kết quả), rồi nếu là biến động số dư thì tải và mở chi tiết giao dịch, còn lại hiện nội dung đầy
     * đủ trong hộp thoại.
     */
    private void addRow(LinearLayout card, Dto.Notification n) {
        int icon, color, soft;
        switch (n.icon == null ? "" : n.icon) {
            case "in": icon = R.drawable.ic_arrow_in; color = R.color.success; soft = R.color.success_soft; break;
            case "out": icon = R.drawable.ic_arrow_out; color = R.color.danger; soft = R.color.danger_soft; break;
            case "bill": icon = R.drawable.ic_bill; color = R.color.warning; soft = R.color.warning_soft; break;
            case "gift": icon = R.drawable.ic_gift; color = R.color.accent; soft = R.color.accent_soft; break;
            case "shield": icon = R.drawable.ic_shield; color = R.color.primary; soft = R.color.primary_soft; break;
            default: icon = R.drawable.ic_info; color = R.color.info; soft = R.color.info_soft;
        }
        View row = getLayoutInflater().inflate(R.layout.item_notification, card, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(n.title);
        ((TextView) row.findViewById(R.id.tvTime)).setText(timeLabel(n));
        ((TextView) row.findViewById(R.id.tvBody)).setText(n.body);
        row.findViewById(R.id.dotUnread).setVisibility(n.read ? View.GONE : View.VISIBLE);

        row.setOnClickListener(v -> {
            if (!n.read) {
                n.read = true;
                Api.fire(Api.get().readNotification(n.id));
                render();
            }
            if (n.txId != null) {
                // Biến động số dư: mở chi tiết giao dịch
                Api.call(this, Api.get().transaction(n.txId),
                        t -> TransactionDetailActivity.open(this, t), Api.toast(this));
            } else {
                new MaterialAlertDialogBuilder(this)
                        .setTitle(n.title)
                        .setMessage(n.body)
                        .setPositiveButton("Đóng", null)
                        .show();
            }
        });
        card.addView(row);
    }
}
