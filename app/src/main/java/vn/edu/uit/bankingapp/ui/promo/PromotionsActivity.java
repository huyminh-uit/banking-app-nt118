package vn.edu.uit.bankingapp.ui.promo;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Ưu đãi đang áp dụng. Nội dung do nhân viên ngân hàng lập và được duyệt trên web nội bộ (GET /promotions
 * chỉ trả về chương trình đã duyệt và còn trong thời hạn).
 */
public class PromotionsActivity extends AppCompatActivity {

    /** Chỉ dựng khung, danh sách tải ở onResume. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_promotions);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Ưu đãi");
    }

    /** Tải danh sách ưu đãi. Lỗi thì hiện câu lỗi ở chỗ dòng "chưa có ưu đãi". */
    @Override
    protected void onResume() {
        super.onResume();
        Api.call(this, Api.get().promotions(), this::render, e -> {
            TextView empty = findViewById(R.id.tvEmpty);
            empty.setVisibility(View.VISIBLE);
            empty.setText(e.message);
        });
    }

    /**
     * Mỗi chương trình 1 thẻ: nhãn loại, tiêu đề, tóm tắt, thời gian áp dụng. Bấm vào xem nội dung đầy đủ.
     */
    private void render(List<Dto.Promotion> items) {
        TextView empty = findViewById(R.id.tvEmpty);
        LinearLayout list = findViewById(R.id.list);
        list.removeAllViews();
        if (items == null || items.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            empty.setText("Hiện chưa có chương trình ưu đãi nào.\nKhi có ưu đãi mới, bạn sẽ nhận được thông báo.");
            return;
        }
        empty.setVisibility(View.GONE);
        for (Dto.Promotion p : items) {
            View card = getLayoutInflater().inflate(R.layout.item_promotion, list, false);
            ((TextView) card.findViewById(R.id.tvTag)).setText(p.categoryName == null ? "Ưu đãi" : p.categoryName.toUpperCase(Ui.VI));
            ((TextView) card.findViewById(R.id.tvTitle)).setText(p.title);
            ((TextView) card.findViewById(R.id.tvSummary)).setText(p.summary);
            ((TextView) card.findViewById(R.id.tvDate)).setText("Áp dụng " + dmy(p.startsOn) + " – " + dmy(p.endsOn));
            card.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                    .setTitle(p.title)
                    .setMessage(p.body + rewardText(p.reward) + "\n\nThời gian áp dụng: " + dmy(p.startsOn) + " – " + dmy(p.endsOn)
                            + "\nMã chương trình: " + p.code)
                    .setPositiveButton("Đóng", null)
                    .show());
            list.addView(card);
        }
    }

    /**
     * Dòng mức hoàn tiền trong hộp chi tiết, ví dụ "Hoàn 5% cho hoá đơn điện, tối đa 50.000 VND mỗi giao dịch, 1 lần
     * mỗi khách hàng". Chương trình không hoàn tiền thì trả chuỗi rỗng.
     */
    private static String rewardText(Dto.PromoReward w) {
        if (w == null) return "";
        String pct = w.percent == Math.floor(w.percent) ? String.valueOf((long) w.percent) : String.valueOf(w.percent).replace('.', ',');
        return "\n\nHoàn " + pct + "% cho " + w.applyToName.toLowerCase(Ui.VI) + ", tối đa " + Format.money(w.maxPerTx)
                + " VND mỗi giao dịch, " + w.perCustomer + " lần mỗi khách hàng. Tiền hoàn được cộng vào tài khoản ngay sau khi thanh toán.";
    }

    /** "2026-12-01" -> "01/12/2026" */
    private static String dmy(String iso) {
        if (iso == null || iso.length() < 10) return "";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }
}
