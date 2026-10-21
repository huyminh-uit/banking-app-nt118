package vn.edu.uit.bankingapp.ui.support;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.util.Date;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.profile.TransferLimitActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 52: trợ lý AI trả lời câu hỏi thường gặp.
 * Hiện trả lời theo bộ câu hỏi soạn sẵn; sau này gọi Gemini qua backend.
 */
public class AssistantActivity extends AppCompatActivity {

    private static final String EXTRA_QUESTION = "question";

    public static void open(Context c, String question) {
        Intent i = new Intent(c, AssistantActivity.class);
        if (question != null) i.putExtra(EXTRA_QUESTION, question);
        c.startActivity(i);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ChatUi chat;
    private EditText edtMessage;
    private ChipGroup quick;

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
        String q = getIntent().getStringExtra(EXTRA_QUESTION);
        if (q != null && !q.isEmpty()) {
            ask(q);
        } else {
            chat.bot("Chào Minh, mình là trợ lý AI của Banking App. Bạn cần hỗ trợ gì?");
            suggest("Chuyển nhầm tiền thì phải làm sao?", "Chuyển tiền có mất phí không?");
        }
    }

    private void ask(String raw) {
        String q = raw.trim();
        if (q.isEmpty()) return;
        chat.user(q);
        edtMessage.setText("");
        quick.removeAllViews();

        View typing = chat.typing();
        handler.postDelayed(() -> {
            chat.remove(typing);
            answer(Ui.norm(q));
        }, 1000);
    }

    /** Bộ câu trả lời soạn sẵn theo từ khoá. */
    private void answer(String s) {
        if (s.contains("nham")) {
            chat.bot("Bạn làm theo 3 bước sau nhé:\n"
                    + "1. Vào Lịch sử giao dịch, chọn giao dịch bị chuyển nhầm.\n"
                    + "2. Gọi tổng đài hoặc chat với nhân viên để yêu cầu tra soát và ghi lý do.\n"
                    + "3. Ngân hàng sẽ liên hệ ngân hàng người nhận để đề nghị hoàn tiền, thường trong 3–5 ngày làm việc.\n\n"
                    + "Lưu ý: tiền chỉ được hoàn khi người nhận đồng ý.");
            chat.bot("Bạn có muốn gặp nhân viên để được hỗ trợ ngay không?");
            chat.actions(new String[]{"Gặp nhân viên", "Gọi tổng đài"}, new Runnable[]{
                    () -> startActivity(new Intent(this, ChatActivity.class)),
                    () -> Support.call(this)});
            feedback();
            suggest("Tra soát mất bao lâu?", "Có mất phí không?");
        } else if (s.contains("tra soat") || s.contains("bao lau")) {
            chat.bot("Yêu cầu tra soát thường được xử lý trong 3–5 ngày làm việc. Kết quả sẽ được gửi về mục "
                    + "Thông báo trong app và qua email của bạn.");
            feedback();
        } else if (s.contains("phi")) {
            chat.bot("Chuyển tiền trong Banking App và chuyển nhanh liên ngân hàng qua Napas 247 đều miễn phí. "
                    + "Thanh toán hoá đơn và nạp điện thoại cũng không mất phí.");
            feedback();
        } else if (s.contains("han muc")) {
            chat.bot("Bạn vào Cá nhân → Hạn mức chuyển tiền để đổi hạn mức mỗi ngày (tối đa 500 triệu). "
                    + "Giao dịch trên 10 triệu cần xác thực khuôn mặt theo quy định của Ngân hàng Nhà nước.");
            chat.actions(new String[]{"Mở hạn mức"}, new Runnable[]{
                    () -> startActivity(new Intent(this, TransferLimitActivity.class))});
            feedback();
        } else if (s.contains("pin")) {
            chat.bot("Nếu còn nhớ mã cũ: vào Cá nhân → Đổi mã PIN. Nếu quên, bạn gọi tổng đài 1900 1234 để "
                    + "xác thực danh tính và được cấp lại mã PIN.");
            chat.actions(new String[]{"Gọi tổng đài"}, new Runnable[]{() -> Support.call(this)});
            feedback();
        } else if (s.contains("mat khau")) {
            chat.bot("Bạn vào Cá nhân → Bảo mật & cài đặt → Đổi mật khẩu. Nếu quên mật khẩu, ở màn đăng nhập "
                    + "bấm \"Quên mật khẩu?\" để đặt lại bằng mã OTP.");
            feedback();
        } else {
            chat.bot("Mình chưa hiểu rõ câu hỏi. Bạn thử hỏi về chuyển nhầm tiền, phí, hạn mức, mã PIN hoặc "
                    + "mật khẩu nhé. Hoặc gặp nhân viên để được hỗ trợ trực tiếp.");
            chat.actions(new String[]{"Gặp nhân viên"}, new Runnable[]{
                    () -> startActivity(new Intent(this, ChatActivity.class))});
        }
    }

    /** "Câu trả lời có hữu ích không? Có · Không" */
    private void feedback() {
        chat.system("Câu trả lời có hữu ích không?");
        chat.actions(new String[]{"Có", "Không"}, new Runnable[]{
                () -> Toast.makeText(this, "Cảm ơn bạn đã góp ý", Toast.LENGTH_SHORT).show(),
                () -> Toast.makeText(this, "Cảm ơn bạn, mình sẽ cải thiện câu trả lời", Toast.LENGTH_SHORT).show()});
    }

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

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
