package vn.edu.uit.bankingapp.ui.support;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 50: chat với nhân viên hỗ trợ.
 * Chưa có máy chủ chat nên câu trả lời của nhân viên là kịch bản mẫu theo từ khoá.
 */
public class ChatActivity extends AppCompatActivity {

    private static final String[] QUICK = {"Giao dịch chưa đến", "Quên mã PIN", "Gửi biên lai", "Cảm ơn bạn"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ChatUi chat;
    private EditText edtMessage;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                chat.image(uri);
                reply("Dạ em đã nhận được ảnh, em đang kiểm tra giúp anh ạ.");
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        ((TextView) findViewById(R.id.tvAvatar)).setText("L");
        ((TextView) findViewById(R.id.tvName)).setText("Lan · Nhân viên hỗ trợ");
        ((TextView) findViewById(R.id.tvStatus)).setText("Đang trực tuyến");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnCall).setOnClickListener(v -> Support.call(this));

        chat = new ChatUi(this, findViewById(R.id.messages), findViewById(R.id.scroll), "L");
        edtMessage = findViewById(R.id.edtMessage);
        edtMessage.setHint("Nhập tin nhắn…");

        ChipGroup quick = findViewById(R.id.quickReplies);
        for (String q : QUICK) {
            Chip chip = new Chip(this);
            chip.setText(q);
            chip.setChipBackgroundColor(Ui.tint(this, R.color.white));
            chip.setChipStrokeColor(Ui.tint(this, R.color.border));
            chip.setChipStrokeWidth(Ui.dp(this, 1));
            chip.setOnClickListener(v -> send(q));
            quick.addView(chip);
        }

        findViewById(R.id.btnSend).setOnClickListener(v -> send(edtMessage.getText().toString()));
        edtMessage.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND) {
                send(edtMessage.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.btnAttach).setOnClickListener(v -> pickTransaction());
        findViewById(R.id.btnImage).setOnClickListener(v -> pickImage.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));

        chat.system("Hôm nay, " + new SimpleDateFormat("dd/MM", Ui.VI).format(new Date()));
        chat.system("Bạn đã được kết nối với nhân viên hỗ trợ");
        reply("Chào anh Minh, em là Lan – nhân viên hỗ trợ của Banking App. Em có thể giúp gì cho anh ạ?");
    }

    private void send(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) return;
        chat.user(text);
        edtMessage.setText("");
        reply(answer(text));
    }

    /** Câu trả lời mẫu của nhân viên theo từ khoá. */
    private String answer(String text) {
        String s = Ui.norm(text);
        if (s.contains("chua nhan") || s.contains("chua den") || s.contains("chua toi"))
            return "Dạ anh bấm dấu + bên dưới để gửi giúp em giao dịch đó, em kiểm tra ngay nhé.";
        if (s.contains("pin"))
            return "Anh vào Cá nhân → Đổi mã PIN để đặt mã mới. Nếu quên mã hiện tại, anh gọi 1900 1234 "
                    + "để được xác thực và cấp lại ạ.";
        if (s.contains("bien lai"))
            return "Dạ anh vào Lịch sử, chọn giao dịch rồi bấm Chia sẻ để gửi biên lai cho em nhé.";
        if (s.contains("cam on"))
            return "Dạ không có gì ạ. Chúc anh một ngày tốt lành!";
        if (s.contains("han muc"))
            return "Anh vào Cá nhân → Hạn mức chuyển tiền để điều chỉnh, tối đa 500 triệu/ngày ạ.";
        return "Dạ em đã ghi nhận. Anh mô tả thêm giúp em để em hỗ trợ nhanh hơn ạ.";
    }

    /** Hiện "đang gõ" một lúc rồi trả lời. */
    private void reply(String text) {
        View typing = chat.typing();
        handler.postDelayed(() -> {
            chat.remove(typing);
            chat.bot(text);
        }, 1300);
    }

    /** Dấu +: chọn một giao dịch để gửi cho nhân viên. */
    private void pickTransaction() {
        List<Transaction> list = MockData.getTransactions();
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Transaction t = list.get(i);
            items[i] = t.name + "  " + Format.signedMoney(t.amount, t.isIn);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Gửi giao dịch")
                .setItems(items, (d, which) -> {
                    Transaction t = list.get(which);
                    chat.transaction(t);
                    reply("Em kiểm tra rồi ạ, giao dịch " + Format.money(t.amount) + " VND "
                            + (t.isIn ? "từ " : "đến ") + t.name + " đã thành công lúc "
                            + t.note.split("·")[0].trim() + ". Anh nhờ người nhận kiểm tra lại giúp em nhé.");
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
