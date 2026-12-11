package vn.edu.uit.bankingapp.ui.stats;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.ArrayList;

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
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.Format;

/**
 * Màn phân tích chi tiêu bằng AI. Có 2 phần độc lập:
 * - Thẻ ngân sách + các nhận xét (GET /insights): server tính từ giao dịch thật của tháng này và các tháng trước.
 * - Hỏi đáp (POST /insights/ask): gõ hoặc nói câu hỏi về chi tiêu, server trả lời. Màn này chỉ hỏi về chi tiêu;
 * hỏi chung về tài khoản, hạn mức, hoá đơn thì dùng Trợ lý AI ở Trung tâm hỗ trợ.
 * Toàn bộ phần "thông minh" nằm ở server, app chỉ gửi câu hỏi và hiện câu trả lời.
 */
public class AiAnalysisActivity extends AppCompatActivity {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");

    private final Handler handler = new Handler(Looper.getMainLooper());

    // Hỏi bằng giọng nói: dùng bộ nhận dạng giọng nói tiếng Việt của Android
    private final ActivityResultLauncher<Intent> voice = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK || r.getData() == null) return;
                ArrayList<String> texts = r.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (texts != null && !texts.isEmpty()) send(texts.get(0));
            });
    private NestedScrollView scroll;
    private LinearLayout chatList;
    private EditText edtAsk;

    /**
     * Tải nhận xét ngay khi vào màn và gắn 4 cách hỏi: 2 câu gợi ý, nút gửi, phím Gửi trên bàn phím, và nút micro
     * (mở bộ nhận dạng giọng nói tiếng Việt của Android, máy không có thì báo).
     */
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

        // ----- Thẻ ngân sách + nhận xét: tính từ giao dịch thật ở backend -----
        ((TextView) findViewById(R.id.tvPeriod)).setText("Đang phân tích…");
        Api.call(this, Api.get().insights(), this::showInsights, e ->
                ((TextView) findViewById(R.id.tvPeriod)).setText(e.message));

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

        findViewById(R.id.btnMic).setOnClickListener(v -> {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Hỏi về chi tiêu của bạn");
            try {
                voice.launch(i);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "Máy chưa cài dịch vụ nhận dạng giọng nói của Google", Toast.LENGTH_LONG).show();
            }
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
    }

    /**
     * Hiện thẻ ngân sách và danh sách nhận xét. Ngân sách do server gợi ý từ mức chi các tháng trước; tài khoản
     * mới chưa có dữ liệu thì budget = 0 và chỉ hiện số đã chi.
     * Mỗi nhận xét có 1 loại (kind) để chọn biểu tượng: check = đang ổn, savings = gợi ý tiết kiệm, còn lại = cảnh
     * báo xu hướng.
     */
    private void showInsights(Dto.Insights d) {
        ((TextView) findViewById(R.id.tvPeriod)).setText("Tháng " + d.month + "/" + d.year + " · cập nhật " + d.today + "/" + d.month);
        LinearProgressIndicator progress = findViewById(R.id.progressBudget);
        if (d.budget > 0) {
            int percent = Math.round(d.spent * 100f / d.budget);
            ((TextView) findViewById(R.id.tvSpent)).setText(
                    "Đã chi " + Format.money(d.spent) + " / ngân sách " + Format.money(d.budget) + " VND");
            ((TextView) findViewById(R.id.tvBudgetNote)).setText(
                    percent + "% ngân sách · còn " + d.daysLeft + " ngày");
            progress.setProgressCompat(Math.min(100, percent), true);
        } else {
            ((TextView) findViewById(R.id.tvSpent)).setText("Đã chi " + Format.money(d.spent) + " VND");
            ((TextView) findViewById(R.id.tvBudgetNote)).setText("Ngân sách sẽ được gợi ý khi có dữ liệu các tháng trước");
            progress.setProgressCompat(0, true);
        }

        LinearLayout insights = findViewById(R.id.insights);
        insights.removeAllViews();
        for (Dto.Insight i : d.items) {
            if ("check".equals(i.kind)) {
                addInsight(insights, R.drawable.ic_check, R.color.success, R.color.success_soft, i.title, i.desc);
            } else if ("savings".equals(i.kind)) {
                addInsight(insights, R.drawable.ic_savings, R.color.teal, R.color.teal_soft, i.title, i.desc);
            } else {
                addInsight(insights, R.drawable.ic_trend, R.color.warning, R.color.warning_soft, i.title, i.desc);
            }
        }
    }

    /** 1 dòng nhận xét. */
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

    /**
     * Gửi câu hỏi: vẽ bong bóng câu hỏi, vẽ sẵn bong bóng "AI đang trả lời…" rồi thay chữ trong đó bằng câu trả
     * lời (hoặc thông báo lỗi) khi server phản hồi.
     */
    private void send(String question) {
        String q = question.trim();
        if (q.isEmpty()) return;

        addBubble(q, true);
        edtAsk.setText("");
        TextView answer = addBubble("AI đang trả lời…", false);
        scrollToBottom();

        Api.call(this, Api.get().ask(new Dto.Question(q)), a -> {
            answer.setText(a.answer);
            scrollToBottom();
        }, e -> {
            answer.setText(e.message);
            scrollToBottom();
        });
    }

    /**
     * Tạo 1 bong bóng chat. Mảng 8 số của setCornerRadii là bán kính 4 góc theo thứ tự trái-trên, phải-trên,
     * phải-dưới, trái-dưới, mỗi góc 2 số.
     */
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

    /** Cuộn xuống cuối sau khi thêm bong bóng. */
    private void scrollToBottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    /** Đổi dp sang pixel. */
    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Huỷ các lệnh đang hẹn. */
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null); // tránh chạy code khi màn đã đóng
        super.onDestroy();
    }
}