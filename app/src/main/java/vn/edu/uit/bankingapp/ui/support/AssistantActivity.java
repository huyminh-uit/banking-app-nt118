package vn.edu.uit.bankingapp.ui.support;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.ui.account.SavingsActivity;
import vn.edu.uit.bankingapp.ui.card.MyCardsActivity;
import vn.edu.uit.bankingapp.ui.ekyc.EkycGuideActivity;
import vn.edu.uit.bankingapp.ui.loan.LoansActivity;
import vn.edu.uit.bankingapp.ui.payment.BillPaymentActivity;
import vn.edu.uit.bankingapp.ui.payment.TopUpActivity;
import vn.edu.uit.bankingapp.ui.profile.SecuritySettingsActivity;
import vn.edu.uit.bankingapp.ui.promo.PromotionsActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.ui.wallet.WalletsActivity;
import vn.edu.uit.bankingapp.ui.profile.TransferLimitActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 52: trợ lý AI. Câu hỏi gửi lên máy chủ (POST /assistant/chat); máy chủ dùng mô hình ngôn ngữ cùng số liệu thật của khách
 * để trả lời và gợi ý màn hình cần mở. Trợ lý không tự thực hiện giao dịch.
 */
public class AssistantActivity extends AppCompatActivity {

    private static final String EXTRA_QUESTION = "question";

    /** question khác null thì vào màn là hỏi luôn câu đó (mở từ Trung tâm hỗ trợ). */
    public static void open(Context c, String question) {
        Intent i = new Intent(c, AssistantActivity.class);
        if (question != null) i.putExtra(EXTRA_QUESTION, question);
        c.startActivity(i);
    }

    private final List<Dto.AssistantTurn> history = new ArrayList<>();   // các lượt hỏi đáp gần nhất gửi kèm để trợ lý hiểu ngữ cảnh
    private boolean waiting;
    private ChatUi chat;
    private EditText edtMessage;
    private ChipGroup quick;

    /**
     * Dùng lại layout của màn chat nhân viên, ẩn các nút không dùng (gọi điện, đính kèm, gửi ảnh) và đổi đầu trang
     * sang kiểu trợ lý AI.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        // Đầu trang kiểu trợ lý AI
        findViewById(R.id.avatarBox).setBackgroundTintList(Ui.tint(this, R.color.ai));
        ImageView ivAvatar = findViewById(R.id.ivAvatar);
        ivAvatar.setVisibility(View.VISIBLE);
        ivAvatar.setImageResource(R.drawable.ic_sparkle);
        ImageViewCompat.setImageTintList(ivAvatar, Ui.tint(this, R.color.white));
        findViewById(R.id.dotOnline).setVisibility(View.GONE);
        findViewById(R.id.btnCall).setVisibility(View.GONE);
        findViewById(R.id.btnAttach).setVisibility(View.GONE);
        findViewById(R.id.btnImage).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.tvName)).setText("Trợ lý AI");
        TextView status = findViewById(R.id.tvStatus);
        status.setText("Trả lời tự động · 24/7");
        status.setTextColor(Ui.color(this, R.color.text_muted));
        TextView disclaimer = findViewById(R.id.tvDisclaimer);
        disclaimer.setText("Trợ lý AI có thể nhầm lẫn, hãy kiểm tra lại thông tin quan trọng.");
        disclaimer.setVisibility(View.VISIBLE);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        chat = new ChatUi(this, findViewById(R.id.messages), findViewById(R.id.scroll), null);
        edtMessage = findViewById(R.id.edtMessage);
        edtMessage.setHint("Hỏi trợ lý AI…");
        quick = findViewById(R.id.quickReplies);

        findViewById(R.id.btnSend).setOnClickListener(v -> ask(edtMessage.getText().toString()));
        edtMessage.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND) {
                ask(edtMessage.getText().toString());
                return true;
            }
            return false;
        });

        chat.system("Hôm nay, " + new SimpleDateFormat("dd/MM", Ui.VI).format(new Date()));
        // Báo trước cho khách: nhân viên giám sát của ngân hàng có thể xem lại hội thoại này. Con số 90 ngày phải
        // khớp RETENTION_DAYS trong backend/src/routes/assistant.js
        chat.system("Nội dung trò chuyện được lưu tối đa 90 ngày để ngân hàng kiểm tra chất lượng trả lời.");
        String q = getIntent().getStringExtra(EXTRA_QUESTION);
        if (q != null && !q.isEmpty()) {
            ask(q);
        } else {
            chat.bot("Chào " + firstName() + ", mình là trợ lý AI của Banking App. Mình xem được số dư, hạn mức, hoá đơn, thẻ, "
                    + "khoản vay của bạn để trả lời, nhưng không tự thực hiện giao dịch. Bạn cần hỗ trợ gì?");
            suggest("Hôm nay mình còn hạn mức bao nhiêu?", "Mình có hoá đơn nào chưa trả?", "Chuyển nhầm tiền thì phải làm sao?");
        }
    }

    /** "VƯƠNG HUY MINH" -> "Minh" */
    private static String firstName() {
        String[] words = AccountStore.ownerName().trim().split("\\s+");
        String w = words[words.length - 1].toLowerCase(Ui.VI);
        return w.isEmpty() ? "bạn" : w.substring(0, 1).toUpperCase(Ui.VI) + w.substring(1);
    }

    /** Gửi câu hỏi lên máy chủ (POST /assistant/chat). Máy chủ gom số liệu của khách rồi hỏi mô hình ngôn ngữ. */
    private void ask(String raw) {
        String q = raw.trim();
        if (q.isEmpty() || waiting) return;
        if (q.length() > 500) {
            Toast.makeText(this, "Câu hỏi tối đa 500 ký tự", Toast.LENGTH_SHORT).show();
            return;
        }
        chat.user(q);
        edtMessage.setText("");
        quick.removeAllViews();
        waiting = true;

        View typing = chat.typing();
        Dto.AssistantReq body = new Dto.AssistantReq(q, new ArrayList<>(history));
        Api.call(this, Api.get().assistantChat(body), r -> {
            waiting = false;
            chat.remove(typing);
            chat.bot(r.answer);
            remember("user", q);
            remember("bot", r.answer);
            showActions(r.actions);
            feedback(r.id);
        }, e -> {
            waiting = false;
            chat.remove(typing);
            chat.bot(e.is("TOO_MANY_QUESTIONS") ? e.message
                    : "Mình chưa trả lời được lúc này (" + e.message + "). Bạn thử lại sau ít phút hoặc gặp nhân viên nhé.");
            chat.actions(new String[]{"Gặp nhân viên", "Gọi tổng đài"}, new Runnable[]{
                    this::meetStaff,
                    () -> Support.call(this)});
        });
    }

    /**
     * Khách muốn gặp người thật. Nếu chỉ mở màn chat thì nhân viên chưa biết gì cho tới khi khách gõ tin đầu tiên,
     * nên gọi POST /chat/handoff trước: server ghi yêu cầu vào hội thoại (kèm câu khách vừa hỏi trợ lý) và web nội
     * bộ hiện số chờ ở mục Hỗ trợ trực tuyến. Gọi lỗi vẫn mở màn chat, khách tự nhắn thì nhân viên vẫn nhận được.
     */
    private void meetStaff() {
        Api.call(this, Api.get().chatHandoff(),
                r -> startActivity(new Intent(this, ChatActivity.class)),
                e -> startActivity(new Intent(this, ChatActivity.class)));
    }

    /**
     * Nhớ lượt hỏi / đáp để gửi kèm câu hỏi sau, giúp trợ lý hiểu câu nối tiếp ("thế còn tháng trước?"). Chỉ giữ
     * 10 lượt gần nhất cho request khỏi phình to.
     */
    private void remember(String role, String text) {
        history.add(new Dto.AssistantTurn(role, text));
        while (history.size() > 10) history.remove(0);
    }

    /** Nút mở nhanh các màn hình trợ lý gợi ý. Chỉ nhận các khoá app biết; khoá lạ thì bỏ qua. */
    private void showActions(List<Dto.AssistantAction> actions) {
        if (actions == null || actions.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        for (Dto.AssistantAction a : actions) {
            Runnable run = screen(a.key);
            if (run == null || a.label == null) continue;
            labels.add(a.label);
            runs.add(run);
        }
        if (!labels.isEmpty()) chat.actions(labels.toArray(new String[0]), runs.toArray(new Runnable[0]));
    }

    /**
     * Server không trả về tên lớp Android mà trả 1 key (transfer, bills, cards...) cho mỗi nút gợi ý. Bảng này đổi
     * key thành việc mở màn tương ứng. Key lạ trả null và nút đó không được hiện.
     * Thêm màn mới cho trợ lý gợi ý thì thêm key ở cả 2 nơi: ở đây và danh sách màn trong
     * backend/src/routes/assistant.js.
     */
    private Runnable screen(String key) {
        switch (key == null ? "" : key) {
            case "transfer": return () -> TransferActivity.open(this, null);
            case "bills": return () -> startActivity(new Intent(this, BillPaymentActivity.class));
            case "topup": return () -> startActivity(new Intent(this, TopUpActivity.class));
            case "savings": return () -> startActivity(new Intent(this, SavingsActivity.class));
            case "loans": return () -> LoansActivity.open(this);
            case "cards": return () -> MyCardsActivity.open(this);
            case "limits": return () -> startActivity(new Intent(this, TransferLimitActivity.class));
            case "security": return () -> startActivity(new Intent(this, SecuritySettingsActivity.class));
            case "ekyc": return () -> EkycGuideActivity.start(this);
            case "cases": return () -> CasesActivity.open(this);
            case "history": return () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_HISTORY);
            case "stats": return () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_STATS);
            case "promotions": return () -> startActivity(new Intent(this, PromotionsActivity.class));
            case "wallets": return () -> startActivity(new Intent(this, WalletsActivity.class));
            case "staff": return this::meetStaff;
            case "hotline": return () -> Support.call(this);
            default: return null;
        }
    }

    /** "Câu trả lời có hữu ích không? Có · Không" — đánh giá được gửi về ngân hàng để cải thiện trợ lý. */
    private void feedback(long answerId) {
        chat.system("Câu trả lời có hữu ích không?");
        chat.actions(new String[]{"Có", "Không"}, new Runnable[]{
                () -> rate(answerId, true),
                () -> rate(answerId, false)});
    }

    /**
     * Gửi đánh giá hữu ích / chưa đúng cho 1 câu trả lời. Nhân viên xem các câu bị chê ở trang Giám sát Trợ lý AI
     * trên web nội bộ.
     */
    private void rate(long answerId, boolean helpful) {
        Api.call(this, Api.get().assistantFeedback(new Dto.AssistantFeedback(answerId, helpful)),
                ok -> Toast.makeText(this, helpful ? "Cảm ơn bạn đã đánh giá" : "Cảm ơn bạn, ngân hàng sẽ xem lại câu trả lời này",
                        Toast.LENGTH_SHORT).show(),
                Api.toast(this));
    }

    /** Hiện các câu hỏi gợi ý dạng chip, bấm là hỏi luôn. */
    private void suggest(String... questions) {
        quick.removeAllViews();
        for (String q : questions) {
            Chip chip = new Chip(this);
            chip.setText(q);
            chip.setChipBackgroundColor(Ui.tint(this, R.color.white));
            chip.setChipStrokeColor(Ui.tint(this, R.color.border));
            chip.setChipStrokeWidth(Ui.dp(this, 1));
            chip.setOnClickListener(v -> ask(q));
            quick.addView(chip);
        }
    }
}
