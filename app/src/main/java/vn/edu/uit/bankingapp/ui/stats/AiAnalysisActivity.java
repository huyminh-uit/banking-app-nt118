package vn.edu.uit.bankingapp.ui.stats;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.chip.Chip;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Format;

public class AiAnalysisActivity extends AppCompatActivity {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final long SPENT = 1_845_000;
    private static final long BUDGET = 2_500_000;
    private static final int TODAY = 15, DAYS_IN_MONTH = 31;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private NestedScrollView scroll;
    private LinearLayout chatList;
    private EditText edtAsk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ai_analysis);

        // Thanh trên tránh status bar, ô nhập đẩy lên khi bàn phím mở
        View topBar = findViewById(R.id.topBar);
        View bottomBar = findViewById(R.id.bottomBar);
        int baseBottom = bottomBar.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            topBar.setPadding(0, bars.top, 0, 0);
            bottomBar.setPadding(bottomBar.getPaddingLeft(), bottomBar.getPaddingTop(),
                    bottomBar.getPaddingRight(), baseBottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        scroll = findViewById(R.id.scroll);
        chatList = findViewById(R.id.chatList);
        edtAsk = findViewById(R.id.edtAsk);

        // ----- Thẻ ngân sách -----
        int percent = Math.round(SPENT * 100f / BUDGET);
        ((TextView) findViewById(R.id.tvPeriod)).setText("Tháng 10/2026 · cập nhật " + TODAY + "/10");
        ((TextView) findViewById(R.id.tvSpent)).setText(
                "Đã chi " + Format.money(SPENT) + " / ngân sách " + Format.money(BUDGET) + " VND");
        ((TextView) findViewById(R.id.tvBudgetNote)).setText(
                percent + "% ngân sách · còn " + (DAYS_IN_MONTH - TODAY) + " ngày");
        LinearProgressIndicator progress = findViewById(R.id.progressBudget);
        progress.setProgressCompat(percent, true);

        // ----- Nhận xét chính -----
        LinearLayout insights = findViewById(R.id.insights);
        addInsight(insights, R.drawable.ic_trend, R.color.warning, R.color.warning_soft,
                "Ăn uống tăng 18%", "Chủ yếu là trà sữa và đồ ăn giao tận nơi (9 giao dịch).");
        addInsight(insights, R.drawable.ic_check, R.color.success, R.color.success_soft,
                "Hoá đơn ổn định", "Tiền điện 412.000 VND, gần bằng tháng trước.");
        addInsight(insights, R.drawable.ic_savings, R.color.teal, R.color.teal_soft,
                "Gợi ý tiết kiệm", "Chuyển 500.000 VND vào sổ tiết kiệm 3 tháng (4,5%/năm).");

        // ----- Hỏi AI -----
        Chip q1 = findViewById(R.id.chipQ1);
        Chip q2 = findViewById(R.id.chipQ2);
        q1.setOnClickListener(v -> send(q1.getText().toString()));
        q2.setOnClickListener(v -> send(q2.getText().toString()));

        findViewById(R.id.btnSend).setOnClickListener(v -> send(edtAsk.getText().toString()));
        edtAsk.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                send(edtAsk.getText().toString());
                return true;
            }
            return false;
        });

        findViewById(R.id.btnMic).setOnClickListener(v ->
                Toast.makeText(this, "Hỏi bằng giọng nói: đang làm", Toast.LENGTH_SHORT).show());
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
    }

    private void addInsight(LinearLayout parent, int icon, int color, int soft, String title, String desc) {
        View row = getLayoutInflater().inflate(R.layout.item_insight, parent, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(ColorStateList.valueOf(color(soft)));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(color(color)));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvDesc)).setText(desc);
        parent.addView(row);
    }

    private void send(String question) {
        String q = question.trim();
        if (q.isEmpty()) return;

        addBubble(q, true);
        edtAsk.setText("");
        TextView answer = addBubble("AI đang trả lời…", false);
        scrollToBottom();

        // Giả lập thời gian chờ. Sau này thay bằng gọi API backend (Gemini)
        handler.postDelayed(() -> {
            answer.setText(mockAnswer(q));
            scrollToBottom();
        }, 900);
    }

    /** Câu trả lời mẫu theo từ khoá. Sẽ thay bằng Gemini. */
    private String mockAnswer(String q) {
        String s = q.toLowerCase(VI);
        if (s.contains("tháng sau") || s.contains("bao nhiêu"))
            return "6 tháng gần đây bạn chi trung bình khoảng 2,1 triệu/tháng. Tháng 11 nên đặt ngân sách "
                    + "2.000.000 VND: ăn uống 700.000, hoá đơn 450.000, mua sắm 450.000, còn lại để dự phòng.";
        if (s.contains("ăn uống") || s.contains("trà sữa") || s.contains("mẹo"))
            return "Giảm trà sữa còn 2 ly/tuần (bớt khoảng 280.000 VND), tự nấu bữa trưa 3 ngày/tuần "
                    + "và gom đơn giao đồ ăn để được miễn phí ship.";
        if (s.contains("tiết kiệm") || s.contains("sổ"))
            return "Tháng này bạn còn dư " + Format.money(BUDGET - SPENT) + " VND so với ngân sách. "
                    + "Gửi 500.000 VND kỳ hạn 3 tháng (4,5%/năm) sẽ được lãi khoảng 5.600 VND.";
        return "Tháng 10 bạn đã chi " + Format.money(SPENT) + " VND, nhiều nhất là Ăn uống (38%). "
                + "Bạn thử hỏi cụ thể hơn, ví dụ: \"Tháng sau nên chi bao nhiêu?\"";
    }

    private TextView addBubble(String text, boolean fromUser) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setLineSpacing(dp(2), 1f);
        tv.setMaxWidth(dp(280));
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setTextColor(color(fromUser ? R.color.white : R.color.text_primary));

        GradientDrawable bg = new GradientDrawable();
        float r = dp(18), small = dp(4);
        // Góc nhỏ ở phía người nói: phải-dưới (người dùng) hoặc trái-trên (AI)
        bg.setCornerRadii(fromUser
                ? new float[]{r, r, r, r, small, small, r, r}
                : new float[]{small, small, r, r, r, r, r, r});
        bg.setColor(color(fromUser ? R.color.primary : R.color.white));
        tv.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.gravity = fromUser ? Gravity.END : Gravity.START;
        tv.setLayoutParams(lp);

        chatList.addView(tv);
        return tv;
    }

    private void scrollToBottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null); // tránh chạy code khi màn đã đóng
        super.onDestroy();
    }
}