package vn.edu.uit.bankingapp.ui.account;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.Savings;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 36: danh sách sổ tiết kiệm. */
public class SavingsActivity extends AppCompatActivity {

    private static final int[] MONTHS = {1, 3, 6, 12};

    /** Dựng bảng lãi suất 4 cột từ Savings.RATES. Danh sách sổ vẽ ở onResume. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_savings);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Tiết kiệm");

        findViewById(R.id.btnOpen).setOnClickListener(v ->
                startActivity(new Intent(this, OpenSavingsActivity.class)));

        // Bảng lãi suất 4 cột, kỳ hạn dài nhất tô hồng
        LinearLayout rates = findViewById(R.id.rates);
        for (int i = 0; i < MONTHS.length; i++) {
            boolean best = i == MONTHS.length - 1;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);

            TextView rate = new TextView(this);
            rate.setText(String.format(Ui.VI, "%.1f%%", Savings.RATES[i]));
            rate.setTextSize(16);
            rate.setTextColor(Ui.color(this, best ? R.color.primary : R.color.text_primary));
            rate.setTypeface(rate.getTypeface(), android.graphics.Typeface.BOLD);

            TextView term = new TextView(this);
            term.setText(MONTHS[i] + " tháng");
            term.setTextSize(12);
            term.setTextColor(Ui.color(this, R.color.text_muted));

            col.addView(rate);
            col.addView(term);
            rates.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** Vẽ ngay danh sách đang nhớ rồi tải bản mới từ server. */
    @Override
    protected void onResume() {
        super.onResume();
        render(); // hiện ngay danh sách đã có, rồi tải mới (mở sổ / tất toán xong quay lại)
        Api.call(this, Api.get().savings(), list -> {
            Savings.set(list);
            render();
        }, Api.toast(this));
    }

    /**
     * Tổng tiền đang gửi, tổng lãi dự kiến và từng sổ (2 màu xen kẽ cho dễ phân biệt). Thanh tiến độ = số ngày đã
     * gửi / tổng số ngày của kỳ hạn.
     */
    private void render() {
        List<Savings.Book> books = Savings.list(this);
        long total = 0, interest = 0;
        for (Savings.Book b : books) {
            total += b.amount;
            interest += b.interest();
        }
        ((TextView) findViewById(R.id.tvTotal)).setText(Format.money(total));
        ((TextView) findViewById(R.id.tvInterest)).setText("↗  Lãi dự kiến +" + Format.money(interest) + " VND");
        ((TextView) findViewById(R.id.tvBooksLabel)).setText("SỔ ĐANG GỬI (" + books.size() + ")");
        findViewById(R.id.tvNoBooks).setVisibility(books.isEmpty() ? View.VISIBLE : View.GONE);

        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);
        int[][] palette = {{R.color.teal, R.color.teal_soft}, {R.color.info, R.color.info_soft}};
        LinearLayout list = findViewById(R.id.books);
        list.removeAllViews();
        for (int i = 0; i < books.size(); i++) {
            Savings.Book b = books.get(i);
            int[] colors = palette[i % palette.length];
            View card = getLayoutInflater().inflate(R.layout.item_savings_book, list, false);

            card.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, colors[1]));
            ImageViewCompat.setImageTintList(card.findViewById(R.id.ivIcon), Ui.tint(this, colors[0]));
            ((TextView) card.findViewById(R.id.tvName)).setText(b.name());
            ((TextView) card.findViewById(R.id.tvSub)).setText(
                    b.code + " · " + String.format(Ui.VI, "%.1f%%/năm", b.rate));
            ((TextView) card.findViewById(R.id.tvAmount)).setText(Format.money(b.amount) + " VND");
            ((TextView) card.findViewById(R.id.tvMaturity)).setText("Đáo hạn " + df.format(b.maturityAt()));

            LinearProgressIndicator progress = card.findViewById(R.id.progress);
            progress.setIndicatorColor(Ui.color(this, colors[0]));
            progress.setProgress(Math.min(100, b.daysPassed() * 100 / b.daysTotal()));

            card.setOnClickListener(v -> SavingsDetailActivity.open(this, b.code));
            list.addView(card);
        }
    }
}
